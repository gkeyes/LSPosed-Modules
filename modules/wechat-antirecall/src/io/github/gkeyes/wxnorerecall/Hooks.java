package io.github.gkeyes.wxnorerecall;

import android.content.ContentValues;
import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Hook layers, ordered from the most upstream (sysmsg parse) to the most downstream (message
 * row write). Every layer logs once per process so a single recall shows which path the build
 * actually takes — the previous version only hooked "the" revoke method and silently missed the
 * real path.
 *
 * <pre>
 *   ja.d  (sysmsg XML parser)        -> null out ".sysmsg.$type"  == the revoke never exists
 *   u.j7  (BigBall sysmsg consumer)  -> same map mutation, second chance
 *   u.c   (doRevokeMsg)              -> row rewrite for a peer recall
 *   d1.J  (NetSceneRevokeMsg)        -> row rewrite for your own recall
 *   g9.Sd (message storage update)   -> last net: refuse type-10000 revoke rows
 * </pre>
 */
final class Hooks {

    static final String A_DO_REVOKE = "doRevokeMsg xmlSrvMsgId=%d talker=%s isGet=%s";
    static final String A_DO_REVOKE_ANY = "doRevokeMsg";
    static final String A_XML_TAG = "MicroMsg.SDK.XmlParser";
    static final String A_XML_FMT = "[ %s ]";
    static final String A_SELF_SCENE = "MicroMsg.NetSceneRevokeMsg";
    static final String A_BIZCHAT = "MicroMsg.BizChatSysCmdMsgConsumerHandleRevokeMsg";
    static final String A_STORAGE = "getTableNameByLocalId";
    static final String A_REVOKE = "revokemsg";
    static final String A_REPLACE = "replacemsg";

    static final String[] EXACT_ANCHORS = {A_DO_REVOKE, A_XML_TAG, A_XML_FMT};
    static final String[] SUB_ANCHORS = {A_DO_REVOKE_ANY, A_REVOKE, A_REPLACE, A_SELF_SCENE,
            "invokeMessage", "newmsgid", A_BIZCHAT, A_STORAGE};

    static volatile boolean peerInstalled;
    static volatile boolean selfInstalled;
    static volatile boolean xmlInstalled;
    static volatile boolean dbInstalled;
    static volatile boolean guardInstalled;
    static volatile boolean storageInstalled;
    static volatile boolean msgguardInstalled;
    static volatile boolean listenerInstalled;
    static volatile String peerDesc = "";
    static volatile String selfDesc = "";
    static volatile String xmlDesc = "";
    static volatile String dbDesc = "";
    static volatile String guardDesc = "";
    static volatile String storageDesc = "";
    static volatile String msgguardDesc = "";
    static volatile String listenerDesc = "";

    private static final Set<String> LAYERS = Collections.synchronizedSet(new HashSet<>());

    private static final String[] DB_CLASSES = {
            "com.tencent.wcdb.database.SQLiteDatabase",
            "android.database.sqlite.SQLiteDatabase"
    };

    private Hooks() {
    }

    /** One line per layer per process: this is the trace that tells us what actually runs. */
    static void diag(String layer, String detail) {
        try {
            if (!LAYERS.add(layer)) return;
            Reporter.event("diag", layer, 0L, detail);
            Log.i(Const.TAG, "layer hit: " + layer + " " + detail);
        } catch (Throwable ignored) {
        }
    }

