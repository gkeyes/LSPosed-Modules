package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Observes the S4 instance's real key map after native layout. Never mutates it. */
final class NativeNumberLiveKeys {
    private final Class<?> numberType, keyType;
    private final Field keyMap;
    private final Method owner, id, visible, draw, hit, shadow;

    NativeNumberLiveKeys(Class<?> numberType, Class<?> drawerType, Class<?> keyType)
            throws ReflectiveOperationException {
        if (numberType == drawerType || !drawerType.isAssignableFrom(numberType))
            throw new ClassNotFoundException("Not a native number drawer");
        this.numberType = numberType;
        this.keyType = keyType;
        keyMap = drawerType.getDeclaredField("P");
        if (keyMap.getType() != Map.class || Modifier.isStatic(keyMap.getModifiers()))
            throw new NoSuchFieldException("Native key map has changed");
        keyMap.setAccessible(true);
        owner = method("W", drawerType);
        id = method("K", String.class);
        visible = method("q0", boolean.class);
        draw = method("t", Rect.class);
        hit = method("F", Rect.class);
        shadow = method("Z", float.class);
    }

    /** origin is the window position of the unscaled native canvas itself, not its clipping parent. */
    List<NativeNumberBounds.Key> snapshot(Object receiver, int originX, int originY)
            throws ReflectiveOperationException {
        if (receiver == null || receiver.getClass() != numberType) return null;
        if (!(keyMap.get(receiver) instanceof Map<?, ?> all) || all.size() != 12) return null;
        List<NativeNumberBounds.Key> out = new ArrayList<>(12);
        Set<Object> observed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (List<String> row : NativeNumberRows.ids()) {
            for (String expectedId : row) {
                Object key = all.get(expectedId);
                if (key == null || key.getClass() != keyType || !observed.add(key)
                        || owner.invoke(key) != receiver || !expectedId.equals(id.invoke(key))
                        || !Boolean.TRUE.equals(visible.invoke(key))) return null;
                Rect paint = toWindow((Rect) draw.invoke(key), originX, originY);
                Rect touch = toWindow((Rect) hit.invoke(key), originX, originY);
                if (paint == null || touch == null) return null;
                out.add(new NativeNumberBounds.Key(expectedId, paint, touch, (Float) shadow.invoke(key)));
            }
        }
        return out;
    }

    /** Reserve every visible stock control, including duplicate/split and unsampled letter keys. */
    List<Rect> protectedKeys(Object receiver, Class<?> exactStockType, int originX, int originY)
            throws ReflectiveOperationException {
        if (receiver == null || exactStockType == null || receiver.getClass() != exactStockType
                || exactStockType == numberType || !keyMap.getDeclaringClass().isAssignableFrom(exactStockType)) return null;
        if (!(keyMap.get(receiver) instanceof Map<?, ?> all) || all.isEmpty() || all.size() > 96) return null;
        List<Rect> out = new ArrayList<>(all.size());
        Set<Object> observed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object key : all.values()) {
            if (key == null || key.getClass() != keyType || owner.invoke(key) != receiver) return null;
            if (!observed.add(key) || !Boolean.TRUE.equals(visible.invoke(key))) continue;
            Rect paint = toWindow((Rect) draw.invoke(key), originX, originY);
            Rect touch = toWindow((Rect) hit.invoke(key), originX, originY);
            if (paint == null || touch == null) return null;
            float drop = (Float) shadow.invoke(key);
            double bottom = paint.bottom + Math.ceil(drop);
            if (!Float.isFinite(drop) || drop < 0f || bottom > Integer.MAX_VALUE) return null;
            paint.bottom = (int) bottom;
            paint.union(touch);
            out.add(paint);
        }
        return out.isEmpty() ? null : out;
    }

    private Method method(String name, Class<?> expectedType) throws ReflectiveOperationException {
        Method m = keyType.getDeclaredMethod(name);
        if (m.getReturnType() != expectedType || Modifier.isStatic(m.getModifiers()))
            throw new NoSuchMethodException(name);
        m.setAccessible(true);
        return m;
    }

    private static Rect toWindow(Rect r, int x, int y) {
        if (r == null || r.isEmpty()) return null;
        try {
            return new Rect(Math.addExact(r.left, x), Math.addExact(r.top, y),
                    Math.addExact(r.right, x), Math.addExact(r.bottom, y));
        } catch (ArithmeticException outOfWindow) {
            return null;
        }
    }
}
