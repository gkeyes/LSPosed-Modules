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
import android.graphics.Typeface;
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
import com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel;
import com.tencent.wetype.plugin.hld.candidate.ImeCandidateView;
import com.tencent.wetype.plugin.hld.keyboard.s;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S8DoublePinT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.o;
import com.tencent.wetype.plugin.hld.model.N;
import com.tencent.wetype.plugin.hld.utils.D0;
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

    @After public void closeWindow() {
        try { if (controller != null) controller.close(); }
        finally { N.a.top = null; N.a.selected = null; D0.a.widePredicate = null; D0.a.left = false; }
    }

    @Test public void productionImeEntryBuildsNumericSide() throws Throwable {
        loadCurrent();
        Scene sc = ordinary();
        wideHeader(sc);
        View panel = nativePanel(sc, 232);
        View returned = create(sc); // the ONLY discovery event before the CI sentinel
        frames();
        assertEquals(1, service.creates);
        assertEquals("CURRENT_60201_IME_MUST_MOUNT_12_KEYS", 12, visibleNumericButtons(sc).size());
        assertEquals(0, service.starts); assertEquals(0, service.shows);
        assertSame(sc.root, returned);
        assertTrue(sc.root.isAttachedToWindow());
        assertEquals(Collections.singletonList(ARCHIVE), checkedArchives);
        assertEquals(Collections.singletonList(hostLoader), bindingRequests);
        assertTrue(hooks.registered(WxHldService.class.getDeclaredMethod("onCreateInputView")));
        assertTrue(hooks.registered(layoutMethod()));
        assertEquals(View.INVISIBLE, panel.getVisibility());
        assertKeys(sc);
    }

    @Test @Config(qualifiers = "w720dp-h960dp-port-mdpi")
    public void portraitImeEntryKeepsNumericTypefaceAfterRebuildAndSwap() throws Throwable {
        loadCurrent(); Scene sc = ordinary(); wideHeader(sc); View panel = nativePanel(sc, 232);
        open(sc); assertKeys(sc); assertRegularNumericButtons(sc);
        Button old = key(sc, "1");
        for (Button b : visibleNumericButtons(sc)) {
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.getPaint().setFakeBoldText(true);
        }
        frames(); assertRegularNumericButtons(sc);
        longDot(sc);
        for (Rect row : host.wideRowSamples.get(sc.keyboard)) row.offset(260, 0);
        panel.setLayoutParams(frame(232, ROWS_HEIGHT, 0, 0)); frames(); frames();
        assertKeys(sc); assertNotSame(old, key(sc, "1")); assertRegularNumericButtons(sc);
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

    @Test public void rootSwitchFinishAndReturnRetargetDispatch() throws Throwable {
        loadCurrent();
        Scene a = withNativeSide(ordinary());
        Scene b = withNativeSide(new Scene(WIDTH, false, false));
        attach(b, HEADER + ROWS_HEIGHT + 8);
        selectWide(a); // both trees exist, but the host model owns A at this event
        open(a);
        Button first = key(a, "1"); sendKey(a, "1", .5f);
        assertTrue(a.root.isAttachedToWindow());
        assertTrue(b.root.isAttachedToWindow());
        selectWide(b); service.supplyInputView(b.root); start(); // A changed; create did not return B
        first.performClick(); // intentionally stronger than hit-testing a stale reference
        assertEquals(1, host.sent.size()); // already inert BEFORE another frame
        untouched(a); // the old slot was released, not just silenced by N no longer selecting A
        frames(); assertKeys(b);
        Button second = key(b, "2"); sendKey(b, "2", .5f);
        callback("onFinishInputView", new Class<?>[] { boolean.class }, false);
        second.performClick(); first.performClick();
        assertEquals(2, host.sent.size());
        frames(); untouched(a); untouched(b);
        shown(); frames(); sendKey(b, "3", .5f);
        Button beforeHide = key(b, "3"); callback("onWindowHidden", NO_TYPES);
        beforeHide.performClick(); assertEquals(3, host.sent.size());
        selectWide(a); service.supplyInputView(a.root); shown(); frames();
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
        Scene sc = withNativeSide(ordinary()); open(sc); untouched(sc);
        host.isFloating = false; frames(); assertKeys(sc);
        Button prior = key(sc, "5");
        host.isFloating = true; prior.performClick(); // mode changed between frames
        assertTrue(host.sent.isEmpty()); frames(); untouched(sc);
    }

    @Test public void insufficientWidthDoesNotMount() throws Throwable {
        loadCurrent();
        Scene narrow = new Scene(168, false, false); attach(narrow, 0);
        open(narrow); untouched(narrow); hitOriginal(narrow, 0, 0);

        // A panel below three 32dp columns stays native; a panel below the old natural-width gate adapts.
        Scene sc = new Scene(WIDTH, false, false); attach(sc, HEADER + ROWS_HEIGHT + 8);
        wideHeader(sc);
        int needed = host.rows(sc.keyboard)[0].width() * 3;
        View panel = nativePanel(sc, 3 * 32 - 1);
        open(sc); untouched(sc); hitOriginal(sc, 0, 0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        lp.width = needed - 1; lp.leftMargin = sc.width - lp.width; panel.setLayoutParams(lp);
        frames(); assertKeys(sc); sendKey(sc, "1", .5f);
        lp.width = 232; lp.leftMargin = sc.width - lp.width; panel.setLayoutParams(lp);
        frames(); assertKeys(sc); sendKey(sc, "2", .5f);
    }

    @Test public void multipleKeyboardsDoNotMount() throws Throwable {
        loadCurrent(); Scene sc = withNativeSide(ordinary());
        // Ambiguity is about all keyboard surfaces, not just two instances of the accepted type.
        for (s extra : Arrays.asList(new S1ChineseT9Keyboard(activity), new s(activity))) {
            sc.area.addView(extra, frame(sc.width, ROWS_HEIGHT, 0, 0));
            open(sc); untouched(sc); assertEquals(1f, extra.getScaleX(), 0f);
            sc.area.removeView(extra); frames(); assertKeys(sc);
        }
    }

    @Test public void s8SubclassDoesNotMount() throws Throwable {
        loadCurrent(); Scene sc = withNativeSide(new Scene(WIDTH, true, false)); attach(sc, 0);
        open(sc); untouched(sc); hitOriginal(sc, 1, 1);
    }

    @Test public void inputAreaExcludesUnrelatedKeyboard() throws Throwable {
        loadCurrent(); Scene sc = withNativeSide(ordinary());
        Scene sibling = withNativeSide(new Scene(WIDTH, false, false));
        S1ChineseT9Keyboard outside = sibling.keyboard;
        sibling.area.removeView(outside);
        // A visible, equally mountable sibling BEHIND the accepted input area.
        sc.root.addView(outside, 0, frame(WIDTH, ROWS_HEIGHT, 0, HEADER));
        selectWide(sc); open(sc); assertKeys(sc); sendKey(sc, "6", .5f);
        assertEquals(1f, outside.getScaleX(), 0f);
        sc.area.removeView(sc.keyboard);
        N.a.selected = outside; // even the host selection and top now match that sibling
        frames();
        assertTrue(outside.isAttachedToWindow());
        assertTrue(addedButtons(sc).isEmpty()); // must not promote the unrelated keyboard
        assertEquals(View.VISIBLE, sibling.nativePanel.getVisibility());
        assertEquals(1, sibling.nativeSlot.getChildCount()); assertSame(sibling.nativePanel, sibling.nativeSlot.getChildAt(0));
        assertEquals(1f, outside.getScaleX(), 0f);
    }

    @Test public void returnedRootWaitsForAttachAndKeyboard() throws Throwable {
        loadCurrent(); Scene sc = withNativeSide(new Scene(WIDTH, false, false));
        sc.area.removeView(sc.keyboard);
        assertFalse(sc.root.isAttachedToWindow());
        assertSame(sc.root, create(sc));
        attach(sc, 0); frames(); assertTrue(addedButtons(sc).isEmpty());
        assertFalse(sc.keyboard.isAttachedToWindow()); assertEquals(View.VISIBLE, sc.nativePanel.getVisibility());
        sc.area.addView(sc.keyboard, sc.keyboardParams);
        frames(); assertKeys(sc); sendKey(sc, "7", .5f);
        assertEquals(1, service.creates); assertEquals(0, service.starts); assertEquals(0, service.shows);
    }

    @Test public void layoutRecoveryRequiresImeRootAncestor() throws Throwable {
        loadCurrent(); Scene unrelated = withNativeSide(ordinary()); frames();
        fireLayout(unrelated); frames(); untouched(unrelated);
        Scene ime = withNativeSide(new Scene(WIDTH, false, true));
        attach(ime, HEADER + ROWS_HEIGHT + 8); frames(); untouched(ime);
        fireLayout(ime); frames(); assertKeys(ime); untouched(unrelated);
        sendKey(ime, "8", .5f);
        assertEquals(0, service.creates); assertEquals(0, service.starts); assertEquals(0, service.shows);
    }

    @Test public void serviceStillMountsIfDrawingHookRegistrationFails() throws Throwable {
        hooks.reject = "onLayout"; loadCurrent(); Scene sc = withNativeSide(ordinary());
        assertFalse(hooks.registered(layoutMethod()));
        create(sc); frames(); assertKeys(sc); sendKey(sc, "2", .5f);
    }

    @Test public void drawingStillMountsIfPartialServiceRegistrationRollsBack() throws Throwable {
        hooks.reject = "onWindowHidden"; loadCurrent(); Scene sc = withNativeSide(new Scene(WIDTH, false, true));
        attach(sc, 0);
        assertFalse(hooks.registered(WxHldService.class.getDeclaredMethod("onCreateInputView")));
        assertTrue(hooks.registered(layoutMethod())); open(sc); untouched(sc);
        fireLayout(sc); frames(); assertKeys(sc); sendKey(sc, "8", .5f);
    }

    @Test public void invisibleCacheUsesSelectedIdentity() throws Throwable {
        loadCurrent(); Scene sc = withNativeSide(ordinary()); s cache = new s(activity);
        sc.area.addView(cache, frame(0, 0, 0, 0));
        android.animation.LayoutTransition still = new android.animation.LayoutTransition(); sc.area.setLayoutTransition(still);
        open(sc); assertKeys(sc); sendKey(sc, "4", .5f);
        assertSame(still, sc.area.getLayoutTransition());
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.APPEARING));
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.CHANGE_APPEARING));
        Button stale = key(sc, "4"); N.a.selected = cache;
        stale.performClick(); assertEquals(1, host.sent.size()); frames(); untouched(sc);
        assertTrue(still.isTransitionTypeEnabled(android.animation.LayoutTransition.DISAPPEARING));
        selectWide(sc); frames(); assertKeys(sc);
        assertSame(still, sc.area.getLayoutTransition()); sc.area.setLayoutTransition(null);
    }

    private ImeCandidateView wideHeader(Scene sc) {
        ImeCandidateView top = new ImeCandidateView(activity);
        top.setId(0x7f0900e7); sc.root.addView(top, frame(sc.width, HEADER, 0, 0));
        sc.wideTop = top;
        host.wideRowSamples.put(sc.keyboard, new Rect[] { new Rect(125, 4, 179, 56), new Rect(65, 64, 119, 116),
                new Rect(65, 124, 119, 176), new Rect(65, 184, 119, 236) });
        top.gate = type -> (Boolean) hooks.call(N.class.getDeclaredMethod("a2", int.class), N.a, type);
        selectWide(sc);
        return top;
    }

    private void selectWide(Scene sc) {
        N.a.selected = sc.keyboard; N.a.top = sc.wideTop;
        D0.a.widePredicate = sc.wideTop.gate;
    }

    private View nativePanel(Scene sc, int width) {
        FrameLayout slot = new FrameLayout(activity); slot.setId(0x7f0903c3);
        sc.slotParams = frame(sc.width, ROWS_HEIGHT, 0, 0);
        sc.keyboard.addView(slot, sc.slotParams);
        View panel = new ImeAlternativeWordsPanel(activity);
        sc.panelParams = frame(width, ROWS_HEIGHT, sc.width - width, 0);
        slot.addView(panel, sc.panelParams);
        sc.nativeSlot = slot; sc.nativePanel = panel;
        return panel;
    }

    /** Structure and host model only. Discovery still requires a service event or the drawing callback. */
    private Scene withNativeSide(Scene sc) { wideHeader(sc); nativePanel(sc, 232); return sc; }

    @Test public void wideSlotRoutesCandidatesOnlyWhileMounted() throws Throwable {
        loadCurrent(); Scene sc = ordinary(); var top = wideHeader(sc); View panel = nativePanel(sc, 232);
        assertTrue(hooks.registered(N.class.getDeclaredMethod("a2", int.class)));
        open(sc); assertKeys(sc); assertEquals(View.INVISIBLE, panel.getVisibility());
        top.w(new ArrayList<>(), 0, false, false); assertTrue("S1 uses the host top presentation", top.rendered);
        top.w(new ArrayList<>(), 6, false, false); assertFalse("S8 is never reclassified", top.rendered);
        top.f(new ArrayList<>(), null, new ArrayList<>(), null); assertTrue(top.rendered);
        top.h(Collections.emptyList(), null, false, null); assertTrue(top.rendered);
        assertTrue("unrelated caller still sees the native value", D0.a.b(0));
        N.a.selected = null;
        top.w(new ArrayList<>(), 0, false, false); assertFalse("wrong selected keyboard", top.rendered);
        selectWide(sc); frames();
        sendKey(sc, "7", .5f); longDot(sc); assertEquals(1, sc.keyboard.realignCount);
        callback("onFinishInputView", new Class<?>[] { boolean.class }, false);
        untouched(sc);
        top.w(new ArrayList<>(), 0, false, false); assertFalse("native route immediately restored", top.rendered);
    }

    @Test public void smallOrUnreadySlotKeepsNativeRouting() throws Throwable {
        loadCurrent(); Scene sc = ordinary(); var top = wideHeader(sc); nativePanel(sc, 21);
        open(sc); untouched(sc);
        top.w(new ArrayList<>(), 0, false, false); assertFalse(top.rendered);
    }

    // A 560-pixel S1 fits the 3.0.0 sibling bank in BOTH cases. Only the host hierarchy changes.
    @Test @Config(qualifiers = "w900dp-h600dp-land-mdpi")
    public void roomyOuterScreenKeepsNativeNineKeys() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); open(sc);
        assertEquals("OUTER_SCREEN_MUST_KEEP_NATIVE_9_KEYS",0,addedButtons(sc).size());
        untouched(sc);
        for(int r=0;r<3;r++) for(int c=0;c<3;c++) hitOriginal(sc,r,c);
        tapView(sc,sc.tool); tapView(sc,sc.candidate); tapView(sc,sc.suggestion);
        assertEquals(9,sc.originalHits.size()); assertEquals(1,sc.tools); assertEquals(1,sc.candidates);
        assertEquals(1,sc.suggestions); assertTrue(host.sent.isEmpty());
        int w=sc.keyboard.getWidth(), h=sc.keyboard.getHeight();
        wideHeader(sc); nativePanel(sc,232); frames(); assertKeys(sc);
        assertEquals(w,sc.keyboard.getWidth()); assertEquals(h,sc.keyboard.getHeight());
        assertEquals(1,service.creates); assertTrue(sc.keyboard.getMatrix().isIdentity());
    }

    @Test public void sameRootTemplateWithdrawalRevokesTapHoldAndCandidateRoute() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); var top=wideHeader(sc); View panel=nativePanel(sc,232);
        FrameLayout slot=(FrameLayout)panel.getParent(); ViewGroup.LayoutParams saved=slot.getLayoutParams();
        open(sc); assertKeys(sc); Button number=key(sc,"7"), dot=key(sc,".");
        Object token=sc.keyboard.getWindowToken(); int w=sc.keyboard.getWidth(),h=sc.keyboard.getHeight();
        sc.keyboard.removeView(slot); // host switched to single-column; no window/configuration callback
        top.w(new ArrayList<>(),0,false,false); assertFalse("return to host routing immediately",top.rendered);
        number.performClick(); dot.performLongClick(); assertEquals(0,sc.keyboard.realignCount); assertTrue(host.sent.isEmpty());
        frames(); assertTrue(addedButtons(sc).isEmpty()); assertTrue(sc.keyboard.getMatrix().isIdentity());
        assertSame(token,sc.keyboard.getWindowToken()); assertSame(sc.area,sc.keyboard.getParent());
        assertEquals(w,sc.keyboard.getWidth()); assertEquals(h,sc.keyboard.getHeight());
        assertEquals(View.VISIBLE,panel.getVisibility()); assertSame(slot,panel.getParent());
        sc.keyboard.addView(slot,saved); frames(); assertKeys(sc); assertNotSame(number,key(sc,"7"));
        number.performClick(); dot.performLongClick(); assertTrue(host.sent.isEmpty()); assertEquals(0,sc.keyboard.realignCount);
        top.w(new ArrayList<>(),0,false,false); assertTrue(top.rendered); sendKey(sc,"7",.8f);
        assertEquals(1,service.creates); assertEquals(1,service.starts); assertEquals(1,service.shows);
    }

    @Test public void movingSharedPanelOutOfAttachedSlotRestoresNativeRoute() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); var top=wideHeader(sc); View panel=nativePanel(sc,232);
        FrameLayout slot=(FrameLayout)panel.getParent(), elsewhere=new FrameLayout(activity);
        sc.root.addView(elsewhere,frame(1,1,0,0)); ViewGroup.LayoutParams saved=panel.getLayoutParams();
        open(sc); assertKeys(sc); Button old=key(sc,"0"), dot=key(sc,".");
        slot.removeView(panel); elsewhere.addView(panel,frame(1,1,0,0)); // same slot ID, keyboard, width and window
        top.f(new ArrayList<>(),null,new ArrayList<>(),null); assertFalse(top.rendered);
        old.performClick(); dot.performLongClick(); assertTrue(host.sent.isEmpty()); assertEquals(0,sc.keyboard.realignCount);
        frames(); assertTrue(addedButtons(sc).isEmpty()); assertEquals(0,slot.getChildCount());
        assertSame(sc.keyboard,slot.getParent()); assertSame(elsewhere,panel.getParent()); assertEquals(View.VISIBLE,panel.getVisibility());
        elsewhere.removeView(panel); slot.addView(panel,saved); frames(); assertKeys(sc);
        old.performClick(); dot.performLongClick(); assertTrue(host.sent.isEmpty()); assertEquals(0,sc.keyboard.realignCount);
        top.h(Collections.emptyList(),null,false,null); assertTrue(top.rendered); sendKey(sc,"0",.3f);
        assertEquals(1,service.creates);
    }

    @Test public void anEmptyOrLookalikeSlotNeverActivates() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); var top=wideHeader(sc);
        View p=nativePanel(sc,232); FrameLayout slot=(FrameLayout)p.getParent(); slot.removeView(p);
        open(sc); assertTrue(addedButtons(sc).isEmpty()); top.w(new ArrayList<>(),0,false,false); assertFalse(top.rendered);
        FrameLayout lookalike=new FrameLayout(activity); slot.addView(lookalike,frame(232,ROWS_HEIGHT,sc.width-232,0));
        lookalike.addView(p,frame(232,ROWS_HEIGHT,0,0)); frames(); assertTrue(addedButtons(sc).isEmpty());
        assertEquals(View.VISIBLE,p.getVisibility()); assertSame(lookalike,p.getParent());
        lookalike.removeView(p); slot.removeView(lookalike); slot.addView(p,frame(232,ROWS_HEIGHT,sc.width-232,0));
        frames(); assertKeys(sc); assertEquals(View.INVISIBLE,p.getVisibility());
    }

    @Test public void drawingRecoveryAlsoWaitsForTheHostsSidePanel() throws Throwable {
        loadCurrent(); Scene sc=new Scene(WIDTH,false,true); attach(sc,0); frames(); fireLayout(sc); frames();
        untouched(sc); var top=wideHeader(sc); View panel=nativePanel(sc,232); frames(); assertKeys(sc);
        Button stale=key(sc,"8"); ((ViewGroup)panel.getParent()).removeView(panel);
        top.w(new ArrayList<>(),0,false,false); assertFalse(top.rendered); stale.performClick(); frames();
        assertTrue(host.sent.isEmpty()); assertTrue(addedButtons(sc).isEmpty()); assertTrue(sc.keyboard.getMatrix().isIdentity());
        assertEquals(0,service.creates); assertEquals(0,service.starts); assertEquals(0,service.shows);
    }

    @Test public void replacementKeepsAllNineHostKeysAndTopTargetsTouchable() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); wideHeader(sc); nativePanel(sc,232); open(sc); assertKeys(sc);
        for(String label:LABELS) sendKey(sc,label,.15f);
        for(int r=0;r<3;r++) for(int c=0;c<3;c++) hitOriginal(sc,r,c);
        tapView(sc,sc.tool); tapView(sc,sc.candidate); tapView(sc,sc.suggestion);
        assertEquals(12,host.sent.size()); assertEquals(9,sc.originalHits.size()); assertEquals(1,sc.tools);
        assertEquals(1,sc.candidates); assertEquals(1,sc.suggestions); assertTrue(sc.keyboard.getMatrix().isIdentity());
        assertSame(sc.area,sc.keyboard.getParent()); assertKeys(sc);
    }

    @Test public void movingNativePanelToLeftRebuildsOneBankWithoutMirroringKeys() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); wideHeader(sc); View p=nativePanel(sc,232); open(sc); assertKeys(sc);
        Button old=key(sc,"2"); var nativeSide=com.tencent.wetype.plugin.hld.utils.D0.a;
        assertTrue(bounds(old,sc.root).left>sc.width/2f); boolean before=nativeSide.left;
        longDot(sc); assertEquals(!before,nativeSide.left); assertEquals(1,sc.keyboard.realignCount);
        // The real S1 realigns its own template. The fixture repositions that same native panel and its rows.
        for(Rect row:host.wideRowSamples.get(sc.keyboard)) row.offset(260,0);
        p.setLayoutParams(frame(232,ROWS_HEIGHT,0,0)); frames(); frames();
        assertKeys(sc); assertTrue(bounds(key(sc,"3"),sc.root).right<sc.width/2f); assertTrue(sc.keyboard.getMatrix().isIdentity());
        old.performClick(); assertTrue(host.sent.isEmpty()); host.composing=true;
        for(String label:LABELS) sendKey(sc,label,.85f); assertEquals(12,host.sent.size());
        assertEquals(Boolean.TRUE,host.sent.get(11).composingAtDelete());
    }

    @Test public void withdrawingPanelMidGestureDoesNotSendOrReplayIt() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); wideHeader(sc); View p=nativePanel(sc,232); open(sc); assertKeys(sc);
        List<Integer> originalEvents=new ArrayList<>(); sc.keyboard.setOnTouchListener((v,e)->{originalEvents.add(e.getActionMasked());return true;});
        RectF cell=bounds(key(sc,"5"),sc.root); long down=SystemClock.uptimeMillis();
        event(sc.root,down,MotionEvent.ACTION_DOWN,cell.centerX(),cell.centerY());
        p.setVisibility(View.GONE);
        event(sc.root,down,MotionEvent.ACTION_UP,cell.centerX(),cell.centerY()); frames();
        assertTrue(host.sent.isEmpty()); assertTrue(originalEvents.isEmpty()); assertTrue(addedButtons(sc).isEmpty());
    }

    @Test public void firstDownAfterHostWithdrawsPanelPassesThroughEvenInsideOldBank() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); wideHeader(sc); View p=nativePanel(sc,232); open(sc);
        List<Integer> received=new ArrayList<>(); List<Long> gestureTimes=new ArrayList<>();
        sc.keyboard.setOnTouchListener((v,e)->{received.add(e.getActionMasked());gestureTimes.add(e.getDownTime());return true;});
        for(int sample=0;sample<2;sample++) {
            assertKeys(sc); RectF a=bounds(key(sc,"1"),sc.root), b=bounds(key(sc,"2"),sc.root);
            float x=sample==0?a.centerX():(a.right+b.left)/2f, y=a.centerY();
            p.setVisibility(View.GONE); // first observer is the Android touch dispatcher, NOT w(), live(), or pre-draw
            long down=SystemClock.uptimeMillis(); event(sc.root,down,MotionEvent.ACTION_DOWN,x,y);
            assertEquals("the original S1 must receive the very same DOWN",Collections.singletonList(MotionEvent.ACTION_DOWN),received);
            event(sc.root,down,MotionEvent.ACTION_UP,x,y);
            assertEquals(Arrays.asList(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP),received);
            assertEquals(Arrays.asList(down,down),gestureTimes); assertTrue(host.sent.isEmpty());
            received.clear(); gestureTimes.clear(); frames(); assertTrue(addedButtons(sc).isEmpty()); assertEquals(View.GONE,p.getVisibility());
            p.setVisibility(View.VISIBLE); frames();
        }
        assertKeys(sc); assertEquals(1,service.creates);
    }

    @Test public void aHostHiddenSideStaysNativeUntilVisibleAgain() throws Throwable {
        loadCurrent(); Scene sc=ordinary(); var top=wideHeader(sc); View p=nativePanel(sc,232);
        p.setVisibility(View.INVISIBLE); open(sc); assertTrue(addedButtons(sc).isEmpty());
        top.w(new ArrayList<>(),0,false,false); assertFalse(top.rendered); assertEquals(View.INVISIBLE,p.getVisibility());
        p.setVisibility(View.VISIBLE); frames(); assertKeys(sc); Button stale=key(sc,"4");
        p.setVisibility(View.GONE); // references and ID still present; this is NOT an occupied native side
        top.h(Collections.emptyList(),null,false,null); assertFalse(top.rendered); stale.performClick(); assertTrue(host.sent.isEmpty());
        frames(); assertTrue(addedButtons(sc).isEmpty()); assertEquals(View.GONE,p.getVisibility());
        p.setVisibility(View.VISIBLE); frames(); assertKeys(sc); stale.performClick(); assertTrue(host.sent.isEmpty());
        top.w(new ArrayList<>(),0,false,false); assertTrue(top.rendered);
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
        Scene sc = withNativeSide(ordinary()); open(sc);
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
        Scene sc = withNativeSide(ordinary()); open(sc); untouched(sc); hitOriginal(sc, 1, 1);
        assertEquals(1, service.creates); assertEquals(1, service.starts); assertEquals(1, service.shows);
    }

    /** Same roomy dimensions as the native two-column fixture, but no native side or model setup. */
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

    /** Start with the ordinary host IME. Only the wide fixture adds a host header and native side panel. */
    private final class Scene {
        final int width;
        final FrameLayout root, area = new FrameLayout(activity), top = new FrameLayout(activity);
        final S1ChineseT9Keyboard keyboard;
        final FrameLayout.LayoutParams keyboardParams;
        final HostButton tool = new HostButton(activity), candidate = new HostButton(activity),
                suggestion = new HostButton(activity);
        final List<Integer> originalHits = new ArrayList<>();
        ImeCandidateView wideTop;
        FrameLayout nativeSlot;
        View nativePanel;
        FrameLayout.LayoutParams slotParams, panelParams;
        int downKey = -1, tools, candidates, suggestions;

        Scene(int width, boolean s8, boolean imeRoot) {
            this.width = width;
            root = imeRoot ? new ImeRootView(activity) : new FrameLayout(activity);
            keyboard = s8 ? new S8DoublePinT9Keyboard(activity) : new S1ChineseT9Keyboard(activity);
            area.setId(AREA_ID);
            root.addView(top, frame(width, HEADER, 0, 0));
            root.addView(area, frame(width, ROWS_HEIGHT, 0, HEADER));
            keyboardParams = frame(width, ROWS_HEIGHT, 0, 0);
            area.addView(keyboard, keyboardParams);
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

    // Ordinary host keycap rectangles in *unscaled local pixels*. Never supplied to a mount helper.
    private static Rect cap(View keyboard, int row, int column) {
        int pitch = keyboard.getWidth() / 6, h = keyboard.getHeight() / 4;
        int x = (keyboard.getWidth() - 3 * pitch) / 2 + column * pitch;
        return new Rect(x + 4, row * h + 4, x + pitch - 4, (row + 1) * h - 4);
    }

    private int originalAt(View keyboard, int x, int y) {
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++)
            if (host.keyCap(keyboard, r, c).contains(x, y)) return r * 3 + c;
        return -1;
    }

    private record Press(View receiver, String label, Boolean composingAtDelete) {}

    private static final class HostDouble implements HostApi {
        final List<Press> sent = new ArrayList<>();
        final Map<View, Rect[]> wideRowSamples = new HashMap<>();
        boolean composing, isFloating;
        @Override public View selected() { return N.a.p0(); }
        @Override public Class<?> keyboardClass() { return S1ChineseT9Keyboard.class; }
        @Override public boolean floating() { return isFloating; }
        Rect keyCap(View keyboard, int row, int column) {
            Rect[] samples = wideRowSamples.get(keyboard);
            if (samples == null) return cap(keyboard, row, column);
            // Wide samples: key_2 is the middle cap, key_4/key_7 are the first column.
            Rect r = new Rect(samples[row]);
            r.offset((column - (row == 0 ? 1 : 0)) * (samples[0].left - samples[1].left), 0);
            return r;
        }
        @Override public Rect[] rows(View keyboard) {
            // Deliberately even answers for S8: a rejection cannot be manufactured by this fake.
            Rect[] samples = wideRowSamples.get(keyboard);
            if (samples != null) return new Rect[] { new Rect(samples[0]), new Rect(samples[1]),
                    new Rect(samples[2]), new Rect(samples[3]) };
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

    private static void assertRegularNumericButtons(Scene sc) {
        List<Button> buttons = visibleNumericButtons(sc);
        assertEquals(12, buttons.size());
        for (Button b : buttons) {
            assertFalse("module numeric glyphs use regular typeface", b.getTypeface().isBold());
            assertEquals(400, b.getTypeface().getWeight());
            assertEquals(400, b.getPaint().getTypeface().getWeight());
            assertFalse("module numeric glyphs do not use synthetic bold", b.getPaint().isFakeBoldText());
            assertTrue(b.getTextSize() > 0f);
        }
    }

    private static void assertKeys(Scene sc) {
        assertNotNull("expected native side for a mounted keyboard", sc.nativeSlot);
        assertSame(sc.keyboard, sc.nativeSlot.getParent()); assertSame(sc.nativeSlot, sc.nativePanel.getParent());
        assertEquals(View.INVISIBLE, sc.nativePanel.getVisibility());
        assertKeyboardGeometry(sc);
        assertEquals("one pad only, including invisible buttons", 12, addedButtons(sc).size());
        List<Button> inSlot = new ArrayList<>(); collect(sc.nativeSlot, inSlot);
        assertEquals("all twelve buttons are in the host slot, not beside S1", 12, inSlot.size());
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

    private static void assertKeyboardGeometry(Scene sc) {
        assertSame(sc.area, sc.keyboard.getParent()); assertSame(sc.keyboardParams, sc.keyboard.getLayoutParams());
        assertTrue(sc.keyboard.isShown());
        assertEquals(sc.width, sc.keyboard.getWidth()); assertEquals(ROWS_HEIGHT, sc.keyboard.getHeight());
        assertEquals(new RectF(0, HEADER, sc.width, HEADER + ROWS_HEIGHT), bounds(sc.keyboard, sc.root));
        assertEquals(1f, sc.keyboard.getAlpha(), 0f); assertTrue(sc.keyboard.getMatrix().isIdentity());
        assertNull(sc.keyboard.getClipBounds());
    }

    private static void untouched(Scene sc) {
        assertTrue(sc.root.isAttachedToWindow());
        assertTrue("no custom buttons, even hidden ones", addedButtons(sc).isEmpty());
        assertKeyboardGeometry(sc);
        if (sc.nativeSlot == null) {
            assertEquals("ordinary S1 stays empty", 0, sc.keyboard.getChildCount());
        } else {
            // Compare to the objects installed by the host fixture, not whatever findViewById returns now.
            assertEquals(1, sc.keyboard.getChildCount()); assertSame(sc.nativeSlot, sc.keyboard.getChildAt(0));
            assertSame(sc.keyboard, sc.nativeSlot.getParent()); assertSame(sc.slotParams, sc.nativeSlot.getLayoutParams());
            assertTrue(sc.nativeSlot.isShown());
            assertEquals(1, sc.nativeSlot.getChildCount()); assertSame(sc.nativePanel, sc.nativeSlot.getChildAt(0));
            assertSame(sc.nativeSlot, sc.nativePanel.getParent()); assertSame(sc.panelParams, sc.nativePanel.getLayoutParams());
            assertEquals(View.VISIBLE, sc.nativePanel.getVisibility()); assertTrue(sc.nativePanel.isShown());
        }
        for (int i = 0; i < sc.area.getChildCount(); i++) assertTrue(sc.area.getChildAt(i) instanceof s);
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

    private void hitOriginal(Scene sc, int r, int c) {
        RectF cap = map(sc.keyboard, new RectF(host.keyCap(sc.keyboard, r, c)), sc.root);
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
