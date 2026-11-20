package io.github.gkeyes.themeimport;

import android.content.Context;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;

public final class DesktopWidgetCatalogHook extends XposedModule {
    private static final String TARGET = "com.miui.personalassistant";
    private static final String REPOSITORY = TARGET + ".picker.repository.";
    private static final String FOLD_PAGE = "home_page_fold";
    private static final String PHONE_PAGE = "os4_home_page";
    private static final String FOLD_CATEGORY = "category_page_fold";
    private static final String PHONE_CATEGORY = "category_page";
    private static final int CATEGORY_TYPE = 6;
    private static final String HOME_PATH = "/component/store/homePage";
    private static final String PAGE_PATH = "/component/store/page";
    private static final String STORE_HOST = "store.assistant.miui.com";
    private static final String TAG = "DesktopWidgetCatalog";

    private enum Route {
        HOME("home"), CATEGORY("category");
        final String label;
        final AtomicBoolean terminalReported = new AtomicBoolean();
        Route(String label) { this.label = label; }
    }

    private final AtomicBoolean directoryReported = new AtomicBoolean();
    private final AtomicBoolean homeResponseReported = new AtomicBoolean();
    private final AtomicBoolean categoryResponseReported = new AtomicBoolean();
    private final ThreadLocal<Route> jsonScope = new ThreadLocal<>();
    private boolean inTarget;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        inTarget = !param.isSystemServer() && TARGET.equals(param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!inTarget || !param.isFirstPackage() || !TARGET.equals(param.getPackageName())) return;
        ClassLoader loader = param.getClassLoader();
        try { CatalogConfig.load(getRemotePreferences(CatalogConfig.GROUP)); }
        catch (Exception | LinkageError error) { warn("Picker settings unavailable", error); return; }

        boolean home = CatalogConfig.enabled(CatalogConfig.Option.DESKTOP_WIDGET);
        boolean category = CatalogConfig.enabled(CatalogConfig.Option.DESKTOP_WIDGET_CATEGORY);
        if (!home && !category) return;
        PickerParams schema;
        try { schema = new PickerParams(loader); }
        catch (Exception | LinkageError error) { warn("Picker request signature unavailable", error); return; }

