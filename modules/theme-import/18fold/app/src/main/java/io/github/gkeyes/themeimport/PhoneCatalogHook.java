package io.github.gkeyes.themeimport;

import android.util.Log;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;

public final class PhoneCatalogHook extends XposedModule {
    private static final String TARGET = "com.android.thememanager";
    private static final String BUILDER = TARGET + ".controller.online.ld6";
    private static final String INTERCEPTOR = TARGET + ".basemodule.network.theme.interceptors.g";
    private static final String UTILS = TARGET + ".basemodule.utils.ld6";
    private static final String PRESENTER = TARGET + ".presenter.toq";
    private static final String HOME = TARGET + ".recommend.presenter.";
    private static final String HOME_API = TARGET + ".recommend.model.zy";
    private boolean target;

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        target = !p.isSystemServer() && TARGET.equals(p.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam p) {
        if (!target || !p.isFirstPackage() || !TARGET.equals(p.getPackageName())) return;
        ClassLoader cl = p.getClassLoader();
        try { CatalogConfig.load(getRemotePreferences(CatalogConfig.GROUP)); }
        catch (Throwable e) { warn("settings", e); return; }
        if (CatalogConfig.shop()) {
            try { installShop(cl); } catch (Throwable e) { warn("catalog", e); }
        }
        if (CatalogConfig.widget()) {
            try { installWidgets(cl); } catch (Throwable e) { warn("widget directory", e); }
        }
        if (CatalogConfig.enabled(CatalogConfig.Option.THEME) || CatalogConfig.enabled(CatalogConfig.Option.HYBRID)) {
            try { installHome(cl, false); } catch (Throwable e) { warn("theme home directories", e); }
        }
        if (CatalogConfig.enabled(CatalogConfig.Option.WALLPAPER) || CatalogConfig.enabled(CatalogConfig.Option.VIDEO)) {
            try { installHome(cl, true); } catch (Throwable e) { warn("wallpaper home directories", e); }
        }
    }

    private static void warn(String part, Throwable e) {
        Log.w("ThemePhoneCatalog", "Unsupported " + part, e);
    }

    private static boolean calledBy(Set<String> known, String helper) {
        for (StackTraceElement f : Thread.currentThread().getStackTrace()) {
            String c = f.getClassName();
            if (c.equals(UTILS) && f.getMethodName().equals(helper)) continue;
            if (c.startsWith(TARGET + ".")) return known.contains(c + "#" + f.getMethodName());
        }
        return false;
    }

