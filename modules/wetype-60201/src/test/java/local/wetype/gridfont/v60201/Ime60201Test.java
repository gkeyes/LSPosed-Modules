package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.FrameLayout;

import com.tencent.wetype.plugin.hld.WxHldService;
import com.tencent.wetype.plugin.hld.keyboard.s;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S8DoublePinT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.o;
import com.tencent.wetype.plugin.hld.view.ImeRootView;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/** Entry-to-touch regression, not ART injection or a real IME engine. No production mount helpers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w720dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class Ime60201Test {
    private static final String APP = "com.tencent.wetype", PROCESS = APP + ":hld";
    private static final String VERSION = "4.0.2", ARCHIVE = "/synthetic/60201/base.apk";
    private static final int CODE = 60201, AREA_ID = 0x7f0902a4;
    private static final int WIDTH = 560, ROWS_HEIGHT = 240, HEADER = 48;
    private static final String DEL = "\u232b";
    private static final List<String> LABELS = Arrays.asList("1", "2", "3", "4", "5", "6",
            "7", "8", "9", ".", "0", DEL);

    private final HookTable hooks = new HookTable();
    private final HostDouble host = new HostDouble();
    private final List<String> checkedArchives = new ArrayList<>();
    private final List<ClassLoader> bindingRequests = new ArrayList<>();
    private final ClassLoader hostLoader = WxHldService.class.getClassLoader();
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout stage;
    private WxHldService service;

    @Before public void window() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        stage = new FrameLayout(activity);
        activity.setContentView(stage);
        controller.windowFocusChanged(true);
        service = Robolectric.buildService(WxHldService.class).get();
    }

    @After public void closeWindow() { if (controller != null) controller.close(); }

    @Test public void productionImeEntryBuildsNumericSide() throws Throwable {
        loadCurrent();
        Scene scene = ordinary();
        View returned = create(scene); // the ONLY discovery event before the CI sentinel
        frames();
        assertEquals(1, service.creates);
        assertEquals("CURRENT_60201_IME_MUST_MOUNT_12_KEYS", 12, visibleNumericButtons(scene).size());
        assertSame(scene.root, returned);
        assertTrue(scene.root.isAttachedToWindow());
        assertEquals(Collections.singletonList(ARCHIVE), checkedArchives);
        assertEquals(Collections.singletonList(hostLoader), bindingRequests);
        assertTrue(hooks.registered(WxHldService.class.getDeclaredMethod("onCreateInputView")));
        assertTrue(hooks.registered(layoutMethod()));
        assertKeys(scene);
    }

    @Test public void wrongPackageDoesNotMount() throws Throwable {
        load(APP + ".other", PROCESS, VERSION, CODE, ARCHIVE);
        expectNoRegistration();
    }

    @Test public void wrongProcessDoesNotMount() throws Throwable {
        load(APP, APP, VERSION, CODE, ARCHIVE); // valid package in its MAIN process
        expectNoRegistration();
    }

    @Test public void wrongFingerprintDoesNotMount() throws Throwable {
        String replaced = "/synthetic/replaced/base.apk";
        load(APP, PROCESS, VERSION, CODE, replaced);
        expectNoRegistration();
        assertEquals(Collections.singletonList(replaced), checkedArchives);
    }

    @Test public void wrongVersionNameDoesNotMount() throws Throwable { wrongVersion("4.0.3", CODE); }

    @Test public void wrongVersionCodeDoesNotMount() throws Throwable {
        // Its low 32 bits even agree. SDK 34's installed version is the full long.
        wrongVersion(VERSION, (1L << 32) | CODE);
    }

    @Test public void version59201DoesNotMount() throws Throwable { wrongVersion(VERSION, 59201); }

    @Test public void version55206DoesNotMount() throws Throwable { wrongVersion(VERSION, 55206); }

    @Test @Config(qualifiers = "w900dp-h600dp-land-mdpi")
    public void bothSidesKeepHostAndCandidateTouchesIndependent() throws Throwable {
        loadCurrent();
        Scene sc = ordinary();
        open(sc);
        assertEquals(1, service.creates);
        assertEquals(1, service.starts);
        assertEquals(1, service.shows);
        for (boolean left : new boolean[] { false, true }) {
            // Both branches are sampled at tap time on this already-mounted keyboard.
            host.composing = left;
            exerciseSide(sc, left);
            if (!left) longDot(sc);
        }
        assertEquals(24, host.sent.size());
        assertEquals(Boolean.FALSE, host.sent.get(11).composingAtDelete());
        assertEquals(Boolean.TRUE, host.sent.get(23).composingAtDelete());
        assertEquals(18, sc.originalHits.size());
        assertEquals(2, sc.tools);
        assertEquals(2, sc.candidates);
        assertEquals(2, sc.suggestions);
        // Re-enter and lay out repeatedly: no second pad or doubled recipient.
        start(); shown(); frames(); frames();
        assertKeys(sc);
        sendKey(sc, "0", .5f);
    }

    @Test public void shortAndLongPressDispatchOncePerGesture() throws Throwable {
        loadCurrent();
        Scene sc = ordinary(); open(sc);
        assertRight(sc);
        sendKey(sc, ".", .5f);
        assertRight(sc);
        longDot(sc);
        assertLeft(sc);
        sendKey(sc, ".", .5f);
        assertLeft(sc);
        longDot(sc);
        assertRight(sc);
        assertEquals(2, host.sent.size());
        // Crossing from a number into the host after DOWN is not a second click.
        RectF from = bounds(key(sc, "3"), sc.root);
        RectF to = map(sc.keyboard, new RectF(cap(sc.keyboard, 0, 0)), sc.root);
        long down = SystemClock.uptimeMillis();
        event(sc.root, down, MotionEvent.ACTION_DOWN, from.centerX(), from.centerY());
        event(sc.root, down, MotionEvent.ACTION_MOVE, to.centerX(), to.centerY());
        event(sc.root, down, MotionEvent.ACTION_UP, to.centerX(), to.centerY());
        idle(24);
        assertEquals(2, host.sent.size());
        assertTrue(sc.originalHits.isEmpty());
    }

    @Test public void rootSwitchFinishAndReturnRetargetDispatch() throws Throwable {
        loadCurrent();
        Scene a = ordinary();
        Scene b = new Scene(WIDTH, false, false); attach(b, HEADER + ROWS_HEIGHT + 8);
        open(a);
        Button first = key(a, "1"); sendKey(a, "1", .5f);
        assertTrue(a.root.isAttachedToWindow());
        assertTrue(b.root.isAttachedToWindow());
        service.supplyInputView(b.root); start(); // A changed; no call that returns the new root
        first.performClick(); // intentionally stronger than hit-testing a stale reference
        assertEquals(1, host.sent.size()); // already inert BEFORE another frame
        frames(); untouched(a); assertKeys(b);
        Button second = key(b, "2"); sendKey(b, "2", .5f);
        callback("onFinishInputView", new Class<?>[] { boolean.class }, false);
        second.performClick(); first.performClick();
        assertEquals(2, host.sent.size());
        frames(); untouched(a); untouched(b);
        shown(); frames(); sendKey(b, "3", .5f);
        Button beforeHide = key(b, "3"); callback("onWindowHidden", NO_TYPES);
        beforeHide.performClick(); assertEquals(3, host.sent.size());
        service.supplyInputView(a.root); shown(); frames();
        assertTrue(b.root.isAttachedToWindow());
        untouched(b); assertKeys(a); sendKey(a, "4", .5f);
        Button beforeDestroy = key(a, "4"); callback("onDestroy", NO_TYPES);
        beforeDestroy.performClick(); assertEquals(4, host.sent.size());
        frames(); untouched(a); untouched(b);
        assertEquals(1, service.creates); assertEquals(2, service.starts); assertEquals(3, service.shows);
        assertEquals(1, service.finishes); assertEquals(1, service.hides); assertEquals(1, service.destroys);
    }

    @Test public void floatingDoesNotMount() throws Throwable {
        loadCurrent(); host.isFloating = true;
        Scene sc = ordinary(); open(sc); untouched(sc);
        host.isFloating = false; frames(); assertKeys(sc);
        Button prior = key(sc, "5");
        host.isFloating = true; prior.performClick(); // mode changed between frames
        assertTrue(host.sent.isEmpty()); frames(); untouched(sc);
    }

    @Test public void insufficientWidthDoesNotMount() throws Throwable {
        loadCurrent();
        Scene sc = new Scene(168, false, false); attach(sc, 0);
        open(sc); untouched(sc); hitOriginal(sc, 0, 0);
    }

    @Test public void multipleKeyboardsDoNotMount() throws Throwable {
        loadCurrent(); Scene sc = ordinary();
        // Ambiguity is about all keyboard surfaces, not just two instances of the accepted type.
        for (s extra : Arrays.asList(new S1ChineseT9Keyboard(activity), new s(activity))) {
            sc.area.addView(extra, frame(sc.width, ROWS_HEIGHT, 0, 0));
            open(sc); untouched(sc); assertEquals(1f, extra.getScaleX(), 0f);
            sc.area.removeView(extra); frames(); assertKeys(sc);
        }
    }

    @Test public void s8SubclassDoesNotMount() throws Throwable {
        loadCurrent(); Scene sc = new Scene(WIDTH, true, false); attach(sc, 0);
        open(sc); untouched(sc); hitOriginal(sc, 1, 1);
    }

    @Test public void inputAreaExcludesUnrelatedKeyboard() throws Throwable {
        loadCurrent(); Scene sc = ordinary();
        S1ChineseT9Keyboard outside = new S1ChineseT9Keyboard(activity);
        // Visible sibling BEHIND the accepted input area; not owned by that subtree.
        sc.root.addView(outside, 0, frame(WIDTH, ROWS_HEIGHT, 0, HEADER));
        open(sc); assertKeys(sc); sendKey(sc, "6", .5f);
        assertEquals(1f, outside.getScaleX(), 0f);
        sc.area.removeView(sc.keyboard); frames();
        assertTrue(outside.isAttachedToWindow());
        assertTrue(addedButtons(sc).isEmpty()); // must not promote the unrelated keyboard
        assertEquals(1f, outside.getScaleX(), 0f);
    }

    @Test public void returnedRootWaitsForAttachAndKeyboard() throws Throwable {
        loadCurrent(); Scene sc = new Scene(WIDTH, false, false);
        sc.area.removeView(sc.keyboard);
        assertFalse(sc.root.isAttachedToWindow());
        assertSame(sc.root, create(sc));
        attach(sc, 0); frames(); assertTrue(addedButtons(sc).isEmpty());
        sc.area.addView(sc.keyboard, frame(WIDTH, ROWS_HEIGHT, 0, 0));
        frames(); assertKeys(sc); sendKey(sc, "7", .5f);
        assertEquals(1, service.creates); assertEquals(0, service.starts); assertEquals(0, service.shows);
    }

    @Test public void layoutRecoveryRequiresImeRootAncestor() throws Throwable {
        loadCurrent(); Scene unrelated = ordinary(); frames();
        fireLayout(unrelated); frames(); untouched(unrelated);
        Scene ime = new Scene(WIDTH, false, true); attach(ime, HEADER + ROWS_HEIGHT + 8); frames();
        assertTrue(addedButtons(ime).isEmpty());
        fireLayout(ime); frames(); assertKeys(ime); untouched(unrelated);
        sendKey(ime, "8", .5f);
        assertEquals(0, service.creates); assertEquals(0, service.starts); assertEquals(0, service.shows);
    }

    @Test public void serviceStillMountsIfDrawingHookRegistrationFails() throws Throwable {
        hooks.reject="onLayout";loadCurrent();Scene sc=ordinary();
        assertFalse(hooks.registered(layoutMethod()));create(sc);frames();assertKeys(sc);sendKey(sc,"2",.5f);
    }
    @Test public void drawingStillMountsIfPartialServiceRegistrationRollsBack() throws Throwable {
        hooks.reject="onWindowHidden";loadCurrent();Scene sc=new Scene(WIDTH,false,true);attach(sc,0);
        assertFalse(hooks.registered(WxHldService.class.getDeclaredMethod("onCreateInputView")));
        assertTrue(hooks.registered(layoutMethod()));open(sc);assertTrue(addedButtons(sc).isEmpty());
        fireLayout(sc);frames();assertKeys(sc);sendKey(sc,"8",.5f);
    }

    @Test public void invisibleCacheUsesSelectedIdentity() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); s cache=new s(activity);
        sc.area.addView(cache,frame(0,0,0,0));host.modelSelection=sc.keyboard;
        android.animation.LayoutTransition still=new android.animation.LayoutTransition();sc.area.setLayoutTransition(still);
        open(sc);assertKeys(sc);sendKey(sc,"4",.5f);
        assertSame(still,sc.area.getLayoutTransition());
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.APPEARING));
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.CHANGE_APPEARING));
        host.modelSelection=cache;frames();untouched(sc);
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.DISAPPEARING));
        sc.area.setLayoutTransition(null);
    }
    private com.tencent.wetype.plugin.hld.candidate.ImeCandidateView wideHeader(Scene sc){
        var top=new com.tencent.wetype.plugin.hld.candidate.ImeCandidateView(activity);
        top.setId(0x7f0900e7);sc.root.addView(top,frame(sc.width,HEADER,0,0));
        var model=com.tencent.wetype.plugin.hld.model.N.a; model.top=top;model.selected=sc.keyboard;
        host.wideRows=true;
        top.gate=type->(Boolean)hooks.call(model.getClass().getDeclaredMethod("a2",int.class),model,type);
        com.tencent.wetype.plugin.hld.utils.D0.a.widePredicate=top.gate;
        return top;
    }
    private View nativePanel(Scene sc,int width){
        FrameLayout slot=new FrameLayout(activity);slot.setId(0x7f0903c3);
        sc.keyboard.addView(slot,frame(sc.width,ROWS_HEIGHT,0,0));
        View nativePanel=new com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel(activity);
        slot.addView(nativePanel,frame(width,ROWS_HEIGHT,sc.width-width,0));return nativePanel;
    }
    @Test public void wideSlotRoutesCandidatesOnlyWhileMounted() throws Throwable {
        loadCurrent();Scene sc=ordinary();var top=wideHeader(sc);View panel=nativePanel(sc,232);
        assertTrue(hooks.registered(com.tencent.wetype.plugin.hld.model.N.class.getDeclaredMethod("a2",int.class)));
        open(sc);assertKeys(sc);assertEquals(View.INVISIBLE,panel.getVisibility());
        top.w(new ArrayList<>(),0,false,false);assertTrue("S1 uses the host top presentation",top.rendered);
        top.w(new ArrayList<>(),6,false,false);assertFalse("S8 is never reclassified",top.rendered);
        top.f(new ArrayList<>(),null,new ArrayList<>(),null);assertTrue(top.rendered);
        top.h(Collections.emptyList(),null,false,null);assertTrue(top.rendered);
        assertTrue("unrelated caller still sees the native value",com.tencent.wetype.plugin.hld.utils.D0.a.b(0));
        var model=com.tencent.wetype.plugin.hld.model.N.a;model.selected=null;
        top.w(new ArrayList<>(),0,false,false);assertFalse("wrong selected keyboard",top.rendered);model.selected=sc.keyboard;
        sendKey(sc,"7",.5f);longDot(sc);assertEquals(1,sc.keyboard.realignCount);
        callback("onFinishInputView",new Class<?>[]{boolean.class},false);
        assertEquals(View.VISIBLE,panel.getVisibility());assertTrue(addedButtons(sc).isEmpty());
        top.w(new ArrayList<>(),0,false,false);assertFalse("native route immediately restored",top.rendered);
    }
    @Test public void smallOrUnreadySlotKeepsNativeRouting() throws Throwable {
        loadCurrent();Scene sc=ordinary();var top=wideHeader(sc);View panel=nativePanel(sc,21);
        open(sc);assertTrue(addedButtons(sc).isEmpty());assertEquals(View.VISIBLE,panel.getVisibility());
        top.w(new ArrayList<>(),0,false,false);assertFalse(top.rendered);
    }

    private void loadCurrent() { load(APP, PROCESS, VERSION, CODE, ARCHIVE); }

    private void load(String readyPackage, String process, String versionName, long versionCode,
                      String sourceDir) {
        PackageInfo info = new PackageInfo();
        info.packageName = APP; info.versionName = versionName; info.setLongVersionCode(versionCode);
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = APP; // keep the other gates valid in the wrong-event-package case
        info.applicationInfo.sourceDir = sourceDir; info.applicationInfo.publicSourceDir = sourceDir;
        shadowOf(activity.getPackageManager()).installPackage(info);
        Module60201 module = new Module60201(path -> {
            checkedArchives.add(path);
            return ARCHIVE.equals(path);
        }, loader -> {
            bindingRequests.add(loader);
            return host;
        });
        module.attachFramework(hooks.framework(), () -> hooks.detached = true);
        module.onModuleLoaded(proxy(ModuleLoadedParam.class, (p, m, a) -> switch (m.getName()) {
            case "getProcessName" -> process;
            case "isSystemServer" -> false;
            default -> throw unsupported(m);
        }));
        if (!hooks.detached) module.onPackageReady(proxy(PackageReadyParam.class, (p, m, a) -> switch (m.getName()) {
            case "getPackageName" -> readyPackage;
            case "getApplicationInfo" -> info.applicationInfo;
            case "getClassLoader" -> hostLoader;
            case "getDefaultClassLoader" -> hostLoader.getParent();
            case "isFirstPackage" -> true;
            case "getAppComponentFactory" -> null;
            default -> throw unsupported(m);
        }));
    }

    private static final Class<?>[] NO_TYPES = {};

    private Object callback(String name, Class<?>[] types, Object... args) throws Throwable {
        Method event = WxHldService.class.getDeclaredMethod(name, types);
        return hooks.call(event, service, args);
    }

    private View create(Scene sc) throws Throwable {
        service.supplyInputView(sc.root);
        return (View) callback("onCreateInputView", NO_TYPES);
    }

    private void start() throws Throwable {
        // Empty opaque original argument. Neither the fake service nor the hook inspects it.
        callback("onStartInputView", new Class<?>[] { EditorInfo.class, boolean.class }, new EditorInfo(), false);
    }

    private void shown() throws Throwable { callback("onWindowShown", NO_TYPES); }

    private void open(Scene sc) throws Throwable { create(sc); start(); shown(); frames(); }

    private static Method layoutMethod() throws NoSuchMethodException {
        return o.class.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class);
    }

    private void fireLayout(Scene sc) throws Throwable {
        View v = sc.keyboard;
        hooks.call(layoutMethod(), v, true, v.getLeft(), v.getTop(), v.getRight(), v.getBottom());
    }

    private void expectNoRegistration() throws Throwable {
        Scene sc = ordinary(); open(sc);
        assertEquals(1, service.creates); assertEquals(1, service.starts); assertEquals(1, service.shows);
        untouched(sc); hitOriginal(sc, 0, 1);
        assertTrue(hooks.table.isEmpty());
        assertTrue(bindingRequests.isEmpty());
    }

    private void wrongVersion(String version, long code) throws Throwable {
        load(APP, PROCESS, version, code, ARCHIVE);
        // This is the root-context PackageManager gate, NOT a failed archive check/empty registration.
        assertTrue(hooks.registered(WxHldService.class.getDeclaredMethod("onCreateInputView")));
        assertEquals(Collections.singletonList(ARCHIVE), checkedArchives);
        Scene sc = ordinary(); open(sc); untouched(sc); hitOriginal(sc, 1, 1);
        assertEquals(1, service.creates); assertEquals(1, service.starts); assertEquals(1, service.shows);
    }

    private Scene ordinary() {
        Scene sc = new Scene(WIDTH, false, false); attach(sc, 0); return sc;
    }

    private void attach(Scene sc, int top) { stage.addView(sc.root, frame(sc.width, HEADER + ROWS_HEIGHT, 0, top)); }

    private static FrameLayout.LayoutParams frame(int w, int h, int left, int top) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = left; lp.topMargin = top; return lp;
    }

    private static int exact(int size) { return View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY); }

    /** A bounded traversal, not a poll-until-success or a call into a private scene observer. */
    private void frames() {
        for (int pass = 0; pass < 3; pass++) {
            idle(20);
            for (int i = 0; i < stage.getChildCount(); i++) {
                View child = stage.getChildAt(i);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) child.getLayoutParams();
                child.measure(exact(lp.width), exact(lp.height));
                child.layout(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
            }
            ViewTreeObserver observer = stage.getViewTreeObserver();
            observer.dispatchOnGlobalLayout(); observer.dispatchOnPreDraw();
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS); }

    /** Only the ordinary IME: no pre-existing side pad. Both header targets belong to the host. */
    private final class Scene {
        final int width;
        final FrameLayout root, area = new FrameLayout(activity), top = new FrameLayout(activity);
        final S1ChineseT9Keyboard keyboard;
        final HostButton tool = new HostButton(activity), candidate = new HostButton(activity),
                suggestion = new HostButton(activity);
        final List<Integer> originalHits = new ArrayList<>();
        int downKey = -1, tools, candidates, suggestions;

        Scene(int width, boolean s8, boolean imeRoot) {
            this.width = width;
            root = imeRoot ? new ImeRootView(activity) : new FrameLayout(activity);
            keyboard = s8 ? new S8DoublePinT9Keyboard(activity) : new S1ChineseT9Keyboard(activity);
            area.setId(AREA_ID);
            root.addView(top, frame(width, HEADER, 0, 0));
            root.addView(area, frame(width, ROWS_HEIGHT, 0, HEADER));
            area.addView(keyboard, frame(width, ROWS_HEIGHT, 0, 0));
            keyboard.setOnTouchListener((v, e) -> {
                int code = originalAt(v, (int) e.getX(), (int) e.getY());
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> downKey = code;
                    case MotionEvent.ACTION_UP -> {
                        if (downKey >= 0 && downKey == code) {
                            originalHits.add(code);
                            if (suggestion.getVisibility() != View.VISIBLE) candidate.setVisibility(View.VISIBLE);
                        }
                        downKey = -1;
                    }
                    case MotionEvent.ACTION_CANCEL -> downKey = -1;
                }
                return true;
            });
            int split = width / 2;
            top.addView(tool, frame(width - split, HEADER, split, 0));
            top.addView(candidate, frame(split, HEADER, 0, 0));
            top.addView(suggestion, frame(split, HEADER, 0, 0));
            tool.setText("Tool"); candidate.setText("Candidate"); suggestion.setText("Next");
            candidate.setVisibility(View.GONE); suggestion.setVisibility(View.GONE);
            tool.setOnClickListener(v -> tools++);
            candidate.setOnClickListener(v -> {
                candidates++; candidate.setVisibility(View.GONE); suggestion.setVisibility(View.VISIBLE);
            });
            suggestion.setOnClickListener(v -> {
                suggestions++; suggestion.setVisibility(View.GONE); // next original key starts a new synthetic cycle
            });
        }
    }

    private static final class HostButton extends Button {
        HostButton(Context c) { super(c); setFocusable(false); }
    }

    // Actual keycap rectangles in the host's *unscaled local pixels*. Never supplied to a mount helper.
    private static Rect cap(View keyboard, int row, int column) {
        int pitch = keyboard.getWidth() / 6, h = keyboard.getHeight() / 4;
        int x = (keyboard.getWidth() - 3 * pitch) / 2 + column * pitch;
        return new Rect(x + 4, row * h + 4, x + pitch - 4, (row + 1) * h - 4);
    }

    private static int originalAt(View keyboard, int x, int y) {
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++)
            if (cap(keyboard, r, c).contains(x, y)) return r * 3 + c;
        return -1;
    }

    private record Press(View receiver, String label, Boolean composingAtDelete) {}

    private static final class HostDouble implements HostApi {
        final List<Press> sent = new ArrayList<>();
        boolean composing, isFloating, wideRows;
        View modelSelection;
        @Override public View selected(){return modelSelection;}
        @Override public Class<?> keyboardClass() { return S1ChineseT9Keyboard.class; }
        @Override public boolean floating() { return isFloating; }
        @Override public Rect[] rows(View keyboard) {
            // Deliberately even answers for S8: a rejection cannot be manufactured by this fake.
            if(wideRows)return new Rect[]{new Rect(125,4,179,56),new Rect(65,64,119,116),new Rect(65,124,119,176),new Rect(65,184,119,236)};
            return new Rect[] { cap(keyboard, 0, 0), cap(keyboard, 1, 1),
                    cap(keyboard, 2, 2), cap(keyboard, 3, 2) };
        }
        @Override public void press(View keyboard, String label) {
            // No lifecycle/class filtering here. A stale or duplicated call must remain observable.
            sent.add(new Press(keyboard, label, DEL.equals(label) ? Boolean.valueOf(composing) : null));
        }
    }

    private static List<Button> addedButtons(Scene sc) {
        List<Button> found = new ArrayList<>(); collect(sc.root, found); return found;
    }

    private static void collect(View v, List<Button> found) {
        if (v instanceof Button button && !(v instanceof HostButton)) found.add(button);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), found);
    }

    private static List<Button> visibleNumericButtons(Scene sc) {
        List<Button> found = addedButtons(sc);
        Rect visible = new Rect();
        found.removeIf(b -> !b.isAttachedToWindow() || !b.isShown() || b.getAlpha() <= 0f || b.getWidth() <= 0
                || b.getHeight() <= 0 || !b.getGlobalVisibleRect(visible) || visible.isEmpty()
                || !LABELS.contains(b.getText().toString()));
        return found;
    }

    private static void assertKeys(Scene sc) {
        assertEquals("one pad only, including invisible buttons", 12, addedButtons(sc).size());
        List<Button> buttons = visibleNumericButtons(sc);
        assertEquals(12, buttons.size());
        HashSet<String> labels = new HashSet<>();
        for (Button b : buttons) { assertTrue(b.isEnabled() && b.isClickable()); labels.add(b.getText().toString()); }
        assertEquals(new HashSet<>(LABELS), labels);
    }

    private static Button key(Scene sc, String label) {
        for (Button b : visibleNumericButtons(sc)) if (label.contentEquals(b.getText())) return b;
        throw new AssertionError("Missing attached key: " + label);
    }

    private static void untouched(Scene sc) {
        assertTrue(sc.root.isAttachedToWindow());
        assertTrue("no custom buttons, even hidden ones", addedButtons(sc).isEmpty());
        assertSame(sc.area, sc.keyboard.getParent()); assertTrue(sc.keyboard.isShown());
        assertEquals(0, sc.keyboard.getChildCount());
        for (int i = 0; i < sc.area.getChildCount(); i++) assertTrue(sc.area.getChildAt(i) instanceof s);
        assertEquals(sc.width, sc.keyboard.getWidth()); assertEquals(ROWS_HEIGHT, sc.keyboard.getHeight());
        assertEquals(1f, sc.keyboard.getAlpha(), 0f); assertTrue(sc.keyboard.getMatrix().isIdentity());
        assertNull(sc.keyboard.getClipBounds());
        assertTrue(sc.top.isShown()); assertTrue(sc.tool.isShown());
    }

    /** Map into the *event receiver's* coordinate system. Includes all ancestor offsets and matrices. */
    private static RectF map(View child, RectF local, View receiver) {
        Matrix matrix = new Matrix();
        child.transformMatrixToGlobal(matrix); receiver.transformMatrixToLocal(matrix);
        RectF out = new RectF(local); matrix.mapRect(out); return out;
    }

    private static RectF bounds(View child, View receiver) {
        return map(child, new RectF(0, 0, child.getWidth(), child.getHeight()), receiver);
    }

    private static void assertLeft(Scene sc) {
        assertTrue("numeric side must be left", bounds(key(sc, "3"), sc.root).right <= bounds(sc.keyboard, sc.root).left + 1f);
    }

    private static void assertRight(Scene sc) {
        assertTrue("numeric side must be right", bounds(key(sc, "1"), sc.root).left >= bounds(sc.keyboard, sc.root).right - 1f);
    }

    private void exerciseSide(Scene sc, boolean left) {
        assertKeys(sc);
        if (left) assertLeft(sc); else assertRight(sc);
        RectF board = bounds(sc.keyboard, sc.root);
        int original = sc.originalHits.size(), sent = host.sent.size();
        for (int i = 0; i < LABELS.size(); i++) {
            String label = LABELS.get(i); int r = i / 3, c = i % 3;
            RectF cell = bounds(key(sc, label), sc.root);
            RectF hostCap = map(sc.keyboard, new RectF(cap(sc.keyboard, r, c)), sc.root);
            assertEquals(hostCap.width(), cell.width(), 1.1f);
            assertEquals(hostCap.top, cell.top, 1f); assertEquals(hostCap.bottom, cell.bottom, 1f);
            assertTrue(cell.top >= HEADER && cell.left >= 0f && cell.right <= sc.width + 1f);
            assertTrue(left ? cell.right <= board.left + 1f : cell.left >= board.right - 1f);
            if (c > 0) assertTrue(bounds(key(sc, LABELS.get(i - 1)), sc.root).right < cell.left);
            sendKey(sc, label, (i % 2 == 0) ? .10f : .90f); // off-center near alternating horizontal edges
        }
        assertEquals(original, sc.originalHits.size()); assertEquals(sent + 12, host.sent.size());
        RectF one = bounds(key(sc, "1"), sc.root), two = bounds(key(sc, "2"), sc.root);
        RectF three = bounds(key(sc, "3"), sc.root), four = bounds(key(sc, "4"), sc.root);
        tap(sc, (one.right + two.left) / 2f, one.centerY()); // column gutter
        tap(sc, one.centerX(), (one.bottom + four.top) / 2f); // row gutter
        tap(sc, left ? (three.right + board.left) / 2f : (board.right + one.left) / 2f, one.centerY());
        assertEquals(sent + 12, host.sent.size()); assertEquals(original, sc.originalHits.size());
        assertFalse(sc.candidate.isShown()); assertFalse(sc.suggestion.isShown());
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) hitOriginal(sc, r, c);
        frames(); assertTrue(sc.candidate.isShown()); assertFalse(sc.suggestion.isShown());
        int tools = sc.tools, candidates = sc.candidates, suggestions = sc.suggestions;
        tapView(sc, sc.tool); tapView(sc, sc.candidate); frames();
        assertEquals(tools + 1, sc.tools); assertEquals(candidates + 1, sc.candidates);
        assertEquals(View.GONE, sc.candidate.getVisibility()); assertTrue(sc.suggestion.isShown());
        tapView(sc, sc.suggestion); frames();
        assertEquals(suggestions + 1, sc.suggestions);
        assertFalse(sc.candidate.isShown()); assertFalse(sc.suggestion.isShown());
        assertEquals(original + 9, sc.originalHits.size()); assertEquals(sent + 12, host.sent.size());
        assertKeys(sc);
    }

    private void hitOriginal(Scene sc, int r, int c) {
        RectF cap = map(sc.keyboard, new RectF(cap(sc.keyboard, r, c)), sc.root);
        int n = sc.originalHits.size(), sent = host.sent.size();
        tap(sc, cap.centerX(), cap.centerY());
        assertEquals(n + 1, sc.originalHits.size()); assertEquals(Integer.valueOf(3 * r + c), sc.originalHits.get(n));
        assertEquals(sent, host.sent.size());
    }

    private void sendKey(Scene sc, String label, float xFraction) {
        int n = host.sent.size(), originals = sc.originalHits.size();
        RectF b = bounds(key(sc, label), sc.root);
        tap(sc, b.left + xFraction * b.width(), b.centerY());
        assertEquals("exactly one action for " + label, n + 1, host.sent.size());
        Press p = host.sent.get(n);
        assertSame(sc.keyboard, p.receiver()); assertEquals(label, p.label());
        assertEquals(DEL.equals(label) ? Boolean.valueOf(host.composing) : null, p.composingAtDelete());
        assertEquals(originals, sc.originalHits.size());
    }

    private void longDot(Scene sc) {
        RectF dot = bounds(key(sc, "."), sc.root);
        int n = host.sent.size(), originals = sc.originalHits.size();
        long down = SystemClock.uptimeMillis();
        event(sc.root, down, MotionEvent.ACTION_DOWN, dot.centerX(), dot.centerY());
        idle(ViewConfiguration.getTapTimeout() + ViewConfiguration.getLongPressTimeout() + 80L);
        event(sc.root, down, MotionEvent.ACTION_UP, dot.centerX(), dot.centerY());
        frames();
        assertEquals("a consumed long press must not also submit a dot", n, host.sent.size());
        assertEquals(originals, sc.originalHits.size());
    }

    private static void tapView(Scene sc, View target) {
        RectF b = bounds(target, sc.root); tap(sc, b.centerX(), b.centerY());
    }

    private static void tap(Scene sc, float x, float y) {
        long down = SystemClock.uptimeMillis();
        event(sc.root, down, MotionEvent.ACTION_DOWN, x, y); idle(16);
        event(sc.root, down, MotionEvent.ACTION_UP, x, y); idle(24);
    }

    private static void event(View receiver, long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try { receiver.dispatchTouchEvent(e); } finally { e.recycle(); }
    }

    private static AssertionError unsupported(Method m) { return new AssertionError("Unexpected framework call: " + m); }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        Object value = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (p, m, a) -> {
            if (m.getDeclaringClass() == Object.class) return switch (m.getName()) {
                case "toString" -> "Test " + type.getSimpleName();
                case "equals" -> p == a[0];
                case "hashCode" -> System.identityHashCode(p);
                default -> throw unsupported(m);
            };
            return handler.invoke(p, m, a);
        });
        return type.cast(value);
    }

    /** A tiny framework transport, not module logic. Only hook(executable).intercept(h) populates it. */
    private static final class HookTable {
        final Map<Method, List<XposedInterface.Hooker>> table = new HashMap<>();
        boolean detached;
        String reject;

        boolean registered(Method m) { return !table.getOrDefault(m, Collections.emptyList()).isEmpty(); }

        XposedInterface framework() {
            return proxy(XposedInterface.class, (p, m, a) -> switch (m.getName()) {
                case "hook" -> builder((Method) a[0]);
                case "log" -> null;
                case "deoptimize" -> true; // transport accepts each checked caller; not an ART emulation
                default -> throw unsupported(m);
            });
        }

        private XposedInterface.HookBuilder builder(Method target) {
            return proxy(XposedInterface.HookBuilder.class, (p, m, a) -> switch (m.getName()) {
                case "setPriority", "setExceptionMode", "setId" -> p;
                case "intercept" -> {
                    if(target.getName().equals(reject))throw new IllegalStateException("synthetic registration rejection");
                    XposedInterface.Hooker hook = (XposedInterface.Hooker) a[0];
                    List<XposedInterface.Hooker> list = table.computeIfAbsent(target, k -> new ArrayList<>());
                    list.add(hook);
                    yield proxy(XposedInterface.HookHandle.class, (handle, action, values) -> switch (action.getName()) {
                        case "getExecutable" -> target;
                        case "getId" -> null;
                        case "unhook" -> { list.remove(hook); if (list.isEmpty()) table.remove(target); yield null; }
                        default -> throw unsupported(action);
                    });
                }
                default -> throw unsupported(m);
            });
        }

        Object call(Method target, Object receiver, Object... args) throws Throwable {
            List<XposedInterface.Hooker> chain = new ArrayList<>(table.getOrDefault(target, Collections.emptyList()));
            return proceed(chain, 0, target, receiver, args);
        }

        private static Object proceed(List<XposedInterface.Hooker> chain, int i, Method target,
                                      Object receiver, Object[] args) throws Throwable {
            if (i == chain.size()) {
                // Also the zero-hooks path in the mutation job. Never synthesize a result or a count.
                target.setAccessible(true);
                try { return target.invoke(receiver, args); }
                catch (InvocationTargetException wrapped) { throw wrapped.getCause(); }
            }
            return chain.get(i).intercept(proxy(XposedInterface.Chain.class, (p, m, a) -> switch (m.getName()) {
                case "getThisObject" -> receiver;
                case "getExecutable" -> target;
                case "getArgs" -> {
                    if (target.getName().equals("onStartInputView")) throw new AssertionError("Opaque editor arguments");
                    yield Collections.unmodifiableList(Arrays.asList(args));
                }
                case "getArg" -> {
                    int index = (Integer) a[0];
                    if (target.getName().equals("onStartInputView") && index == 0) throw new AssertionError("Opaque editor");
                    yield args[index];
                }
                case "proceed" -> proceed(chain, i + 1, target, receiver, a == null ? args : (Object[]) a[0]);
                case "proceedWith" -> proceed(chain, i + 1, target, a[0], a.length == 1 ? args : (Object[]) a[1]);
                default -> throw unsupported(m);
            }));
        }
    }
}