        if (home) {
            try { installDirectory(schema); }
            catch (Exception | LinkageError error) { home = false; warn("Picker recommendation directory unavailable", error); }
            if (home) {
                try { installHomeDiagnostics(schema); }
                catch (Exception | LinkageError error) { warn("Picker home diagnostics unavailable", error); }
            }
        }
        if (category) {
            try { installCategory(schema); }
            catch (Exception | LinkageError error) { category = false; warn("Picker function category unavailable", error); }
        }
        boolean homeTerminal = home && CatalogConfig.enabled(CatalogConfig.Option.DESKTOP_WIDGET_TERMINAL);
        if (homeTerminal || category) {
            try { installTerminal(schema, homeTerminal, category); }
            catch (Exception | LinkageError error) { warn("Picker phone terminal unavailable", error); }
        }
    }

    private void installDirectory(PickerParams schema) throws ReflectiveOperationException {
        Method createParams = schema.createParams("s9.c");
        hook(createParams).setId("desktop.widget.catalog.phone").setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    Object payload = schema.payload(result);
                    if (payload != null && schema.pageType.getInt(payload) == 1
                            && FOLD_PAGE.equals(schema.pageUuid.get(payload))) {
                        schema.pageUuid.set(payload, PHONE_PAGE);
                        if (directoryReported.compareAndSet(false, true)) {
                            log(Log.INFO, TAG, "Picker recommendation directory: " + FOLD_PAGE + " -> " + PHONE_PAGE);
                        }
                    }
                    return result;
                });
        log(Log.INFO, TAG, "Picker recommendation directory hook installed");
    }

    private void installCategory(PickerParams schema) throws ReflectiveOperationException {
        Method createParams = schema.createParams("s9.b");
        Class<?> owner = createParams.getDeclaringClass();
        Field sourceId = field(owner, "b", String.class);
        Field sourceType = field(owner, "c", int.class);
        Class<?> callback = find(schema.loader, REPOSITORY + "base.RequestCallback");
        Method dispatcher = method(schema.basic, "lambda$enqueueWithCallback$1", void.class, false, callback);
        ResponseSchema replies = new ResponseSchema(schema.loader);
        Method execute = method(owner, "execute", replies.wrapper, false);
        if (!deoptimize(dispatcher)) throw new IllegalStateException("Could not deoptimize picker paging dispatch");

        var responseHook = hook(execute).setId("desktop.widget.category.response")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object request = chain.getThisObject();
                    Object expected = sourceType.getInt(request) == CATEGORY_TYPE ? sourceId.get(request) : null;
                    Object result = chain.proceed();
                    if (!isCategoryId(expected)) return result;
                    Object body = replies.freshBody(result);
                    if (body == null || replies.pageType.getInt(body) != CATEGORY_TYPE) return result;
                    Object returned = replies.pageUuid.get(body);
                    boolean matched = isCategoryId(returned);
                    // This page can be known under two IDs. Keep the fragment's original paging identity.
                    if (matched && !expected.equals(returned)) replies.pageUuid.set(body, expected);
                    if (categoryResponseReported.compareAndSet(false, true)) {
                        log(Log.INFO, TAG, "Picker category response: page=" + (matched ? returned : "other")
                                + ", cards=" + replies.count(body) + ", clientPage=" + expected);
                    }
                    return result;
                });
        try {
            hook(createParams).setId("desktop.widget.category.phone").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Object payload = schema.payload(result);
                        if (payload != null && schema.pageType.getInt(payload) == CATEGORY_TYPE
                                && FOLD_CATEGORY.equals(schema.pageUuid.get(payload))) {
                            schema.pageUuid.set(payload, PHONE_CATEGORY);
                        }
                        return result;
                    });
        } catch (RuntimeException | LinkageError error) {
            responseHook.unhook();
            throw error;
        }
        log(Log.INFO, TAG, "Picker function category hook installed");
    }

    private void installTerminal(PickerParams schema, boolean home, boolean category) throws ReflectiveOperationException {
        ClassLoader loader = schema.loader;
        Class<?> realChain = find(loader, "fo.g");
        Class<?> request = find(loader, "okhttp3.v");
        Class<?> url = find(loader, "okhttp3.q");
        Method postBuilder = method(find(loader, "b8.d$c"), "a", request, false, realChain);
        Method paramsInterceptor = method(find(loader, "b8.d"), "intercept", find(loader, "okhttp3.z"),
                false, find(loader, "okhttp3.r$a"));
        Method environment = method(find(loader, TARGET + ".network.util.a"), "a", JSONObject.class,
                true, Context.class, String.class);
        Field chainRequest = field(realChain, "f", request);
        Field requestUrl = field(request, "b", url);
        Field verb = field(request, "c", String.class);
        Field scheme = field(url, "b", String.class);
        Field host = field(url, "e", String.class);
        Method encodedPath = method(url, "b", String.class, false);
        CategoryTag categoryTag = category ? new CategoryTag(schema, request) : null;

        if (!deoptimize(paramsInterceptor) || !deoptimize(postBuilder)) {
            throw new IllegalStateException("Could not deoptimize picker request builder");
        }
        var scope = hook(postBuilder).setId("desktop.widget.terminal.scope")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object req = chainRequest.get(chain.getArg(0));
                    Object dest = req == null ? null : requestUrl.get(req);
                    Route route = null;
                    if (dest != null && "POST".equals(verb.get(req)) && "https".equals(scheme.get(dest))
                            && STORE_HOST.equals(host.get(dest))) {
                        Object path = encodedPath.invoke(dest);
                        if (home && HOME_PATH.equals(path)) route = Route.HOME;
                        else if (categoryTag != null && PAGE_PATH.equals(path) && categoryTag.matches(req)) route = Route.CATEGORY;
                    }
                    Route previous = jsonScope.get();
                    if (route != null) jsonScope.set(route);
                    else if (previous != null) jsonScope.remove();
                    try { return chain.proceed(); }
                    finally {
                        if (previous == null) jsonScope.remove();
                        else jsonScope.set(previous);
                    }
                });
        try {
            hook(environment).setId("desktop.widget.terminal.phone").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Route route = jsonScope.get();
                        if (route != null && result instanceof JSONObject env) {
                            boolean fold = "fold".equals(env.optString("terminal"));
                            if (fold) env.put("terminal", "phone");
                            if (route.terminalReported.compareAndSet(false, true)) {
                                log(Log.INFO, TAG, "Picker " + route.label + " terminal: "
                                        + (fold ? "fold -> phone" : "unchanged (not fold)"));
                            }
                        }
                        return result;
                    });
        } catch (RuntimeException | LinkageError error) {
            scope.unhook();
            throw error;
        }
    }

    private void installHomeDiagnostics(PickerParams schema) throws ReflectiveOperationException {
        ResponseSchema replies = new ResponseSchema(schema.loader);
        Method execute = method(find(schema.loader, "s9.c"), "execute", replies.wrapper, false);
        Method pageIndex = method(schema.paging, "getPageIndex", int.class, false);
        hook(execute).setId("desktop.widget.catalog.response").setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    Object body = replies.freshBody(result);
                    if (body != null && !homeResponseReported.get()
                            && Integer.valueOf(0).equals(pageIndex.invoke(chain.getThisObject()))) {
                        Object id = replies.pageUuid.get(body);
                        String page = PHONE_PAGE.equals(id) ? PHONE_PAGE : FOLD_PAGE.equals(id) ? FOLD_PAGE : "other";
                        if (homeResponseReported.compareAndSet(false, true)) {
                            log(Log.INFO, TAG, "Picker home response: page=" + page + ", cards=" + replies.count(body) + ", fromCache=false");
                        }
                    }
                    return result;
                });
    }

    private final class PickerParams {
        final ClassLoader loader;
        final Class<?> basic, paging, params;
        final Field info, pageType, pageUuid;

        PickerParams(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            basic = find(loader, REPOSITORY + "base.BasicRequest");
            paging = find(loader, REPOSITORY + "base.BasicPagingRequest");
            params = find(loader, REPOSITORY + "params.PickerPageListParams");
            Class<?> infoType = find(loader, params.getName() + "$Info");
            info = field(params, "info", infoType);
            pageType = field(infoType, "pageType", int.class);
            pageUuid = field(infoType, "pageUuid", String.class);
            Method execute = method(basic, "execute", find(loader, REPOSITORY + "base.ResponseWrapper"), false);
            if (paging.getSuperclass() != basic || Modifier.isFinal(pageUuid.getModifiers()) || !deoptimize(execute)) {
                throw new IllegalStateException("Picker paging request signature mismatch");
            }
        }

        Method createParams(String owner) throws ReflectiveOperationException {
            Class<?> request = find(loader, owner);
            if (request.getSuperclass() != paging) throw new IllegalStateException("Picker request type mismatch");
            return method(request, "onCreateParams", Object.class, false);
        }

        Object payload(Object value) throws IllegalAccessException {
            return params.isInstance(value) ? info.get(value) : null;
        }
    }

    private static final class CategoryTag {
        final PickerParams schema;
        final Class<?> invocation;
        final Method pageMethod;
        final Field tags, method, arguments;

        CategoryTag(PickerParams schema, Class<?> request) throws ReflectiveOperationException {
            this.schema = schema;
            invocation = find(schema.loader, "retrofit2.l");
            pageMethod = method(find(schema.loader, "t9.a"), "getCommonPageCardList",
                    find(schema.loader, "retrofit2.b"), false, schema.params);
            tags = field(request, "f", Map.class);
            method = field(invocation, "a", Method.class);
            arguments = field(invocation, "b", List.class);
        }

        boolean matches(Object request) throws IllegalAccessException {
            if (!(tags.get(request) instanceof Map<?, ?> map)) return false;
            Object tag = map.get(invocation);
            if (!invocation.isInstance(tag) || !pageMethod.equals(method.get(tag))) return false;
            if (!(arguments.get(tag) instanceof List<?> args) || args.size() != 1) return false;
            Object payload = schema.payload(args.get(0));
            return payload != null && schema.pageType.getInt(payload) == CATEGORY_TYPE
                    && PHONE_CATEGORY.equals(schema.pageUuid.get(payload));
        }
    }

    private static final class ResponseSchema {
        final Class<?> wrapper, cards;
        final Field data, ok, fromCache, pageUuid, pageType, cardList;

        ResponseSchema(ClassLoader loader) throws ReflectiveOperationException {
            wrapper = find(loader, REPOSITORY + "base.ResponseWrapper");
            cards = find(loader, REPOSITORY + "response.CardPagingResponse");
            data = field(wrapper, "data", Object.class);
            ok = field(wrapper, "isSuccessful", boolean.class);
            fromCache = field(wrapper, "isCache", boolean.class);
            pageUuid = field(cards, "pageUuid", String.class);
            pageType = field(cards, "pageType", int.class);
            cardList = field(cards, "cardList", List.class);
        }

        Object freshBody(Object result) throws IllegalAccessException {
            if (!wrapper.isInstance(result) || fromCache.getBoolean(result) || !ok.getBoolean(result)) return null;
            Object body = data.get(result);
            return cards.isInstance(body) ? body : null;
        }

        int count(Object body) throws IllegalAccessException {
            return cardList.get(body) instanceof List<?> list ? list.size() : 0;
        }
    }

    private static boolean isCategoryId(Object id) { return PHONE_CATEGORY.equals(id) || FOLD_CATEGORY.equals(id); }

    private void warn(String message, Throwable error) { log(Log.WARN, TAG, message + ": " + error); }

    private static Class<?> find(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws NoSuchFieldException {
        Field value = owner.getField(name);
        if (value.getType() != type || Modifier.isStatic(value.getModifiers())) throw new NoSuchFieldException(name);
        return value;
    }

    private static Method method(Class<?> owner, String name, Class<?> type, boolean isStatic,
                                 Class<?>... args) throws NoSuchMethodException {
        Method value = owner.getDeclaredMethod(name, args);
        if (value.getReturnType() != type || Modifier.isStatic(value.getModifiers()) != isStatic) {
            throw new NoSuchMethodException(name);
        }
        return value;
    }
}