    private void installWidgets(ClassLoader cl) throws Exception {
        Class<?> presenter = Class.forName(PRESENTER, false, cl);
        Method selector = presenter.getDeclaredMethod("qh4d", String.class);
        Method wrapper = presenter.getDeclaredMethod("imd", presenter, String.class);
        Method pad = Class.forName(UTILS, false, cl).getDeclaredMethod("hb");
        Class<?> api = Class.forName("pc.q", false, cl);
        if (!api.isInterface() || !selector.getReturnType().getName().equals("retrofit2.toq")
                || api.getDeclaredMethod("k", String.class).getReturnType() != selector.getReturnType()
                || api.getDeclaredMethod("toq", String.class).getReturnType() != selector.getReturnType()
                || pad.getReturnType() != boolean.class || !Modifier.isStatic(pad.getModifiers())
                || !deoptimize(wrapper) || !deoptimize(selector)) return;
        Set<String> caller = Collections.singleton(PRESENTER + "#qh4d");
        hook(pad).setId("theme.catalog.widget.phone").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object original = chain.proceed();
            return Boolean.TRUE.equals(original) && CatalogConfig.widget() && calledBy(caller, "hb") ? Boolean.FALSE : original;
        });
    }

    private void installShop(ClassLoader cl) throws Exception {
        Method type = Class.forName(UTILS, false, cl).getDeclaredMethod("ki");
        if (type.getReturnType() != String.class || !Modifier.isStatic(type.getModifiers())) return;
        Class<?> b = Class.forName(BUILDER, false, cl);
        Class<?> g = Class.forName(INTERCEPTOR, false, cl);
        Method[] callers = {b.getDeclaredMethod("dd", String.class, String.class), b.getDeclaredMethod("ncyb", String.class),
                b.getDeclaredMethod("r8s8", int.class), b.getDeclaredMethod("x2", int.class),
                b.getDeclaredMethod("x9kr", String[].class), g.getDeclaredMethod("k", Class.forName("okhttp3.ni7$k", false, cl))};
        Set<String> known = new HashSet<>();
        for (Method m : callers) {
            if (!deoptimize(m)) throw new IllegalStateException(m.getName());
            known.add(m.getDeclaringClass().getName() + "#" + m.getName());
        }
        hook(type).setId("theme.catalog.phone").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object original = chain.proceed();
            return CatalogConfig.shop() && ("MIPAD".equals(original) || "MIFOLD".equals(original)) && calledBy(known, "ki") ? "MIPHONE" : original;
        });
    }

    private static CatalogConfig.Option homeOption(String category, boolean wallpaper) {
        if (wallpaper) {
            if ("WALLPAPER".equals(category)) return CatalogConfig.Option.WALLPAPER;
            if ("VIDEO_WALLPAPER".equals(category)) return CatalogConfig.Option.VIDEO;
        } else {
            if ("THEME".equals(category)) return CatalogConfig.Option.THEME;
            if ("HYBRID".equals(category)) return CatalogConfig.Option.HYBRID;
        }
        return null;
    }

    private void installHome(ClassLoader cl, boolean wallpaper) throws Exception {
        Class<?> api = Class.forName(HOME_API, false, cl);
        Class<?> presenter = Class.forName(HOME + (wallpaper ? "q" : "zy"), false, cl);
        Class<?> call = Class.forName("retrofit2.toq", false, cl);
        Method refresh = presenter.getDeclaredMethod("getRefreshCall");
        Method loadMore = presenter.getDeclaredMethod("getLoadMoreCall", int.class);
        Method refreshFold = presenter.getDeclaredMethod("toq", api, String.class);
        Method loadMoreFold = presenter.getDeclaredMethod("k", api, String.class, int.class, int.class);
        Method refreshPhone = api.getDeclaredMethod("k", String.class, int.class, int.class);
        Method loadMorePhone = wallpaper ? api.getDeclaredMethod("f7l8", String.class, int.class, int.class) : refreshPhone;
        if (!api.isInterface() || refresh.getReturnType() != call || loadMore.getReturnType() != call
                || refreshFold.getReturnType() != call || loadMoreFold.getReturnType() != call
                || refreshPhone.getReturnType() != call || loadMorePhone.getReturnType() != call
                || !deoptimize(refresh) || !deoptimize(loadMore)) return;
        String id = wallpaper ? "theme.catalog.home.wallpaper" : "theme.catalog.home.theme";
        HookHandle first = hook(refreshFold).setId(id + ".refresh").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            String category = (String) chain.getArg(1);
            CatalogConfig.Option option = homeOption(category, wallpaper);
            if (option == null || !CatalogConfig.enabled(option)) return chain.proceed();
            return callPhone(refreshPhone, chain.getArg(0), category, 0, Integer.MAX_VALUE);
        });
        try {
            hook(loadMoreFold).setId(id + ".more").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                String category = (String) chain.getArg(1);
                CatalogConfig.Option option = homeOption(category, wallpaper);
                if (option == null || !CatalogConfig.enabled(option)) return chain.proceed();
                // Wallpaper's ordinary pagination uses the original recommendation type, not pageCategory.
                String phoneCategory = wallpaper ? (option == CatalogConfig.Option.VIDEO ? "VIDEO_WP_INDEX" : "WALLPAPER_INDEX") : category;
                return callPhone(loadMorePhone, chain.getArg(0), phoneCategory, (Integer) chain.getArg(2), (Integer) chain.getArg(3));
            });
        } catch (Throwable error) {
            first.unhook();
            throw error;
        }
    }

    private static Object callPhone(Method method, Object api, String category, int start, int count) throws Throwable {
        try { return method.invoke(api, category, start, count); }
        catch (InvocationTargetException e) { throw e.getCause(); }
    }
}