    static boolean selfPath() {
        try {
            for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                if (e.getClassName().startsWith("com.tencent.mm.modelsimple.")) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // -------------------------------------------------------------- selection

    static DexScanner.Hit pickPeer(List<DexScanner.Hit> hits) {
        for (DexScanner.Hit h : hits) {
            if (h.matched.contains(A_DO_REVOKE) && peerShape(h)) return h;
        }
        for (DexScanner.Hit h : hits) {
            if (h.matched.contains(A_DO_REVOKE_ANY) && peerShape(h)) return h;
        }
        for (DexScanner.Hit h : hits) {
            if (peerShape(h) && (h.matched.contains(A_REVOKE) || h.matched.contains(A_REPLACE))) return h;
        }
        return null;
    }

    static boolean peerShape(DexScanner.Hit h) {
        if (!"V".equals(h.ret) || h.params.length != 6) return false;
        return "Ljava/lang/String;".equals(h.params[0]) && "J".equals(h.params[1]);
    }

    static DexScanner.Hit pickSelf(List<DexScanner.Hit> hits) {
        for (DexScanner.Hit h : hits) {
            if (!h.matched.contains(A_SELF_SCENE)) continue;
            if (!"V".equals(h.ret) || h.params.length != 4) continue;
            if (!"Ljava/lang/String;".equals(h.params[0])) continue;
            if (!"Ljava/lang/String;".equals(h.params[1])) continue;
            if (!"Ljava/lang/String;".equals(h.params[3])) continue;
            return h;
        }
        return null;
    }

    static DexScanner.Hit pickXml(List<DexScanner.Hit> hits) {
        for (DexScanner.Hit h : hits) {
            if (!h.matched.contains(A_XML_TAG) || !h.matched.contains(A_XML_FMT)) continue;
            if (!"Ljava/util/Map;".equals(h.ret)) continue;
            if (h.params.length != 3) continue;
            if (!"Ljava/lang/String;".equals(h.params[0])) continue;
            return h;
        }
        return null;
    }

    static DexScanner.Hit pickBizchat(List<DexScanner.Hit> hits) {
        // (String talker, Map sysmsg, NetScene) -> q0 : the biz-chat sysmsg consumer.
        for (DexScanner.Hit h : hits) {
            if (h.params.length != 3) continue;
            if (!"Ljava/lang/String;".equals(h.params[0])) continue;
            if (!"Ljava/util/Map;".equals(h.params[1])) continue;
            if (h.matched.contains(A_BIZCHAT) || h.matched.contains(A_DO_REVOKE_ANY)) return h;
        }
        for (DexScanner.Hit h : hits) {
            if (h.params.length != 3) continue;
            if (!"Ljava/lang/String;".equals(h.params[0])) continue;
            if (!"Ljava/util/Map;".equals(h.params[1])) continue;
            if (h.matched.contains(A_REVOKE)) return h;
        }
        return null;
    }

    static DexScanner.Hit pickStorageAnchor(List<DexScanner.Hit> hits) {
        for (DexScanner.Hit h : hits) {
            if (!h.matched.contains(A_STORAGE)) continue;
            if (h.params.length >= 1 && h.params[0].startsWith("Lcom/tencent/mm/storage/")) return h;
        }
        for (DexScanner.Hit h : hits) {
            if (h.matched.contains(A_STORAGE)) return h;
        }
        return null;
    }

    /** The sysmsg consumer that calls doRevokeMsg — preferred over doRevokeMsg itself. */
    static DexScanner.Hit pickGuard(List<DexScanner.Hit> callers, DexScanner.Hit peer) {
        if (callers == null) return null;
        for (DexScanner.Hit h : callers) {
            if (peer != null && h.owner.equals(peer.owner) && h.params.length == 3) return h;
        }
        for (DexScanner.Hit h : callers) {
            if (h.params.length == 3 && "Ljava/util/Map;".equals(h.params[1])) return h;
        }
        return null;
    }

    // -------------------------------------------------------------- layer: xml parser

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void installXml(XposedModule api, ClassLoader cl, DexScanner.Hit hit, Config cfg) {
        Method m = DexScanner.resolve(cl, hit);
        if (m == null) {
            Log.w(Const.TAG, "xml: cannot resolve " + hit.descriptor());
            return;
        }
        if (!Map.class.isAssignableFrom(m.getReturnType())) return;
        try {
            api.hook(m)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.xml")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (!(result instanceof Map)) return result;
                        try {
                            Map map = (Map) result;
                            Object type = map.get(".sysmsg.$type");
                            if (!A_REVOKE.equals(str(type))) return result;
                            String talker = str(map.get(".sysmsg.revokemsg.session"));
                            long svrId = parseLong(str(map.get(".sysmsg.revokemsg.newmsgid")));
                            String tip = str(map.get(".sysmsg.revokemsg.replacemsg"));
                            cfg.reload(Reporter.CONTEXT, api);
                            diag("xml", tip);
                            boolean self = selfPath();
                            boolean block = self ? cfg.blockSelf : cfg.blockPeer;
                            if (block) {
                                // The proven upstream block (wcx / WeKit / Magician): with no
                                // sysmsg type there is nothing to revoke — no tip, no row rewrite.
                                map.put(".sysmsg.$type", "");
                            } else if (cfg.rewriteTip) {
                                map.put(".sysmsg.revokemsg.replacemsg", notice(tip));
                            }
                            if (cfg.logEvents && Reporter.firstSighting("revoke|" + talker + "|" + svrId)) {
                                Reporter.event(self ? "self" : "peer", talker, svrId, tip);
                                if (cfg.toast) Reporter.toast(notice(tip));
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "xml hook error", t);
                        }
                        return result;
                    });
            xmlInstalled = true;
            xmlDesc = hit.descriptor();
            Log.i(Const.TAG, "xml hook installed: " + xmlDesc);
        } catch (Throwable t) {
            Log.w(Const.TAG, "xml hook failed", t);
        }
    }

