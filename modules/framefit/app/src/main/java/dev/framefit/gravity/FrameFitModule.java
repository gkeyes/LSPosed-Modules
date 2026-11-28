package dev.framefit.gravity;

import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * API 102. Installs only in system_server. No broadcasts, disk writes or system settings.
 *
 * <p>One preference moves the narrow OEM compat frame to the physical left or right edge. The
 * platform still computes every rectangle; only the horizontal gravity argument of
 * {@code positionCompatBounds} is replaced, and only for an admitted portrait compat call.
 *
 * <p>Admission keeps every original OEM check (system app, package identity, game, split,
 * runtime fullscreen, bypass and scene). Two cases are added: a portrait frame whose parent
 * orientation is undefined, and a full-display embedded TaskFragment created by the app itself
 * around that activity. The fragment case is only cleared after a positive, read-only proof of
 * the container; its own chosen left/right is then applied by the same arithmetic guard.
 */
public final class FrameFitModule extends XposedModule {
    private static final String TAG = "FrameFit";
    private static final String WM = "com.android.server.wm.";
    private final CallScope<Frame> frames = new CallScope<>();
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean ready;
    private volatile int side;
    private volatile FullFragmentProof fragmentProof;
    private volatile PortraitAdmission portrait;
    // Diagnostics are a saved switch, not a separate build. Off by default; never writes files.
    private volatile boolean debugLog;
    private SharedPreferences prefs;
    // Some SharedPreferences implementations keep listeners weakly. Keep a strong reference.
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, key) -> {
        if (key == null || "position".equals(key)) readChoice(p);
        if (key == null || "debug_log".equals(key)) readLog(p);
    };

    @Override public synchronized void onSystemServerStarting(SystemServerStartingParam param) {
        if (ready || getApiVersion() < API_102) return;
        ClassLoader loader = param.getClassLoader();
        try {
            Bindings.cls(WM + "BoundsCompatController", loader);
        } catch (ClassNotFoundException e) {
            // Some MIUI images put the implementation in a child loader of services.jar.
            // Learn that loader from the real ActivityRecord, not an invented path or DexClassLoader.
            awaitController(loader);
            return;
        } catch (LinkageError | SecurityException e) { note(e); return; }
        installFor(loader);
    }
    private void awaitController(ClassLoader loader) {
        try {
            Class<?> policy = Bindings.cls(WM + "AppCompatAspectRatioPolicy", loader);
            Field record = Bindings.field(policy, "mActivityRecord");
            Field stub = Bindings.field(record.getType(), "mBoundsCompatControllerStub");
            Method layout = Bindings.method(policy, "resolveAspectRatioRestrictionIfNeeded", void.class, Configuration.class);
            AtomicBoolean attempted = new AtomicBoolean();
            final java.util.concurrent.atomic.AtomicReference<HookHandle> handle = new java.util.concurrent.atomic.AtomicReference<>();
            handle.set(attach(layout, "await-miui-controller", ch -> {
                if (!attempted.get()) try {
                    Object ar = record.get(ch.getThisObject()); Object ctrl = ar == null ? null : stub.get(ar);
                    if (ctrl != null && attempted.compareAndSet(false, true)) {
                        try {
                            Class<?> concrete = ctrl.getClass();
                            if ((WM + "BoundsCompatController").equals(concrete.getName())) installFor(concrete.getClassLoader());
                            else log(Log.WARN, TAG, "Unknown bounds controller; stock layout retained");
                        } finally { HookHandle h = handle.getAndSet(null); if (h != null) h.unhook(); }
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { note(e); }
                return ch.proceed();
            }));
            // Callback may have won a race with publication of its handle.
            if (attempted.get()) { HookHandle h = handle.getAndSet(null); if (h != null) h.unhook(); }
        } catch (Throwable e) { rethrowFatal(e); note(e); }
    }
    private synchronized void installFor(ClassLoader loader) {
        if (ready) return;
        List<HookHandle> installed = new ArrayList<>();
        try {
            Bindings b = new Bindings(loader);
            prefs = getRemotePreferences("framefit");
            prefs.registerOnSharedPreferenceChangeListener(changed);
            readChoice(prefs);
            readLog(prefs);
            String proofState = "ok", portraitState = "ok";
            try { fragmentProof = new FullFragmentProof(loader); fragmentProof.setRelaxed(true); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) { fragmentProof = null; proofState = e.getClass().getSimpleName() + ":" + e.getMessage(); }
            try { portrait = new PortraitAdmission(loader); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) { portrait = null; portraitState = e.getClass().getSimpleName() + ":" + e.getMessage(); }
            if (debugLog) log(Log.INFO, TAG, "diag install proof=" + proofState + " portrait=" + portraitState);
            // Geometry hooks alone cannot alter anything. All hooks stay dormant until ready.
            installed.add(attach(b.position, "narrow-x", this::position));
            installed.add(attach(b.compute, "compute-owner", this::compute));
            installed.add(attach(b.fromUtils, "process-activity", ch -> utils(ch, b)));
            installed.add(attach(b.fromProcess, "process-owner", ch -> process(ch, b)));
            installed.add(attach(b.fromActivity, "activity-owner", ch -> activity(ch, b)));
            if (!deoptimize(b.compute)) {
                // Do not risk moving one path but not another on a runtime without this facility.
                throw new IllegalStateException("cannot deoptimize the direct geometry caller");
            }
            ready = true;
            log(Log.INFO, TAG, "API 102 wide-fold layout hooks ready; stock when no preference");
        } catch (Throwable e) {
            rethrowFatal(e);
            ready = false;
            for (int i = installed.size() - 1; i >= 0; --i) {
                try { installed.get(i).unhook(); } catch (Throwable t) { rethrowFatal(t); }
            }
            if (prefs != null) {
                try { prefs.unregisterOnSharedPreferenceChangeListener(changed); }
                catch (Throwable t) { rethrowFatal(t); }
                prefs = null;
            }
            log(Log.WARN, TAG, "Unsupported ROM or remote preferences unavailable; stock layout retained", e);
        }
    }
    private HookHandle attach(Method m, String id, Hooker h) {
        return hook(m).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(h);
    }
    private void readChoice(SharedPreferences p) {
        try { side = GravityPolicy.fromPreference(p.getString("position", "default")); }
        catch (RuntimeException e) { side = GravityPolicy.STOCK; note(e); }
    }
    private void readLog(SharedPreferences p) {
        try { debugLog = p.getBoolean("debug_log", false); }
        catch (RuntimeException e) { debugLog = false; }
    }
    private static void rethrowFatal(Throwable e) {
        if (e instanceof VirtualMachineError) throw (VirtualMachineError)e;
        if (e instanceof ThreadDeath) throw (ThreadDeath)e;
    }
    private void note(Throwable e) {
        if (warned.compareAndSet(false, true)) log(Log.WARN, TAG, "Layout guard unavailable; leaving call unchanged", e);
    }

    // Frames exist only while the original method is running on THIS thread. No click-time
    // identity crosses Binder/Handler/relaunch; nested calls restore the previous frame.
    private static final class Frame {
        final Object process;
        final String eligiblePkg, route;
        final Point display;
        final float scale;
        final int selected;
        final long fragmentExtent;
        Frame(Object process,String eligiblePkg,String route,Point display,float scale,int selected,long extent) {
            this.process=process; this.eligiblePkg=eligiblePkg; this.route=route;
            this.display=display; this.scale=scale; this.selected=selected; this.fragmentExtent=extent;
        }
        static Frame config(String pkg,String route,int selected,long extent) {
            return pkg==null && extent==0L ? null : new Frame(null,pkg,route,null,0f,selected,extent);
        }
    }
    private boolean active() { return ready && side != GravityPolicy.STOCK; }
    private static final int DIAG_DETAIL_LIMIT = 400;
    private static final long DIAG_QUIET_MS = 1200L;
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> lastLog = new java.util.concurrent.ConcurrentHashMap<>();

    // detail is either the current call's builder or ""; never store it. Keep the 2.7 key and
    // debounce semantics: suppressed calls also update the last-seen timestamp.
    private void diag(String route, String reason, int orientation, String pkg, long extent, CharSequence detail) {
        if (!debugLog) return;
        int length = detail.length();
        String key = route + ":" + reason + ":" + length;
        long now = android.os.SystemClock.elapsedRealtime();
        Long last = lastLog.put(key, now);
        if (last != null && now - last < DIAG_QUIET_MS) return;
        String det = length == 0 ? "" : (length > DIAG_DETAIL_LIMIT
                ? detail.subSequence(0, DIAG_DETAIL_LIMIT) : detail).toString().replace(' ', ';');
        log(Log.INFO, TAG, "diag " + route + " gate=" + reason + " ori=" + orientation
                + " pkg=" + pkg + " extent=" + (extent == 0 ? "-" : ((int)(extent >>> 32)) + "x" + (int)extent)
                + " side=" + side + " proof=" + (fragmentProof != null) + " portrait=" + (portrait != null)
                + " detail=" + det);
    }
    private Object inside(Frame f, Chain chain) throws Throwable {
        if (f == null && frames.get() == null) return chain.proceed();
        return frames.within(f, chain::proceed);
    }
    private Object activity(Chain ch, Bindings b) throws Throwable {
        Frame f = null;
        if (active()) try {
            Object ctrl = ch.getThisObject();
            Object ar = b.owner.get(ctrl);
            Configuration parent = (Configuration)ch.getArg(0);
            GateDecision gate;
            // Snapshot whether to collect text for this call. A null sink must not change a gate.
            StringBuilder proofDiag = debugLog ? new StringBuilder() : null;
            try {
                gate = b.decide(ar, ctrl, parent, portrait, ch.getArg(2), fragmentProof, proofDiag);
                if (gate == GateDecision.EMBEDDED && fragmentProof == null) gate = GateDecision.fragmentRejection("FRAG_UNAVAILABLE");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                gate = GateDecision.ERROR; note(e); // fail closed; distinguish a reflection error from a policy rejection
            }
            if (proofDiag != null) diag("A", gate.reason, parent == null ? -1 : parent.orientation,
                    gate.pkg, gate.extent, proofDiag);
            f = Frame.config(gate.pkg, "A", side, gate.extent);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { note(e); }
        return inside(f, ch); // never catch or re-run the original call
    }
    private Object process(Chain ch, Bindings b) throws Throwable {
        Frame f = null;
        if (active()) try {
            Object proc = b.process.get(ch.getThisObject());
            if (proc != null) f = new Frame(proc, null, "U", null, 0f, side, 0L);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { note(e); }
        return inside(f, ch);
    }
    private Object utils(Chain ch, Bindings b) throws Throwable {
        Frame prev = frames.get(), f = null;
        if (ready && prev != null && prev.process != null) try {
            Object ar = ch.getArg(4);
            // ProcessCompatController uses WMS's global focus, not necessarily THIS process.
            if (ar != null && b.appProcess.get(ar) == prev.process) {
                ApplicationInfo pi = (ApplicationInfo)b.processInfo.get(prev.process);
                ActivityInfo ai = (ActivityInfo)b.activityInfo.get(ar);
                if (pi != null && ai != null && ai.applicationInfo != null && pi.uid == ai.applicationInfo.uid
                        && pi.packageName != null && pi.packageName.equals(ai.packageName)) {
                    String pkg = null;
                    if (prev.selected != GravityPolicy.STOCK) {
                        Object ctrl = b.arController.get(ar);
                        // A process can retain old state through a fullscreen transition. Require
                        // an actually inset, currently owned activity. First layout is activity().
                        if (ctrl != null && b.wide.getDeclaringClass().isInstance(ctrl)
                                && Boolean.TRUE.equals(b.inCompat.invoke(ctrl))
                                && !Boolean.TRUE.equals(b.activeBypass.invoke(ctrl))) {
                            Configuration cfg = (Configuration)ch.getArg(0);
                            // U never receives the embedded proof, so it has no proof detail to collect.
                            GateDecision g = b.decide(ar, ctrl, cfg, portrait, ch.getArg(2), null, null);
                            diag("U", g.reason, cfg == null ? -1 : cfg.orientation, g.pkg, 0L, "");
                            pkg = g.pkg;
                        } else {
                            diag("U", ctrl == null ? "NO_CTRL" : "BY_COMPAT", -1, null, 0L, "");
                        }
                    }
                    f = Frame.config(pkg, "U", prev.selected, 0L);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { note(e); }
        return inside(f, ch);
    }
    private Object compute(Chain ch) throws Throwable {
        Frame prev = frames.get(), f = null;
        if (ready && prev != null && prev.display == null) {
            Object pkg = ch.getArg(6);
            if (prev.eligiblePkg != null && prev.eligiblePkg.equals(pkg)) {
                float ratio = (Float)ch.getArg(0), scale = (Float)ch.getArg(5);
                Point display = (Point)ch.getArg(1);
                if (ratio > 0 && Float.isFinite(ratio) && scale > 0 && Float.isFinite(scale)
                        && display != null && display.x > 0 && display.y > 0) {
                    boolean change = true;
                    if (prev.fragmentExtent != 0 && (!"A".equals(prev.route)
                            || (Integer)ch.getArg(3) != Configuration.ORIENTATION_PORTRAIT
                            || display.x != (int)(prev.fragmentExtent >>> 32)
                            || display.y != (int)prev.fragmentExtent)) change = false;
                    f = new Frame(null, change ? prev.eligiblePkg : null, prev.route, display, scale,
                            prev.selected, prev.fragmentExtent);
                }
            }
        }
        return inside(f, ch);
    }
    private Object position(Chain ch) throws Throwable {
        Frame scope = frames.get();
        if (!ready || scope == null || scope.display == null || scope.display != ch.getArg(1)
                || Float.compare(scope.scale, (Float)ch.getArg(3)) != 0) return ch.proceed();
        Point compact = (Point)ch.getArg(0);
        int old = (Integer)ch.getArg(2);
        diag("P", scope.eligiblePkg == null ? "noframe" : "frame", 0,
                scope.eligiblePkg, scope.fragmentExtent, "");
        int used = scope.eligiblePkg == null || compact == null ? old
                : scope.fragmentExtent != 0 ? FullFragmentGravity.choose(old, scope.selected, side, true,
                        compact.x, compact.y, scope.display.x, scope.display.y, scope.scale)
                : GravityPolicy.withRoom(old, scope.selected, compact.x, scope.display.x, scope.scale);
        if (old != used) {
            Object[] args = ch.getArgs().toArray();
            args[2] = used;
            return ch.proceed(args); // MIUI computes every Rect and applies its normal scale/insets
        }
        return ch.proceed();
    }

    /** Exact signatures from this firmware. Resolve everything before registering anything. */
    private static final class Bindings {
        final Method fromActivity, fromProcess, fromUtils, compute, position;
        final Method wide, scene, bypass, embedded, multi, game, inCompat, activeBypass, runtimeFull;
        final Field owner, process, processInfo, appProcess, packageName, activityInfo, arController, arTask, taskStub;
        Bindings(ClassLoader cl) throws ReflectiveOperationException {
            Class<?> ctrl = cls(WM + "BoundsCompatController", cl), ar = cls(WM + "ActivityRecord", cl);
            Class<?> pc = cls(WM + "ProcessCompatController", cl), dc = cls(WM + "DisplayContent", cl);
            Class<?> wpc = cls(WM + "WindowProcessController", cl), svc = cls(WM + "MiuiSizeCompatService", cl);
            Class<?> bounds = cls("android.app.servertransaction.BoundsCompat", cl);
            fromActivity = method(ctrl, "adaptCompatConfiguration", boolean.class, Configuration.class, Configuration.class, dc);
            fromProcess = method(pc, "getCompatConfiguration", Configuration.class, Configuration.class);
            fromUtils = method(cls(WM + "BoundsCompatUtils", cl), "getCompatConfiguration", Configuration.class, Configuration.class, float.class, dc, float.class, ar);
            compute = method(bounds, "computeCompatBounds", Rect.class, float.class, Point.class, int.class, int.class, int.class, float.class, String.class);
            position = method(bounds, "positionCompatBounds", Rect.class, Point.class, Point.class, int.class, float.class);
            scene = method(svc, "isWideFoldScene", boolean.class, ar, Configuration.class);
            bypass = method(svc, "isFullscreenBypassActivity", boolean.class, ar);
            wide = method(ctrl, "isWideFoldCompatScene", boolean.class);
            multi = method(ctrl, "isInMultipleSplitWindow", boolean.class);
            embedded = method(ar, "isEmbedded", boolean.class);
            game = method(ctrl, "isSizeCompatGameApp", boolean.class);
            inCompat = method(ctrl, "inMiuiSizeCompatMode", boolean.class);
            activeBypass = method(ctrl, "shouldSkipWideFoldSizeCompatForActiveFullscreenBypass", boolean.class);
            owner = field(ctrl, "mOwner"); process = field(pc, "mProcess");
            processInfo = field(wpc, "mInfo"); appProcess = field(ar, "app");
            packageName = field(ar, "packageName"); activityInfo = field(ar, "info");
            arController = field(ar, "mBoundsCompatControllerStub");
            arTask = field(ar, "task"); taskStub = field(arTask.getType(), "mTaskStub");
            runtimeFull = method(taskStub.getType(), "isMiuiSizeCompatRuntimeFullscreen", boolean.class);
        }
        /** Process/utility paths never have permission to relax the embedded guard. */
        GateDecision decide(Object ar,Object ctrl,Configuration config,PortraitAdmission portrait,Object display,FullFragmentProof proof,StringBuilder proofDiag)
                throws ReflectiveOperationException {
            if (ar == null) return GateDecision.NO_AR;
            if (ctrl == null) return GateDecision.NO_CTRL;
            if (config == null) return GateDecision.NO_CONFIG;
            if (!wide.getDeclaringClass().isInstance(ctrl)) return GateDecision.CTRL_TYPE;
            if (owner.get(ctrl) != ar) return GateDecision.OWNER;
            if (!PortraitPolicy.isLegacy(config.orientation)) {
                if (!PortraitPolicy.mayTryExtra(true, config.orientation)) return GateDecision.ORIENTATION;
                if (portrait == null) return GateDecision.fragmentRejection("PORTRAIT_PROOF:unavailable");
                String portraitWhy = portrait.reason(ar, config, display);
                if (portraitWhy != null) return GateDecision.fragmentRejection("PORTRAIT_PROOF:" + portraitWhy);
            }
            Object task = arTask.get(ar);
            if (task == null) return GateDecision.NO_TASK;
            Object ts = taskStub.get(task);
            if (ts == null) return GateDecision.NO_TASK_STUB;
            if (Boolean.TRUE.equals(runtimeFull.invoke(ts))) return GateDecision.RUNTIME_FULLSCREEN;
            ActivityInfo ai = (ActivityInfo)activityInfo.get(ar);
            if (ai == null || ai.applicationInfo == null) return GateDecision.NO_APP_INFO;
            if ((ai.applicationInfo.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0)
                return GateDecision.SYSTEM_APP;
            String pkg = (String)packageName.get(ar);
            if (pkg == null || pkg.isEmpty() || !pkg.equals(ai.packageName)) return GateDecision.PACKAGE;
            if (!Boolean.TRUE.equals(wide.invoke(ctrl))) return GateDecision.NOT_WIDE;
            if (Boolean.TRUE.equals(multi.invoke(ctrl))) return GateDecision.MULTI_SPLIT;
            boolean isEmbedded = Boolean.TRUE.equals(embedded.invoke(ar));
            long extent = 0L;
            if (isEmbedded) {
                if (proof == null) return GateDecision.EMBEDDED;
                if (config.orientation != Configuration.ORIENTATION_PORTRAIT) return GateDecision.fragmentRejection("FRAG_ORIENTATION");
                String rejection = proof.reject(ar, task, config, display, ai.applicationInfo.uid, proofDiag);
                if (rejection != null) return GateDecision.fragmentRejection(rejection);
                extent = proof.extent(config);
                if (extent == 0) return GateDecision.fragmentRejection("FRAG_BOUNDS:EXTENT");
                // Proving the container only clears this one veto. Never skip game, bypass or OEM scene.
            }
            if (Boolean.TRUE.equals(game.invoke(ctrl))) return GateDecision.GAME;
            if (Boolean.TRUE.equals(bypass.invoke(null, ar))) return GateDecision.FULLSCREEN_BYPASS;
            if (!Boolean.TRUE.equals(scene.invoke(null, ar, config))) return GateDecision.NOT_SCENE;
            return isEmbedded ? GateDecision.passFragment(pkg, extent) : GateDecision.pass(pkg);
        }
        static Class<?> cls(String n, ClassLoader cl) throws ClassNotFoundException { return Class.forName(n, false, cl); }
        static Method method(Class<?> c, String n, Class<?> result, Class<?>... args) throws ReflectiveOperationException {
            Method m = c.getDeclaredMethod(n, args);
            if (m.getReturnType() != result) throw new NoSuchMethodException(c.getName() + "." + n + " return type");
            m.setAccessible(true); return m;
        }
        static Field field(Class<?> c, String n) throws ReflectiveOperationException {
            for (Class<?> i = c; i != null; i = i.getSuperclass()) {
                try { Field f = i.getDeclaredField(n); f.setAccessible(true); return f; }
                catch (NoSuchFieldException e) { /* try superclass */ }
            }
            throw new NoSuchFieldException(c.getName() + "." + n);
        }
    }
}
