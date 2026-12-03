package local.wetype.gridfont.v60201;

import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedInterface.HookHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.WeakHashMap;

/** 60201 detached native S4 creation. Does not activate S4 or attach it to an IME. */
final class NativeNumberInflation {
    private static final String H = Module60201.H;
    private final Class<?> number;
    private final NativeNumberTemplate data;
    private final Method layoutId;
    private Method readActionListener, bindActionListener;
    private Class<?> stockType;
    private final Field layoutFactory, normalLayout, wideLayout;
    private final ThreadLocal<Attempt> pending = new ThreadLocal<>();
    // Only used on the UI thread. Invalid instances remain guarded until Android drops them.
    private final WeakHashMap<View, Boolean> owned = new WeakHashMap<>();

    private static final class Attempt {
        final Context context;
        View receiver;
        boolean constructing, attempted, projected, rejected;
        Attempt(Context context) { this.context = context; }
    }

    private NativeNumberInflation(Class<?> number, NativeNumberTemplate data, Method layoutId, Field layoutFactory,
                                 Field normalLayout, Field wideLayout) {
        this.number = number;
        this.data = data;
        this.layoutId = layoutId;
        this.layoutFactory = layoutFactory;
        this.normalLayout = normalLayout;
        this.wideLayout = wideLayout;
    }

