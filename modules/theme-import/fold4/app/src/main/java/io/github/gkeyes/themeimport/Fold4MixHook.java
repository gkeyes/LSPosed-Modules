package io.github.gkeyes.themeimport;

import android.content.Context;
import android.util.Log;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;

/** AccountFragment.rf binds id/mix and its native CUSTOMIZE click handler on function 4. */
public final class Fold4MixHook extends XposedModule {
    private static final String TARGET = "com.android.thememanager";
    private static final int MIX_FUNCTION = 4;
    private static final int MIX_VIEW = 0x7f0b05c8;
    private final AtomicBoolean installed = new AtomicBoolean();
    private boolean targetProcess;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        targetProcess = !param.isSystemServer() && TARGET.equals(param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!targetProcess || !param.isFirstPackage() || !TARGET.equals(param.getPackageName())
                || !installed.compareAndSet(false, true)) return;
        try {
            Class<?> account = Class.forName(TARGET + ".activity.AccountFragment", false, param.getClassLoader());
            Method gate = account.getDeclaredMethod("zma", int.class);
            Method bind = account.getDeclaredMethod("rf");
            Method context = account.getMethod("getContext");
            if (gate.getReturnType() != boolean.class || bind.getReturnType() != void.class
                    || context.getReturnType() != Context.class || !deoptimize(bind)) return;
            hook(gate).setId("fold4mix.account").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object original = chain.proceed();
                        if ((Integer) chain.getArg(0) != MIX_FUNCTION || !Boolean.FALSE.equals(original)) return original;
                        Context ctx = (Context) context.invoke(chain.getThisObject());
                        if (ctx == null || !TARGET.equals(ctx.getPackageName())) return original;
                        try {
                            if (!(TARGET + ":id/mix").equals(ctx.getResources().getResourceName(MIX_VIEW))) return original;
                        } catch (android.content.res.Resources.NotFoundException ignored) { return original; }
                        return Boolean.TRUE;
                    });
        } catch (Throwable error) {
            log(Log.WARN, "Fold4Mix", "Unsupported menu structure", error);
        }
    }
}
