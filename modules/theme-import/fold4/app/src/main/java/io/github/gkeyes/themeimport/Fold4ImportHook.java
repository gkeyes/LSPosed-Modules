package io.github.gkeyes.themeimport;

import android.app.Activity;
import android.content.res.Resources;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;

/** UI-only entry for the 80450 local-theme screen. Do not load alongside ImportHook. */
public final class Fold4ImportHook extends XposedModule {
    private static final String PKG = "com.android.thememanager";
    private static final String TAG = "Fold4ImportHook";
    private static final int LAYOUT = 0x7f0e01c7, BUTTON = 0x7f0b0460;
    // Accessed by the host's UI callbacks only. Never retain a detached view.
    private final WeakHashMap<View, Boolean> restored = new WeakHashMap<>();
    private boolean target;

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        target = !p.isSystemServer() && PKG.equals(p.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam p) {
        if (!target || !p.isFirstPackage() || !PKG.equals(p.getPackageName())) return;
        List<HookHandle> hooks = new ArrayList<>();
        try {
            ClassLoader cl = p.getClassLoader();
            String fragments = PKG + ".mine.local.view.fragment.";
            Class<?> f = Class.forName(fragments + "LocalThemeFragment", false, cl);
            Class<?> base = Class.forName(fragments + "BaseLocalResourceFragment", false, cl);
            Class<?> wrapper = Class.forName(PKG + ".basemodule.views.f7l8", false, cl);
            Field footer = f.getDeclaredField("v"), adapter = base.getDeclaredField("r");
            if (f.getSuperclass() != base || !View.OnClickListener.class.isAssignableFrom(f)
                    || footer.getType() != View.class || adapter.getType() != wrapper)
                throw new IllegalStateException("Unexpected footer types");
            footer.setAccessible(true);
            adapter.setAccessible(true);
            Method activity = f.getMethod("getActivity");
            Method fold = method(Class.forName(PKG + ".basemodule.utils.ld6", false, cl), "a9", boolean.class);
            Method count = method(wrapper, "uv6", int.class);
            Method add = method(wrapper, "hyr", void.class, View.class);
            Method touch = method(Class.forName("c8jq.k", false, cl), "i", void.class, View.class);
            Method builder = method(f, "k4jz", void.class);
            Method refresh = method(f, "cdj", void.class, List.class);
            Method show = method(f, "t8r", void.class), hide = method(f, "y", void.class);
            if (!deoptimize(refresh)) throw new IllegalStateException("Cannot deoptimize footer caller");
            for (Method m : new Method[]{show, hide}) {
                hooks.add(hook(m).setId("fold4import." + m.getName()).setExceptionMode(ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            View root = (View) footer.get(chain.getThisObject());
                            if (root != null && restored.containsKey(root))
                                root.setVisibility(m.equals(show) ? View.VISIBLE : View.INVISIBLE);
                            return result;
                        }));
            }
            hooks.add(hook(builder).setId("fold4import.footer").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Object self = chain.getThisObject(), w = adapter.get(self);
                        if (w == null || (Integer) count.invoke(w) != 0 || !Boolean.TRUE.equals(fold.invoke(null))) return result;
                        Activity host = (Activity) activity.invoke(self);
                        if (host == null) return result;
                        Resources res = host.getResources();
                        if (!(PKG + ":layout/me_theme_import_btn_layout").equals(res.getResourceName(LAYOUT))
                                || !(PKG + ":id/import_btn").equals(res.getResourceName(BUTTON))) return result;
                        View root = LayoutInflater.from(host).inflate(LAYOUT, null, false);
                        View button = root.findViewById(BUTTON);
                        if (button == null) return result;
                        button.setOnClickListener((View.OnClickListener) self);
                        add.invoke(w, root);
                        footer.set(self, root);
                        restored.put(root, Boolean.TRUE);
                        touch.invoke(null, button);
                        return result;
                    }));
        } catch (Throwable e) {
            for (HookHandle h : hooks) h.unhook();
            log(Log.WARN, TAG, "Unsupported local-theme footer", e);
        }
    }

    private static Method method(Class<?> c, String name, Class<?> result, Class<?>... args)
            throws ReflectiveOperationException {
        Method m = c.getDeclaredMethod(name, args);
        if (m.getReturnType() != result) throw new NoSuchMethodException(m.toString());
        m.setAccessible(true);
        return m;
    }
}
