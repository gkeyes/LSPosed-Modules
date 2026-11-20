package io.github.gkeyes.themeimport;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;

/** Restores the local-theme import footer. No version or signer allowlist. */
public final class ImportHook extends XposedModule {
    private static final String TAG = "ThemeImportRestore";
    private static final String TARGET = "com.android.thememanager";
    private static final String FRAGMENT = TARGET + ".mine.local.view.fragment.LocalThemeFragment";
    private static final int FOOTER_LAYOUT = 0x7f0e01b7;
    private static final int IMPORT_ID = 0x7f0b0486;

    private final AtomicBoolean attached = new AtomicBoolean();
    private boolean inTarget;

    public ImportHook() { }

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        inTarget = !param.isSystemServer() && TARGET.equals(param.getProcessName());
        if (inTarget) note("module loaded in " + param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!inTarget || !param.isFirstPackage() || !TARGET.equals(param.getPackageName())) return;
        try {
            hook(method(Application.class, "onCreate"))
                    .setId("themeimport.boot")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (attached.compareAndSet(false, true)) {
                            Context context = (Context) chain.getThisObject();
                            try { install(context, context.getClassLoader()); }
                            catch (Throwable error) { note("install failed: " + error); }
                        }
                        return result;
                    });
        } catch (Throwable error) { note("bootstrap failed: " + error); }
    }

    private void install(Context context, ClassLoader loader) {
        note("target version " + version(context) + " (no allowlist)");
        Class<?> fragment;
        try {
            fragment = find(FRAGMENT, loader);
        } catch (Throwable error) {
            note("LocalThemeFragment not found; nothing to patch: " + error);
            return;
        }

        Field footerField;
        Field adapterField;
        Method create;
        Method show;
        Method hide;
        Method refresh;
        Method activity;
        Method addFooter;
        Method footerCount;
        Method touch;
        try {
            footerField = field(fragment, "v");
            adapterField = field(fragment.getSuperclass(), "r");
            create = method(fragment, "erbd");
            show = method(fragment, "t8r");
            hide = method(fragment, "y");
            refresh = method(fragment, "ki", List.class);
            activity = fragment.getMethod("getActivity");
            activity.setAccessible(true);
            addFooter = method(adapterField.getType(), "c", View.class);
            footerCount = method(adapterField.getType(), "e");
            touch = method(find("dr.k", loader), "i", View.class);
            if (create.getReturnType() != void.class || show.getReturnType() != void.class
                    || hide.getReturnType() != void.class || footerField.getType() != View.class) {
                throw new IllegalStateException("signature mismatch");
            }
        } catch (Throwable error) {
            note("required members missing, cannot patch: " + error);
            return;
        }

        final Field footer = footerField;
        final Field adapter = adapterField;
        final Method activityMethod = activity;
        final Method add = addFooter;
        final Method count = footerCount;
        final Method touchMethod = touch;

        List<HookHandle> installed = new ArrayList<>();
        try {
            installed.add(hook(create).setId("themeimport.footer")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Object instance = chain.getThisObject();
                        try {
                            Object host = activityMethod.invoke(instance);
                            Object wrapper = adapter.get(instance);
                            if (!(host instanceof Context) || wrapper == null) return result;
                            View old = (View) footer.get(instance);
                            if (old != null && old.getParent() != null) return result;
                            if (((Integer) count.invoke(wrapper)) != 0) return result;
                            View root = LayoutInflater.from((Context) host).inflate(FOOTER_LAYOUT, (ViewGroup) null, false);
                            View button = root.findViewById(IMPORT_ID);
                            if (button == null) throw new IllegalStateException("import button missing");
                            button.setOnClickListener((View.OnClickListener) instance);
                            footer.set(instance, root);
                            try { add.invoke(wrapper, root); }
                            catch (Throwable failure) { footer.set(instance, old); throw failure; }
                            try { touchMethod.invoke(null, button); }
                            catch (Throwable ignored) { }
                            note("import footer restored");
                        } catch (Throwable error) { note("footer restore failed: " + error); }
                        return result;
                    }));

            installed.add(hook(show).setId("themeimport.show")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        setVisible(footer, chain.getThisObject(), View.VISIBLE);
                        return result;
                    }));

            installed.add(hook(hide).setId("themeimport.hide")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        setVisible(footer, chain.getThisObject(), View.VISIBLE);
                        return result;
                    }));

            note("refresh deoptimized: " + deoptimize(refresh));
            note("hooks installed (version/signature gate removed)");
        } catch (Throwable error) {
            for (HookHandle handle : installed) handle.unhook();
            note("hook installation rolled back: " + error);
        }
    }

    private void setVisible(Field field, Object instance, int value) {
        try {
            View view = (View) field.get(instance);
            if (view != null && view.getVisibility() != value) view.setVisibility(value);
        } catch (Throwable error) { note("visibility update failed: " + error); }
    }

    private static String version(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(TARGET, 0);
            return info.versionName + " (" + info.getLongVersionCode() + ")";
        } catch (Throwable error) { return "unknown"; }
    }

    private static Method method(Class<?> owner, String name, Class<?>... params) throws NoSuchMethodException {
        Method found = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            if (candidate.getName().equals(name) && candidate.getParameterCount() == params.length) { found = candidate; break; }
        }
        if (found == null) throw new NoSuchMethodException(owner.getName() + "#" + name + "/" + params.length);
        found.setAccessible(true);
        return found;
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field found = owner.getDeclaredField(name);
        found.setAccessible(true);
        return found;
    }

    private static Class<?> find(String name, ClassLoader loader) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private void note(String message) { log(Log.INFO, TAG, message); }
}
