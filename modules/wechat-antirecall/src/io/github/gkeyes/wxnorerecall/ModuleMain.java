package io.github.gkeyes.wxnorerecall;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import org.json.JSONObject;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * LSPosed entry point (LibXposed API 102).
 *
 * <p>Load order per WeChat process:
 * <ol>
 *   <li>{@code onModuleLoaded} — process gate; every non-main process detaches immediately.</li>
 *   <li>{@code onPackageLoaded} — install the DB safety net (class-name based, no scan needed).</li>
 *   <li>{@code Application#attach} — context is available; restore hooks from cache or scan dex.</li>
 * </ol>
 */
public final class ModuleMain extends XposedModule {

    private final Config mConfig = new Config();
    private volatile boolean mMainProcess;
    private volatile boolean mStarted;
    private volatile ClassLoader mCl;
    private volatile ApplicationInfo mInfo;
    private volatile Context mContext;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        String proc = param.getProcessName();
        mMainProcess = !param.isSystemServer()
                && (proc == null || proc.isEmpty() || Const.WECHAT.equals(proc));
        logI("loaded process=" + proc + " main=" + mMainProcess
                + " framework=" + safeFramework() + " api=" + safeApi());
        if (!mMainProcess) {
            try {
                detach();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!mMainProcess || mStarted) return;
        if (!Const.WECHAT.equals(param.getPackageName())) return;
        mStarted = true;
        mCl = param.getDefaultClassLoader();
        mInfo = param.getApplicationInfo();
        logI("package loaded apk=" + (mInfo == null ? "?" : mInfo.sourceDir));
        mConfig.reload(null, this);
        try {
            Hooks.installDbNet(this, mCl, mConfig);
        } catch (Throwable t) {
            logE("db net failed", t);
        }
        hookAttach();
    }

    /**
     * WeChat ships a Tinker hot-fix patch. Resolving classes before that patch is installed yields
     * the stale base-APK copies, and every hook silently misses. So: capture the Context in
     * attach(), then resolve and hook after Application#onCreate has run, with the live loader.
     */
    private void hookAttach() {
        try {
            Method attach = Application.class.getDeclaredMethod("attach", Context.class);
            hook(attach)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.attach")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object arg = chain.getArg(0);
                            if (arg instanceof Context) {
                                Context ctx = (Context) arg;
                                mContext = ctx;
                                Reporter.setContext(ctx);
                                mConfig.reload(ctx, this);
                            }
                        } catch (Throwable t) {
                            logE("attach interceptor failed", t);
                        }
                        return result;
                    });
            logI("Application#attach hooked");
        } catch (Throwable t) {
            logE("attach hook failed", t);
        }

        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            hook(onCreate)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wxnorerecall.onCreate")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object app = chain.getThisObject();
                            ClassLoader live = app instanceof Context
                                    ? ((Context) app).getClassLoader() : mCl;
                            if (live != null) mCl = live;
                            logI("post-create loader=" + (live == null ? "null" : live.getClass().getName()
                                    + "@" + Integer.toHexString(System.identityHashCode(live))
                                    + " parent=" + (live.getParent() == null ? "null"
                                    : live.getParent().getClass().getName())));
                            resolveAsync();
                        } catch (Throwable t) {
                            logE("post-create install failed", t);
                        }
                        return result;
                    });
            logI("Application#onCreate hooked");
        } catch (Throwable t) {
            logE("onCreate hook failed", t);
            resolveAsync();
        }
    }

    private void resolveAsync() {
        final ClassLoader cl = mCl;
        final ApplicationInfo info = mInfo;
        if (cl == null || info == null) return;
        Thread t = new Thread(() -> {
            try {
                resolveAndInstall(cl, info);
            } catch (Throwable e) {
                logE("resolve failed", e);
                reportStatus("failed", String.valueOf(e));
            }
        }, "wxnorerecall-scan");
        t.setDaemon(true);
        t.start();
    }

    private void resolveAndInstall(ClassLoader cl, ApplicationInfo info) {
        String identity = identity(info);
        File cacheFile = new File(cacheDir(info), "wxnr-cache.json");
        long t0 = System.currentTimeMillis();

        Cache.Entry cached = Cache.read(cacheFile, identity);
        if (cached != null) {
            installHooks(cached, cl);
            if (hooksReady(cached)) {
                logI("cache restore ok in " + (System.currentTimeMillis() - t0) + "ms");
                reportStatus(Hooks.xmlInstalled || Hooks.peerInstalled ? "ok" : "partial", "cache");
                return;
            }
            logI("cache stale, rescanning");
        }

        File[] sources = sources(info);
        List<DexScanner.Hit> hits;
        try {
            hits = DexScanner.scan(sources, Hooks.EXACT_ANCHORS, Hooks.SUB_ANCHORS, null);
        } catch (Throwable t) {
            logE("scan failed", t);
            reportStatus(Hooks.dbInstalled ? "partial" : "failed", "scan-error");
            return;
        }
        long t1 = System.currentTimeMillis();
        logI("scan finished: " + hits.size() + " candidate methods from " + sources.length
                + " source(s) in " + (t1 - t0) + "ms");
        for (DexScanner.Hit h : hits) {
            logI("candidate " + h.dex + " " + h.descriptor() + " matched=" + h.matched);
        }

        DexScanner.Hit peer = Hooks.pickPeer(hits);
        DexScanner.Hit self = Hooks.pickSelf(hits);
        DexScanner.Hit xml = Hooks.pickXml(hits);
        DexScanner.Hit bizchat = Hooks.pickBizchat(hits);
        DexScanner.Hit storage = Hooks.pickStorageAnchor(hits);
        List<DexScanner.Hit> callers = peer == null ? new ArrayList<>() : DexScanner.callers(sources, peer);
        DexScanner.Hit guard = Hooks.pickGuard(callers, peer);
        logI("picked peer=" + name(peer) + " self=" + name(self) + " xml=" + name(xml)
                + " guard=" + name(guard) + " bizchat=" + name(bizchat) + " storage=" + name(storage));

        Cache.Entry entry = new Cache.Entry(peer, self, xml, guard, bizchat, storage);
        installHooks(entry, cl);
        Cache.save(cacheFile, identity, entry);
        String state = (Hooks.xmlInstalled || Hooks.peerInstalled) ? "ok"
                : (Hooks.storageInstalled || Hooks.dbInstalled) ? "partial" : "failed";
        reportStatus(state, "scan");
    }

    private void installHooks(Cache.Entry e, ClassLoader cl) {
        if (e.peer != null) Hooks.installPeer(this, cl, e.peer, mConfig);
        if (e.self != null) Hooks.installSelf(this, cl, e.self, mConfig);
        if (e.xml != null) Hooks.installXml(this, cl, e.xml, mConfig);
        if (e.guard != null) Hooks.installGuard(this, cl, e.guard, mConfig);
        if (e.bizchat != null) Hooks.installGuard(this, cl, e.bizchat, mConfig);
        if (e.storage != null) Hooks.installStorageNet(this, cl, e.storage, mConfig);
        if (e.storage != null) Hooks.installMessageGuards(this, cl, e.storage, mConfig);
        Hooks.installRevokeListener(this, cl, mConfig);
    }

    private boolean hooksReady(Cache.Entry e) {
        return (e.xml == null || Hooks.xmlInstalled)
                && (e.peer == null || Hooks.peerInstalled)
                && (e.self == null || Hooks.selfInstalled)
                && (e.guard == null || Hooks.guardInstalled)
                && (e.storage == null || Hooks.storageInstalled);
    }

    private static String name(DexScanner.Hit h) {
        return h == null ? "none" : h.descriptor();
    }

    private File[] sources(ApplicationInfo info) {
        List<File> out = new ArrayList<>();
        if (info.sourceDir != null) out.add(new File(info.sourceDir));
        if (info.splitSourceDirs != null) {
            for (String s : info.splitSourceDirs) {
                if (s != null) out.add(new File(s));
            }
        }
        return out.toArray(new File[0]);
    }

    private File cacheDir(ApplicationInfo info) {
        Context ctx = mContext;
        if (ctx != null && ctx.getCacheDir() != null) return ctx.getCacheDir();
        File f = new File(info.dataDir, "cache");
        if (!f.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            f.mkdirs();
        }
        return f;
    }

    private String identity(ApplicationInfo info) {
        long versionCode = 0L;
        Context ctx = mContext;
        if (ctx != null) {
            try {
                PackageInfo pi = ctx.getPackageManager().getPackageInfo(Const.WECHAT, 0);
                versionCode = pi.versionCode;
            } catch (Throwable ignored) {
            }
        }
        File apk = info.sourceDir == null ? null : new File(info.sourceDir);
        long size = apk == null ? 0L : apk.length();
        long mtime = apk == null ? 0L : apk.lastModified();
        return versionCode + ":" + size + ":" + mtime;
    }

    private String wechatVersion() {
        Context ctx = mContext;
        if (ctx == null) return "?";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(Const.WECHAT, 0);
            return pi.versionName + "/" + pi.versionCode;
        } catch (Throwable t) {
            return "?";
        }
    }

    private void reportStatus(String state, String how) {
        try {
            JSONObject o = new JSONObject();
            o.put("ts", System.currentTimeMillis());
            o.put("state", state);
            o.put("how", how);
            o.put("framework", safeFramework());
            o.put("api", safeApi());
            o.put("wechat", wechatVersion());
            o.put("peer", Hooks.peerDesc);
            o.put("self", Hooks.selfDesc);
            o.put("xml", Hooks.xmlDesc);
            o.put("db", Hooks.dbDesc);
            o.put("guard", Hooks.guardDesc);
            o.put("storage", Hooks.storageDesc);
            o.put("peerOk", Hooks.peerInstalled);
            o.put("selfOk", Hooks.selfInstalled);
            o.put("xmlOk", Hooks.xmlInstalled);
            o.put("dbOk", Hooks.dbInstalled);
            o.put("guardOk", Hooks.guardInstalled);
            o.put("storageOk", Hooks.storageInstalled);
            o.put("msgGuard", Hooks.msgguardDesc);
            o.put("msgGuardOk", Hooks.msgguardInstalled);
            o.put("listener", Hooks.listenerDesc);
            o.put("listenerOk", Hooks.listenerInstalled);
            Reporter.status(o);
            logI("status " + o);
        } catch (Throwable t) {
            logE("status report failed", t);
        }
    }

    private String safeFramework() {
        try {
            return getFrameworkName() + " " + getFrameworkVersion();
        } catch (Throwable t) {
            return "?";
        }
    }

    private int safeApi() {
        try {
            return getApiVersion();
        } catch (Throwable t) {
            return -1;
        }
    }

    private void logI(String msg) {
        Log.i(Const.TAG, msg);
        try {
            log(Log.INFO, Const.TAG, msg);
        } catch (Throwable ignored) {
        }
    }

    private void logE(String msg, Throwable t) {
        Log.e(Const.TAG, msg, t);
        try {
            log(Log.ERROR, Const.TAG, msg, t);
        } catch (Throwable ignored) {
        }
    }
}
