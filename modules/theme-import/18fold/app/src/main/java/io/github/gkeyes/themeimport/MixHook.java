package io.github.gkeyes.themeimport;

import android.util.Log;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedInterface.ExceptionMode;

/** Restores only function 6 (mix) in the native fold-device account menu. */
public final class MixHook extends XposedModule {
    private static final String TARGET = "com.android.thememanager";
    private static final String TAG = "ThemeMixRestore";
    private final AtomicBoolean installed = new AtomicBoolean();
    private boolean targetProcess;

    public MixHook() { }

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        targetProcess = !param.isSystemServer() && TARGET.equals(param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!targetProcess || !param.isFirstPackage() || !TARGET.equals(param.getPackageName())) return;
        if (!installed.compareAndSet(false, true)) return;
        List<HookHandle> handles = new ArrayList<>();
        try {
            ClassLoader loader = param.getClassLoader();
            Class<?> configInterface = Class.forName(TARGET + ".config.n", false, loader);
            Class<?> foldConfig = Class.forName(TARGET + ".config.toq", false, loader);
            Class<?> account = Class.forName(TARGET + ".activity.t8r", false, loader);
            Class<?> preference = Class.forName("androidx.preference.Preference", false, loader);
            if (!configInterface.isAssignableFrom(foldConfig)) throw new IllegalStateException("Config type mismatch");
            Method allowed = foldConfig.getDeclaredMethod("o1t", int.class);
            Method entry = account.getDeclaredMethod("oei", String.class, configInterface, int.class);
            Method setup = account.getDeclaredMethod("brv");
            Method mixClick = account.getDeclaredMethod("nc");
            Class<?> component = Class.forName(TARGET + ".activity.ComponentActivity", false, loader);
            if (!android.app.Activity.class.isAssignableFrom(component)) throw new IllegalStateException("Component activity mismatch");
            if (allowed.getReturnType() != boolean.class || entry.getReturnType() != void.class
                    || setup.getReturnType() != void.class || mixClick.getReturnType() != void.class) {
                throw new IllegalStateException("Menu signature mismatch");
            }
            Method find = account.getMethod("findPreference", CharSequence.class);
            Method visible = preference.getDeclaredMethod("lh", boolean.class);
            if (visible.getReturnType() != void.class) throw new IllegalStateException("Preference visibility mismatch");

            handles.add(hook(allowed).setId("thememix.allowed").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> ((Integer) chain.getArg(0)) == 6 ? Boolean.TRUE : chain.proceed()));
            // Reuse the original menu item/click listener. Run before brv hides empty groups.
            // This also covers an inlined o1t() without changing other function IDs.
            handles.add(hook(entry).setId("thememix.entry").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if ("mix".equals(chain.getArg(0)) && ((Integer) chain.getArg(2)) == 6) {
                            Object item = getInvoker(find).invoke(chain.getThisObject(), "mix");
                            if (item != null) getInvoker(visible).invoke(item, true);
                        }
                        return result;
                    }));
            if (!deoptimize(setup)) throw new IllegalStateException("Account menu deoptimization failed");
            log(Log.INFO, TAG, "Native mix entry enabled; other menu entries and theme validation unchanged.");
        } catch (Throwable error) {
            for (HookHandle handle : handles) handle.unhook();
            log(Log.WARN, TAG, "Mix entry restoration skipped: unsupported structure", error);
        }
    }
}