    // -------------------------------------------------------------- layer: sysmsg consumer

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void installGuard(XposedModule api, ClassLoader cl, DexScanner.Hit hit, Config cfg) {
        Method m = DexScanner.resolve(cl, hit);
        if (m == null) {
            Log.w(Const.TAG, "guard: cannot resolve " + hit.descriptor());
            return;
        }
        try {
            api.hook(m)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.guard")
                    .intercept(chain -> {
                        try {
                            diag("sysmsg-consumer", hit.name);
                            Object arg = chain.getArg(1);
                            if (arg instanceof Map) {
                                Map map = (Map) arg;
                                if (A_REVOKE.equals(str(map.get(".sysmsg.$type")))) {
                                    cfg.reload(Reporter.CONTEXT, api);
                                    if (cfg.blockPeer) {
                                        map.put(".sysmsg.$type", "");
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "guard hook error", t);
                        }
                        return chain.proceed();
                    });
            guardInstalled = true;
            guardDesc = hit.descriptor();
            Log.i(Const.TAG, "sysmsg consumer guarded: " + guardDesc);
        } catch (Throwable t) {
            Log.w(Const.TAG, "guard hook failed", t);
        }
    }

    // -------------------------------------------------------------- layer: doRevokeMsg

    static void installPeer(XposedModule api, ClassLoader cl, DexScanner.Hit hit, Config cfg) {
        Method m = DexScanner.resolve(cl, hit);
        if (m == null) {
            Log.w(Const.TAG, "peer: cannot resolve " + hit.descriptor());
            return;
        }
        if (m.getReturnType() != void.class) return;
        Class<?>[] ps = m.getParameterTypes();
        if (ps.length != 6 || ps[0] != String.class || ps[1] != long.class) return;
        try {
            api.hook(m)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.peer")
                    .intercept(chain -> {
                        try {
                            diag("doRevokeMsg", hit.name);
                            cfg.reload(Reporter.CONTEXT, api);
                            if (cfg.blockPeer) {
                                String talker = "";
                                long svrId = 0L;
                                Object a0 = chain.getArg(0);
                                Object a1 = chain.getArg(1);
                                if (a0 instanceof String) talker = (String) a0;
                                if (a1 instanceof Number) svrId = ((Number) a1).longValue();
                                String tip = findTip(chain);
                                if (cfg.logEvents && Reporter.firstSighting("revoke|" + talker + "|" + svrId)) {
                                    Reporter.event("peer", talker, svrId, tip);
                                    if (cfg.toast) Reporter.toast(notice(tip));
                                }
                                return null;
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "peer hook error", t);
                        }
                        return chain.proceed();
                    });
            peerInstalled = true;
            peerDesc = hit.descriptor();
            Log.i(Const.TAG, "peer hook installed: " + peerDesc);
        } catch (Throwable t) {
            Log.w(Const.TAG, "peer hook failed", t);
        }
    }

    // -------------------------------------------------------------- layer: self recall

    static void installSelf(XposedModule api, ClassLoader cl, DexScanner.Hit hit, Config cfg) {
        Method m = DexScanner.resolve(cl, hit);
        if (m == null) {
            Log.w(Const.TAG, "self: cannot resolve " + hit.descriptor());
            return;
        }
        if (m.getReturnType() != void.class) return;
        try {
            api.hook(m)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.self")
                    .intercept(chain -> {
                        try {
                            diag("self-revoke", hit.name);
                            cfg.reload(Reporter.CONTEXT, api);
                            if (cfg.blockSelf) {
                                Object a0 = chain.getArg(0);
                                String talker = a0 instanceof String ? (String) a0 : "";
                                if (cfg.logEvents) Reporter.event("self", talker, 0L, "你撤回了一条消息");
                                if (cfg.toast) Reporter.toast("已拦截你自己撤回的消息");
                                return null;
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "self hook error", t);
                        }
                        return chain.proceed();
                    });
            selfInstalled = true;
            selfDesc = hit.descriptor();
            Log.i(Const.TAG, "self hook installed: " + selfDesc);
        } catch (Throwable t) {
            Log.w(Const.TAG, "self hook failed", t);
        }
    }

    // -------------------------------------------------------------- layer: MessageInfo guards

    /** WeChat marks a recalled message by switching it to one of these "native recall" types. */
    private static final int[] REVOKE_TYPES = {268445456, 268445458, 285222674};

    static boolean isRevokeType(int type) {
        for (int t : REVOKE_TYPES) {
            if (t == type) return true;
        }
        return false;
    }

    /**
     * The decisive layer: every revoke path (inbound sysmsg, own recall, sync backfill) has to
     * flip the MessageInfo to a recall type and rewrite its content. Refusing those two writes
     * keeps the message untouched no matter which higher-level method drove it — this is what
     * survives ART inlining of the callers.
     */
    static void installMessageGuards(XposedModule api, ClassLoader cl, DexScanner.Hit anchor, Config cfg) {
        if (anchor == null || anchor.params.length < 1) return;
        Class<?> msg;
        try {
            msg = Class.forName(strip(anchor.params[0]), false, cl);
        } catch (Throwable t) {
            Log.w(Const.TAG, "guards: cannot load MessageInfo", t);
            return;
        }
        Method setType = findMethodByParams(msg, "setType", int.class);
        Method setContent = findMethodByParams(msg, "a1", String.class);
        int hooked = 0;

        if (setType != null) {
            try {
                api.hook(setType)
                        .setPriority(XposedInterface.PRIORITY_HIGHEST)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wxnorerecall.setType")
                        .intercept(chain -> {
                            try {
                                Object v = chain.getArg(0);
                                int type = v instanceof Number ? ((Number) v).intValue() : 0;
                                if (isRevokeType(type)) {
                                    diag("setType", "type=" + type);
                                    cfg.reload(Reporter.CONTEXT, api);
                                    if (cfg.blockPeer || cfg.blockSelf) {
                                        if (cfg.logEvents) {
                                            Reporter.event("setType", "", type, "拦截撤回类型 " + type);
                                        }
                                        if (cfg.toast) Reporter.toast("已拦截撤回");
                                        return null;
                                    }
                                }
                            } catch (Throwable t) {
                                Log.w(Const.TAG, "setType hook error", t);
                            }
                            return chain.proceed();
                        });
                hooked++;
                Log.i(Const.TAG, "MessageInfo.setType guarded");
            } catch (Throwable t) {
                Log.w(Const.TAG, "setType hook failed", t);
            }
        }

        if (setContent != null) {
            try {
                api.hook(setContent)
                        .setPriority(XposedInterface.PRIORITY_HIGHEST)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wxnorerecall.setContent")
                        .intercept(chain -> {
                            try {
                                Object v = chain.getArg(0);
                                if (v instanceof String && isRevokeTip((String) v)) {
                                    diag("setContent", (String) v);
                                    cfg.reload(Reporter.CONTEXT, api);
                                    if (cfg.blockPeer || cfg.blockSelf) {
                                        return null;
                                    }
                                }
                            } catch (Throwable t) {
                                Log.w(Const.TAG, "setContent hook error", t);
                            }
                            return chain.proceed();
                        });
                hooked++;
                Log.i(Const.TAG, "MessageInfo content guarded");
            } catch (Throwable t) {
                Log.w(Const.TAG, "setContent hook failed", t);
            }
        }
        msgguardInstalled = hooked > 0;
        msgguardDesc = hooked + "/2 (" + msg.getSimpleName() + ")";
    }

    /** "你撤回了一条消息" / "「张三」撤回了一条消息" — never a normal chat message. */
    static boolean isRevokeTip(String s) {
        if (s == null || s.isEmpty() || s.length() > 200) return false;
        if (s.contains("撤回了一条消息") || s.contains("撤回一条消息")) return true;
        return s.contains("revoked a message") || s.contains("recalled a message");
    }

    static Method findMethodByParams(Class<?> cls, String name, Class<?>... params) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException e) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    // -------------------------------------------------------------- layer: revoke listener

    static void installRevokeListener(XposedModule api, ClassLoader cl, Config cfg) {
        try {
            Class<?> cls = Class.forName("com.tencent.mm.ui.chatting.RevokeMsgListener", false, cl);
            Method callback = null;
            for (Method m : cls.getDeclaredMethods()) {
                if ("callback".equals(m.getName()) && m.getParameterCount() == 1) {
                    callback = m;
                    break;
                }
            }
            if (callback == null) return;
            final Method cb = callback;
            api.hook(cb)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.revokeListener")
                    .intercept(chain -> {
                        try {
                            diag("revokeListener", "callback");
                            cfg.reload(Reporter.CONTEXT, api);
                            if (cfg.blockPeer || cfg.blockSelf) {
                                return Boolean.FALSE; // do not consume / handle the revoke event
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "revoke listener hook error", t);
                        }
                        return chain.proceed();
                    });
            listenerInstalled = true;
            listenerDesc = "RevokeMsgListener.callback";
            Log.i(Const.TAG, "RevokeMsgListener.callback guarded");
        } catch (Throwable t) {
            Log.w(Const.TAG, "revoke listener not hooked: " + t);
        }
    }


    // -------------------------------------------------------------- layer: message storage

    /**
     * Hooks the message-row update used by both revoke paths ({@code g9.Sd(long, MessageInfo,
     * boolean)}) and refuses rows that carry a recall type or recall text. Found by shape from
     * the storage class, so it survives the per-build renaming of every other method.
     */
    static void installStorageNet(XposedModule api, ClassLoader cl, DexScanner.Hit anchor, Config cfg) {
        if (anchor == null || anchor.params.length < 1) return;
        Class<?> storage;
        Class<?> msg;
        try {
            storage = Class.forName(strip(anchor.owner), false, cl);
            msg = Class.forName(strip(anchor.params[0]), false, cl);
        } catch (Throwable t) {
            Log.w(Const.TAG, "storage: cannot load classes", t);
            return;
        }
        Method update = null;
        for (Method m : storage.getDeclaredMethods()) {
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length == 3 && ps[0] == long.class && ps[1] == msg && ps[2] == boolean.class
                    && m.getReturnType() == int.class) {
                update = m;
                break;
            }
        }
        if (update == null) {
            Log.w(Const.TAG, "storage: update method not found in " + anchor.owner);
            return;
        }
        final Method getType = findMethod(msg, "getType");
        final Method convertTo = findMethod(msg, "convertTo");
        if (getType == null || convertTo == null) {
            Log.w(Const.TAG, "storage: MessageInfo accessors not found");
            return;
        }
        try {
            update.setAccessible(true);
            api.hook(update)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.storage")
                    .intercept(chain -> {
                        try {
                            Object message = chain.getArg(1);
                            if (message != null) {
                                Object type = getType.invoke(message);
                                int typeValue = type instanceof Number ? ((Number) type).intValue() : -1;
                                if (typeValue == 10000 || isRevokeType(typeValue)) {
                                    ContentValues cv = (ContentValues) convertTo.invoke(message);
                                    String content = cv == null ? null : cv.getAsString("content");
                                    if (isRevokeType(typeValue) || looksLikeRevoke(content)) {
                                        cfg.reload(Reporter.CONTEXT, api);
                                        diag("storage", content);
                                        if (cfg.logEvents) {
                                            Reporter.event("storage", "", 0L, content);
                                        }
                                        if (cfg.toast) Reporter.toast(notice(content));
                                        if (cfg.dbNet) return 1;
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(Const.TAG, "storage hook error", t);
                        }
                        return chain.proceed();
                    });
            storageInstalled = true;
            storageDesc = update.getDeclaringClass().getSimpleName() + "." + update.getName()
                    + "(" + msg.getSimpleName() + ")";
            Log.i(Const.TAG, "storage net installed: " + storageDesc);
        } catch (Throwable t) {
            Log.w(Const.TAG, "storage hook failed", t);
        }
    }

    // -------------------------------------------------------------- wcdb safety net

    static void installDbNet(XposedModule api, ClassLoader cl, Config cfg) {
        int installed = 0;
        for (String cn : DB_CLASSES) {
            Class<?> cls;
            try {
                cls = Class.forName(cn, false, cl);
            } catch (Throwable t) {
                continue;
            }
            List<Method> candidates = new ArrayList<>();
            Class<?> cur = cls;
            while (cur != null && cur != Object.class) {
                for (Method m : cur.getDeclaredMethods()) {
                    if (isDbWrite(m)) candidates.add(m);
                }
                cur = cur.getSuperclass();
            }
            for (Method m : candidates) {
                try {
                    api.hook(m)
                            .setPriority(XposedInterface.PRIORITY_HIGHEST)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wxnorerecall.db." + cls.getSimpleName() + "." + m.getName())
                            .intercept(chain -> {
                                try {
                                    if (cfg.dbNet && isRevokeWrite(chain)) {
                                        ContentValues cv = contentValues(chain);
                                        String content = cv == null ? "" : safeString(cv, "content");
                                        cfg.reload(Reporter.CONTEXT, api);
                                        diag("wcdb", content);
                                        if (cfg.logEvents) Reporter.event("db", "", 0L, content);
                                        if (cfg.toast) Reporter.toast(notice(content));
                                        return fakeResult(m.getReturnType());
                                    }
                                } catch (Throwable t) {
                                    Log.w(Const.TAG, "db hook error", t);
                                }
                                return chain.proceed();
                            });
                    installed++;
                } catch (Throwable t) {
                    Log.w(Const.TAG, "db hook failed: " + m, t);
                }
            }
            if (installed > 0) {
                dbDesc = cn;
                break;
            }
        }
        dbInstalled = installed > 0;
        Log.i(Const.TAG, "db net: " + installed + " methods (" + dbDesc + ")");
    }

    private static boolean isDbWrite(Method m) {
        String n = m.getName();
        if (!("update".equals(n) || "updateWithOnConflict".equals(n) || "insert".equals(n)
                || "insertOrThrow".equals(n) || "insertWithOnConflict".equals(n)
                || "replace".equals(n) || "replaceOrThrow".equals(n))) {
            return false;
        }
        Class<?>[] ps = m.getParameterTypes();
        if (ps.length < 3 || ps[0] != String.class) return false;
        for (Class<?> p : ps) {
            if (p == ContentValues.class) return true;
        }
        return false;
    }

    private static boolean isRevokeWrite(XposedInterface.Chain chain) {
        Object t0;
        try {
            t0 = chain.getArg(0);
        } catch (Throwable t) {
            return false;
        }
        if (!(t0 instanceof String)) return false;
        String table = (String) t0;
        if (!"message".equals(table) && !table.startsWith("message_")) return false;
        ContentValues cv = contentValues(chain);
        if (cv == null) return false;
        Integer type = safeInt(cv, "type");
        if (type == null || type != 10000) return false;
        String content = safeString(cv, "content");
        if (content == null) content = safeString(cv, "x0");
        return looksLikeRevoke(content);
    }

    private static ContentValues contentValues(XposedInterface.Chain chain) {
        for (int i = 1; i < 10; i++) {
            Object a;
            try {
                a = chain.getArg(i);
            } catch (Throwable t) {
                return null;
            }
            if (a instanceof ContentValues) return (ContentValues) a;
        }
        return null;
    }

    private static Integer safeInt(ContentValues cv, String key) {
        try {
            return cv.getAsInteger(key);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String safeString(ContentValues cv, String key) {
        try {
            return cv.getAsString(key);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object fakeResult(Class<?> ret) {
        if (ret == long.class) return 1L;
        if (ret == int.class) return 1;
        if (ret == boolean.class) return Boolean.TRUE;
        return null;
    }

    // -------------------------------------------------------------- helpers

    static Method findMethod(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            for (Method m : cur.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    return m;
                }
                if (m.getName().equals(name) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    return m;
                }
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    static String strip(String desc) {
        if (desc.startsWith("L") && desc.endsWith(";")) {
            return desc.substring(1, desc.length() - 1).replace('/', '.');
        }
        return desc.replace('/', '.');
    }

    private static String findTip(XposedInterface.Chain chain) {
        for (int i = 0; i < 6; i++) {
            Object a;
            try {
                a = chain.getArg(i);
            } catch (Throwable t) {
                break;
            }
            if (a instanceof String) {
                String s = (String) a;
                if (s.contains("撤回") || s.contains(A_REVOKE)) return s;
            }
        }
        return "对方撤回了一条消息";
    }

    static String notice(String tip) {
        if (tip == null || tip.isEmpty()) return "对方尝试撤回了一条消息";
        String t = tip.trim();
        if (t.contains("撤回了一条消息")) return t.replace("撤回了一条消息", "尝试撤回了一条消息");
        if (t.contains("撤回一条消息")) return t.replace("撤回一条消息", "尝试撤回一条消息");
        if (t.contains("消息已撤回")) return t.replace("消息已撤回", "消息已被尝试撤回");
        return t + "（已拦截撤回）";
    }

    static boolean looksLikeRevoke(String s) {
        if (s == null || s.isEmpty()) return false;
        String t = s.toLowerCase(Locale.ROOT);
        return t.contains("撤回") || t.contains("revokemsg")
                || t.contains("recalled a message") || t.contains("消息已撤回");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Throwable t) {
            return 0L;
        }
    }
}