    private static Field intResource(Class<?> layoutResources, String name) throws ReflectiveOperationException {
        Field f = layoutResources.getDeclaredField(name);
        if (f.getType() != int.class || !Modifier.isStatic(f.getModifiers())) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    static NativeNumberInflation connect(Module60201 module, ClassLoader loader) {
        ArrayList<HookHandle> hooks = new ArrayList<>(5);
        try {
            Class<?> number = Class.forName(H + "keyboard.selfdraw.S4NumberKeyboard", false, loader);
            Class<?> drawer = Class.forName(H + "keyboard.selfdraw.o", false, loader);
            Class<?> data = Class.forName(H + "keyboard.selfdraw.bean.KeyboardData", false, loader);
            Class<?> factory = Class.forName("ya.d", false, loader);
            if (number.getSuperclass() != drawer || !ViewGroup.class.isAssignableFrom(number)) return null;
            Method n1 = number.getDeclaredMethod("N1", data);
            Method id = factory.getDeclaredMethod("E");
            Field instance = factory.getDeclaredField("a");
            if (n1.getReturnType() != void.class || Modifier.isStatic(n1.getModifiers())
                    || id.getReturnType() != int.class || Modifier.isStatic(id.getModifiers())
                    || instance.getType() != factory || !Modifier.isStatic(instance.getModifiers())) return null;
            id.setAccessible(true);
            instance.setAccessible(true);
            Class<?> layouts = Class.forName(H + "t", false, loader);
            Field normal = intResource(layouts, "ime_keyboard_s4_number_selfdraw");
            Field wide = intResource(layouts, "ime_keyboard_s4_number_selfdraw_land");
            NativeNumberInflation adapter = new NativeNumberInflation(number, NativeNumberTemplate.bind(loader), id,
                    instance, normal, wide);
            // o's constructor invokes the virtual N1. Disable inlining at that caller, not in host actions.
            if (!module.deoptimize(drawer.getDeclaredConstructor(Context.class, AttributeSet.class, int.class, int.class)))
                return null;
            if (!module.deoptimize(drawer.getDeclaredMethod("i1"))) return null;
            Class<?> listener = Class.forName("wa.f", false, loader);
            adapter.stockType = Class.forName(H + "keyboard.selfdraw.S1ChineseT9Keyboard", false, loader);
            adapter.readActionListener = drawer.getDeclaredMethod("getKeyboardActionListener");
            adapter.bindActionListener = drawer.getDeclaredMethod("setMKeyboardActionListener", listener);
            if (adapter.readActionListener.getReturnType() != listener
                    || adapter.bindActionListener.getReturnType() != void.class) return null;
            adapter.bindActionListener.setAccessible(true);
            Method[] lifecycle = {number.getDeclaredMethod("h0", listener, Bundle.class),
                    number.getDeclaredMethod("e0"), number.getDeclaredMethod("f0")};
            for (Method m : lifecycle) {
                if (m.getReturnType() != void.class || Modifier.isStatic(m.getModifiers())) return null;
            }
            hooks.add(module.hook(number.getDeclaredConstructor(Context.class, AttributeSet.class)).intercept(chain -> {
                Attempt a = adapter.pending.get();
                Object target = chain.getThisObject();
                if (a == null || a.receiver != null || target == null || target.getClass() != number
                        || chain.getArg(0) != a.context) return chain.proceed();
                // The inflated root is the first exact S4 constructor in this private scope. No
                // fields on an uninitialized View are accessed until its superclass calls N1.
                a.receiver = (View) target;
                a.constructing = true;
                try { return chain.proceed(); }
                finally { a.constructing = false; }
            }));
            hooks.add(module.hook(n1).intercept(chain -> {
                Attempt a = adapter.pending.get();
                Object target = chain.getThisObject();
                if (target == null || target.getClass() != number) return chain.proceed();
                if (adapter.revokeOwned(target)) {
                    if (a != null && a.receiver == target) a.rejected = true;
                    return null;
                }
                if (a == null || a.receiver != target) return chain.proceed();
                View v = (View) target;
                // A second N1 on this receiver can import stale row caches: reject the attempt.
                if (!a.constructing || a.attempted || v.getContext() != a.context
                        || v.getParent() != null || v.isAttachedToWindow()) {
                    a.rejected = true;
                    return null;
                }
                a.attempted = true;
                Object projected;
                try { projected = adapter.data.project(chain.getArg(0)); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError failure) { projected = null; }
                if (projected == null) { a.rejected = true; return null; }
                Object result = chain.proceed(new Object[]{projected});
                a.projected = true;
                if (!a.rejected) adapter.owned.put(v, true);
                return result;
            }));
            for (Method m : lifecycle) {
                hooks.add(module.hook(m).intercept(chain ->
                        adapter.revokeOwned(chain.getThisObject()) ? null : chain.proceed()));
            }
            return adapter;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            for (HookHandle h : hooks) try { h.unhook(); } catch (RuntimeException | LinkageError ignored) { }
            return null;
        }
    }

    private boolean revokeOwned(Object receiver) {
        if (Looper.myLooper() != Looper.getMainLooper() || !(receiver instanceof View v)
                || v.getClass() != number || !owned.containsKey(v)) return false;
        owned.put(v, false);
        return true;
    }

    boolean valid(View v) {
        return Looper.myLooper() == Looper.getMainLooper() && Boolean.TRUE.equals(owned.get(v));
    }

    /** Returns only a detached, exact S4 which went through the isolated first-N1 branch above. */
    View createDetached(Context context, ViewGroup parentForLayoutParams) {
        if (context == null || parentForLayoutParams == null || Looper.myLooper() != Looper.getMainLooper()
                || pending.get() != null || !Build60201.installed(context)) return null;
        try {
            int resource = (Integer) layoutId.invoke(layoutFactory.get(null));
            if (resource == 0 || (resource != normalLayout.getInt(null) && resource != wideLayout.getInt(null))) return null;
            LayoutInflater inflater = LayoutInflater.from(context);
            Attempt a = new Attempt(inflater.getContext());
            pending.set(a);
            try {
                View root = inflater.inflate(resource, parentForLayoutParams, false);
                if (root == null || root.getClass() != number || a.receiver != root || !a.projected || a.rejected
                        || !valid(root) || root.getParent() != null || root.isAttachedToWindow()) return null;
                Object stock = parentForLayoutParams.getParent();
                if (stock == null || stock.getClass() != stockType) return null;
                Object listener = readActionListener.invoke(stock);
                if (listener == null) return null;
                // The embedded S4 never becomes the selected keyboard, so its normal h0
                // activation cannot supply this listener. Keep drawing and dispatch on S4.
                bindActionListener.invoke(root, listener);
                return readActionListener.invoke(root) == listener ? root : null;
            } finally {
                pending.remove();
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }
}
