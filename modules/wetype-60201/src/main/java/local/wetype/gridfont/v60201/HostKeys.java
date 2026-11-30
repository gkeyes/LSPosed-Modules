package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** 60201 only. Keep member handles, never the keyboard, listener, key model or editor. */
final class HostKeys implements HostApi {
    private static final String HLD = "com.tencent.wetype.plugin.hld.";
    private static final String DRAW = HLD + "keyboard.selfdraw.";

    private static final String[] ROW_IDS = { "S1_key_2", "S1_key_4", "S1_key_7", "space" };
    private final Class<?> keyboardType, actionType;
    private final Constructor<?> keyParam, deleteParam;
    private final Method lookup, owner, cap, listener, numberClick, functionClick, deleteState, floatingMode;
    private final Field releaseStatus, inputModel, floatingManager;

    HostKeys(ClassLoader loader) throws ReflectiveOperationException {
        keyboardType = Class.forName(DRAW + "S1ChineseT9Keyboard", false, loader);
        Class<?> base = Class.forName(DRAW + "o", false, loader);
        Class<?> key = Class.forName(DRAW + "j", false, loader);
        Class<?> events = Class.forName("wa.f", false, loader);
        if (!View.class.isAssignableFrom(keyboardType) || !base.isAssignableFrom(keyboardType)) {
            throw new ClassNotFoundException("60201 keyboard hierarchy");
        }
        lookup = method(base, "u1", key, String.class, boolean.class);
        owner = method(key, "W", base);
        cap = method(key, "t", Rect.class);
        actionType = Class.forName(HLD + "key.d", false, loader);
        if (!events.isAssignableFrom(actionType)) throw new ClassNotFoundException("60201 action listener");
        listener = method(base, "getKeyboardActionListener", events);
        Class<?> payload = Class.forName("wa.h", false, loader);
        keyParam = payload.getConstructor(String.class);
        numberClick = method(actionType, "Q", void.class, payload);
        Class<?> del = Class.forName(HLD + "keyboard.s$a", false, loader);
        Class<?> status = Class.forName(HLD + "keyboard.s$b", false, loader);
        deleteParam = del.getConstructor(int.class, int.class, status);
        releaseStatus = singleton(status, "c"); // Last; not First or Continue
        functionClick = method(actionType, "O", void.class, int.class, Object.class);
        Class<?> model = Class.forName(HLD + "model.i0", false, loader);
        inputModel = singleton(model, "a");
        deleteState = method(model, "C3", boolean.class);
        Class<?> mode = Class.forName(HLD + "float.f", false, loader);
        floatingManager = singleton(mode, "a");
        floatingMode = method(mode, "V", boolean.class);
    }

    private static Field singleton(Class<?> type, String name) throws NoSuchFieldException {
        Field f = type.getDeclaredField(name);
        int flags = f.getModifiers();
        if (!Modifier.isPublic(flags) || !Modifier.isStatic(flags) || f.getType() != type) {
            throw new NoSuchFieldException(type.getName() + "." + name);
        }
        return f;
    }

    private static Method method(Class<?> type, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method m = type.getDeclaredMethod(name, args);
        int flags = m.getModifiers();
        if (!Modifier.isPublic(flags) || Modifier.isStatic(flags) || m.getReturnType() != result) {
            throw new NoSuchMethodException(type.getName() + "." + name);
        }
        return m;
    }

    @Override public Class<?> keyboardClass() { return keyboardType; }

    private boolean exactS1(View keyboard) {
        // S8 (double pinyin) is itself an S1 subclass in this build.
        return keyboard != null && keyboard.getClass() == keyboardType;
    }

    private Rect fixedCap(View keyboard, String id) throws ReflectiveOperationException {
        Object key = lookup.invoke(keyboard, id, false); // original, not id + "_copy"
        if (key == null || owner.invoke(key) != keyboard) return null;
        Rect rect = (Rect) cap.invoke(key);
        if (rect == null) return null;
        Rect local = new Rect(rect);
        if (local.left < 0 || local.top < 0 || local.right <= local.left || local.bottom <= local.top
                || local.right > keyboard.getWidth() || local.bottom > keyboard.getHeight()) return null;
        return local;
    }

    private static boolean accepted(String label) {
        if (label == null || label.length() != 1) return false;
        char c = label.charAt(0);
        return (c >= '0' && c <= '9') || c == '.' || c == '\u232b';
    }

    @Override public Rect[] rows(View keyboard) {
        if (!exactS1(keyboard)) return null;
        try {
            Rect[] rows = new Rect[ROW_IDS.length];
            for (int i = 0; i < ROW_IDS.length; i++) {
                rows[i] = fixedCap(keyboard, ROW_IDS[i]);
                if (rows[i] == null || (i > 0 && rows[i].top < rows[i - 1].bottom)) return null;
            }
            // ABC sits one column to the right of GHI. Their cap edges encode the gap.
            if (rows[0].left < rows[1].right) return null;
            // Space supplies only the last row's y range; keep a letter-sized x range.
            rows[3].left = rows[2].left;
            rows[3].right = rows[2].right;
            return rows;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    @Override public View selected() {
        try {
            Class<?> n=Class.forName(HLD+"model.N",false,keyboardType.getClassLoader());
            Object o=n.getDeclaredMethod("p0").invoke(n.getDeclaredField("a").get(null));
            return o instanceof View v?v:null;
        } catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return null;}
    }

    @Override public void press(View keyboard, String label) {
        if (!accepted(label) || !exactS1(keyboard) || !keyboard.isAttachedToWindow() || !keyboard.isShown() || floating()) return;
        try {
            Object target = listener.invoke(keyboard);
            if (!actionType.isInstance(target)) return;
            if (label.charAt(0) == '\u232b') {
                Object model = inputModel.get(null);
                Object last = releaseStatus.get(null);
                if (model == null || last == null) return;
                // Same Boolean and polarity as delete.c.N; never inspect the underlying content.
                boolean editText = (Boolean) deleteState.invoke(model);
                Object one = deleteParam.newInstance(editText ? 2 : 1, 1, last);
                functionClick.invoke(target, 1, one);
                return;
            }
            numberClick.invoke(target, keyParam.newInstance(label));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // The target can throw *after* acting. Never retry, switch APIs or log the label.
        }
    }

    @Override public boolean floating() {
        try {
            Object mgr = floatingManager.get(null);
            return mgr == null || !Boolean.FALSE.equals(floatingMode.invoke(mgr));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return true; // unknown mode is not permission to mount or dispatch
        }
    }
}
