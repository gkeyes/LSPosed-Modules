package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;

import com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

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

/** Attached framework views and hit testing; the only route here is a counting test double. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SlotBoardTest {
    private static final int ID = 0x7f0903c3, KW = 606, KH = 232, PW = 204, PH = 210;
    private static final List<String> LABELS = Arrays.asList("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫");
    private ActivityController<Activity> window;
    private Activity activity;
    private FrameLayout stage;

    @Before public void attachWindow() {
        window = Robolectric.buildActivity(Activity.class).setup(); activity = window.get();
        stage = new FrameLayout(activity); activity.setContentView(stage); window.windowFocusChanged(true);
        idle(48); layout();
    }

    @After public void detachWindow() { if (window != null) window.close(); }

    private static final class Route implements SlotBoard.Keys {
        final List<String> taps = new ArrayList<>(); int swaps;
        @Override public boolean current() { return true; }
        @Override public void tap(String label) { taps.add(label); }
        @Override public void swap() { ++swaps; }
    }

    private final class Scene {
        final FrameLayout root = new FrameLayout(activity), slot = new FrameLayout(activity);
        final S1ChineseT9Keyboard k = new S1ChineseT9Keyboard(activity);
        final ImeAlternativeWordsPanel p = new ImeAlternativeWordsPanel(activity);
        final View tool = new View(activity), item = new View(activity);
        final Route route = new Route();
        final Rect[] rows;
        final List<Integer> originalXs = new ArrayList<>();
        int toolHits, panelHits;

        Scene(boolean left, boolean fullSlot, int top) {
            stage.addView(root, frame(KW + 44, KH + 38, 17, top));
            root.addView(k, frame(KW, KH, 19, 30)); k.setTranslationX(3f);
            tool.setOnClickListener(v -> ++toolHits); root.addView(tool, frame(40, 22, 19, 2));
            k.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_UP) originalXs.add((int) e.getX());
                return true;
            });
            slot.setId(ID); slot.setPadding(4, 3, 4, 3); slot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            k.addView(slot, frame(fullSlot ? KW : 238, fullSlot ? KH : 220, fullSlot ? 0 : 11, fullSlot ? 0 : 6));
            slot.setTranslationX(fullSlot ? 0f : 2f);
            int panelMargin = left ? 9 : 378;
            slot.addView(p, frame(PW, PH, panelMargin, 6)); p.setTranslationX(1f);
            item.setOnClickListener(v -> ++panelHits); p.addView(item, new FrameLayout.LayoutParams(-1, -1));
            int m = left ? 268 : 112;
            rows = new Rect[]{new Rect(m + 64, 18, m + 128, 59), new Rect(m, 66, m + 60, 104),
                    new Rect(m, 115, m + 62, 157), new Rect(m, 171, m + 62, 213)};
            layout();
        }
        SlotBoard show(SlotBoard prev) { return SlotBoard.show(prev, k, slot, rows, route); }
    }

    @Test public void rightFullSlotKeepsNativeMeasurementAndOriginalWidthTargets() {
        Scene s = new Scene(false, true, 7);
        ViewGroup.LayoutParams pParams = s.p.getLayoutParams(), kParams = s.k.getLayoutParams();
        Rect kb = bounds(s.k), nativeArea = bounds(s.p);
        assertEquals(kb.width(), s.slot.getWidth()); assertTrue(nativeArea.left > kb.centerX());
        click(nativeArea.centerX(), nativeArea.centerY()); assertEquals(1, s.panelHits);
        SlotBoard board = s.show(null); assertNotNull(board); layout(); assertTrue(board.live());
        assertEquals(View.INVISIBLE, s.p.getVisibility()); assertSame(s.slot, s.p.getParent());
        assertSame(s.p, s.slot.getChildAt(0)); assertSame(pParams, s.p.getLayoutParams());
        assertSame(s.root, s.k.getParent()); assertSame(kParams, s.k.getLayoutParams());
        assertEquals(nativeArea, bounds(s.p)); assertEquals(PW, s.p.getMeasuredWidth()); assertEquals(PH, s.p.getMeasuredHeight());
        assertEquals(kb, bounds(s.k)); assertEquals(1f, s.k.getScaleX(), 0f); assertEquals(3f, s.k.getTranslationX(), 0f);
        checkGeometryAndTouch(s);
        Rect tool = bounds(s.tool); click(tool.centerX(), tool.centerY()); assertEquals(1, s.toolHits);
        assertEquals(1, s.panelHits);
        Button stale = key(s, 0); board.remove(); board.remove(); stale.performClick(); layout();
        assertFalse(board.live()); assertEquals(1, s.slot.getChildCount()); assertSame(s.p, s.slot.getChildAt(0));
        assertEquals(View.VISIBLE, s.p.getVisibility()); assertSame(pParams, s.p.getLayoutParams());
        assertEquals(nativeArea, bounds(s.p)); click(nativeArea.centerX(), nativeArea.centerY()); assertEquals(2, s.panelHits);
        assertEquals(LABELS, s.route.taps);
    }

    @Test public void leftOffsetSlotAlignsAllFourRowsWithoutMirroringS1() {
        Scene s = new Scene(true, false, 7); Rect old = bounds(s.k);
        assertTrue(s.slot.getWidth() < old.width() / 2); assertNotEquals(bounds(s.slot).left, bounds(s.p).left);
        assertTrue(bounds(s.p).right < old.centerX());
        SlotBoard board = s.show(null); assertNotNull(board); layout(); assertTrue(board.live());
        checkGeometryAndTouch(s);
        assertEquals(old, bounds(s.k)); assertSame(s.root, s.k.getParent()); assertEquals(1f, s.k.getScaleX(), 0f);
        assertEquals(2f, s.slot.getTranslationX(), 0f); assertEquals(1f, s.p.getTranslationX(), 0f);
        board.remove(); assertEquals(View.VISIBLE, s.p.getVisibility()); assertEquals(0, s.panelHits);
    }

    @Test public void rightPanelRowsReachOuterPanelEdge() {
        Scene s = new Scene(false, true, 7); SlotBoard board = s.show(null);
        assertNotNull(board); layout(); assertTrue(board.live());
        assertRowsAtOuterEdge(s);
        click(bounds(key(s, 0)).centerX(), bounds(key(s, 0)).centerY());
        click(bounds(key(s, 2)).centerX(), bounds(key(s, 2)).centerY());
        assertEquals(Arrays.asList("1", "3"), s.route.taps);
    }

    @Test public void leftPanelRowsReachOuterPanelEdge() {
        Scene s = new Scene(true, false, 7); SlotBoard board = s.show(null);
        assertNotNull(board); layout(); assertTrue(board.live());
        assertRowsAtOuterEdge(s);
        click(bounds(key(s, 0)).centerX(), bounds(key(s, 0)).centerY());
        click(bounds(key(s, 2)).centerX(), bounds(key(s, 2)).centerY());
        assertEquals(Arrays.asList("1", "3"), s.route.taps);
    }

    @Test public void minimumWidthHasNoOutwardSlack() {
        Scene s = new Scene(false, true, 7);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) s.p.getLayoutParams();
        lp.width = 3 * 32; s.p.setLayoutParams(lp); layout();
        SlotBoard board = s.show(null); assertNotNull(board); layout(); assertTrue(board.live());
        assertRowsAtOuterEdge(s);
        for (int i = 0; i < 12; i++) assertEquals(32, key(s, i).getWidth());
    }

    @Test @Config(qualifiers = "w720dp-h960dp-port-mdpi")
    public void portraitButtonsStayRegularAfterRelayout() {
        Scene s = new Scene(false, true, 7); SlotBoard board = s.show(null);
        assertNotNull(board); layout(); assertTrue(board.live()); assertRegularButtons(s);
        for (int i = 0; i < 12; i++) {
            Button b = key(s, i);
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.getPaint().setFakeBoldText(true);
        }
        layout(); assertRegularButtons(s);
    }

    @Test public void dotTapAndHoldDispatchOnceAndOnlyThroughTheirOwnRoutes() {
        Scene s = new Scene(false, true, 7); SlotBoard board = s.show(null); assertNotNull(board); layout();
        Rect dot = bounds(key(s, 9)), oldNative = bounds(s.p);
        click(dot.centerX(), dot.centerY()); assertEquals(Collections.singletonList("."), s.route.taps); assertEquals(0, s.route.swaps);
        long down = SystemClock.uptimeMillis(); event(down, MotionEvent.ACTION_DOWN, dot.centerX(), dot.centerY());
        idle(ViewConfiguration.getTapTimeout() + ViewConfiguration.getLongPressTimeout() + 64L);
        assertEquals(1, s.route.swaps);
        event(down, MotionEvent.ACTION_UP, dot.centerX(), dot.centerY()); idle(48);
        assertEquals(Collections.singletonList("."), s.route.taps); assertEquals(1, s.route.swaps);
        assertEquals(oldNative, bounds(s.p)); assertEquals(dot, bounds(key(s, 9))); // swap did not mirror this test's host
        assertTrue(s.originalXs.isEmpty()); assertEquals(0, s.panelHits); assertTrue(board.live());
    }

    @Test public void aStillAttachedOldRootAndRevokedRouteCannotDispatch() {
        Scene a = new Scene(false, true, 5), b = new Scene(true, false, 283);
        SlotBoard old = a.show(null); assertNotNull(old); Button stale = key(a, 9);
        stale.performClick(); assertEquals(Collections.singletonList("."), a.route.taps);
        SlotBoard next = b.show(old); assertNotNull(next);
        assertTrue(a.root.isAttachedToWindow()); assertTrue(b.root.isAttachedToWindow()); assertFalse(old.live());
        assertEquals(View.VISIBLE, a.p.getVisibility()); assertEquals(1, a.slot.getChildCount());
        stale.performLongClick(); stale.performClick(); assertEquals(0, a.route.swaps); assertEquals(1, a.route.taps.size());
        Button current = key(b, 0); current.performClick(); assertEquals(Collections.singletonList("1"), b.route.taps);
        assertNull(SlotBoard.show(next, b.k, b.slot, b.rows, null));
        current.performClick(); assertEquals(1, b.route.taps.size()); assertFalse(next.live());
        assertNull(SlotBoard.show(null, b.k, b.slot, b.rows, null)); assertEquals(View.VISIBLE, b.p.getVisibility());
        assertEquals(1, b.slot.getChildCount());
    }

    @Test public void wrongIdIndirectSlotAndAmbiguousOrInvisiblePanelsAreUntouched() {
        Scene s = new Scene(false, true, 7);
        s.slot.setId(View.NO_ID); assertNull(s.show(null)); s.slot.setId(ID);
        View duplicateSlot = new FrameLayout(activity); duplicateSlot.setId(ID); s.k.addView(duplicateSlot, frame(10, 10, 0, 0));
        assertNull(s.show(null)); s.k.removeView(duplicateSlot);
        ImeAlternativeWordsPanel duplicatePanel = new ImeAlternativeWordsPanel(activity);
        duplicatePanel.setVisibility(View.GONE); s.slot.addView(duplicatePanel, frame(PW, PH, 0, 0));
        assertNull(s.show(null)); s.slot.removeView(duplicatePanel);
        for (int visibility : new int[]{View.INVISIBLE, View.GONE}) {
            s.p.setVisibility(visibility); assertNull(s.show(null)); assertEquals(visibility, s.p.getVisibility());
        }
        s.p.setVisibility(View.VISIBLE);
        ViewGroup.LayoutParams saved = s.p.getLayoutParams(); s.slot.removeView(s.p);
        FrameLayout wrapper = new FrameLayout(activity); s.slot.addView(wrapper, saved);
        wrapper.addView(s.p, new FrameLayout.LayoutParams(-1, -1)); layout();
        assertNull(s.show(null)); assertSame(wrapper, s.p.getParent()); // no recursive name search or guessed replacement
        wrapper.removeView(s.p); s.slot.removeView(wrapper); s.slot.addView(s.p, saved);
        ViewGroup.LayoutParams slotParams = s.slot.getLayoutParams(); s.k.removeView(s.slot);
        s.k.addView(wrapper, slotParams); wrapper.addView(s.slot, new FrameLayout.LayoutParams(-1, -1)); layout();
        assertNull(s.show(null)); assertEquals(1, s.slot.getChildCount()); assertEquals(View.VISIBLE, s.p.getVisibility());
        assertTrue(s.route.taps.isEmpty()); assertEquals(1f, s.k.getScaleX(), 0f);
    }

    @Test public void refusesNarrowShortClippedAndOverlappingUnsampledMainKey() {
        Scene s = new Scene(false, true, 7);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) s.p.getLayoutParams();
        lp.width = 3 * s.rows[0].width() - 1; s.p.setLayoutParams(lp); layout();
        SlotBoard adapted = s.show(null); assertNotNull(adapted); layout(); assertTrue(adapted.live());
        assertTrue(key(s, 0).getWidth() < s.rows[0].width());
        ViewGroup narrowPad = (ViewGroup) s.slot.getChildAt(1); Rect narrowBank = bounds(narrowPad);
        for (int i = 0; i < 12; ++i) {
            Button b = key(s, i); Rect r = bounds(b); assertTrue(narrowBank.contains(r)); click(r.centerX(), r.centerY());
        }
        assertEquals(LABELS, s.route.taps); assertTrue(s.originalXs.isEmpty()); s.route.taps.clear();
        adapted.remove(); idle(48); layout(); assertEquals(View.VISIBLE, s.p.getVisibility());
        lp.width = 3 * 32; s.p.setLayoutParams(lp); layout();
        SlotBoard atFloor = s.show(null); assertNotNull(atFloor); atFloor.remove(); idle(48); layout();
        lp.width = 3 * 32 - 1; s.p.setLayoutParams(lp); layout(); assertNull(s.show(null));
        lp.width = PW; s.p.setLayoutParams(lp); layout();
        Rect[] bad = rowsCopy(s.rows); bad[2].bottom = bad[2].top + 31;
        assertNull(SlotBoard.show(null, s.k, s.slot, bad, s.route));
        bad = rowsCopy(s.rows); bad[1].top = bad[0].bottom - 1;
        assertNull(SlotBoard.show(null, s.k, s.slot, bad, s.route));
        bad = rowsCopy(s.rows); bad[3].bottom = KH; // final strip extends below the native panel
        assertNull(SlotBoard.show(null, s.k, s.slot, bad, s.route));
        s.slot.setClipBounds(new Rect(0, 0, 80, KH)); assertNull(s.show(null)); s.slot.setClipBounds(null);
        s.k.setScaleX(.9f); assertNull(s.show(null)); assertEquals(.9f, s.k.getScaleX(), 0f); s.k.setScaleX(1f);
        int desiredLeft = bounds(s.k).left + s.rows[0].right + 2; // inside third column, outside *all* supplied samples
        s.p.setTranslationX(s.p.getTranslationX() + desiredLeft - bounds(s.p).left);
        for (Rect sample : s.rows) assertTrue(bounds(s.p).left >= bounds(s.k).left + sample.right);
        assertNull(s.show(null)); assertEquals(1, s.slot.getChildCount()); assertEquals(View.VISIBLE, s.p.getVisibility());
        assertTrue(s.route.taps.isEmpty());
    }

    @Test public void anOverlappingHostLayerCannotLeaveAnUnreachableActiveBoard() {
        Scene s = new Scene(false, true, 7);
        View aboveSlot = new View(activity); aboveSlot.setAlpha(0f); aboveSlot.setClickable(true);
        s.k.addView(aboveSlot, frame(PW, KH, bounds(s.p).left - bounds(s.k).left, 0)); layout();
        assertNull(s.show(null)); assertEquals(View.VISIBLE, s.p.getVisibility()); assertEquals(1, s.slot.getChildCount());
        aboveSlot.setVisibility(View.GONE); SlotBoard board = s.show(null); assertNotNull(board);
        Button stale = key(s, 0); View insideSlot = new View(activity);
        s.slot.addView(insideSlot, frame(PW, PH, 378, 6)); layout(); stale.performClick();
        assertFalse(board.live()); assertTrue(s.route.taps.isEmpty()); assertEquals(View.VISIBLE, s.p.getVisibility());
        assertSame(s.slot, insideSlot.getParent()); assertEquals(2, s.slot.getChildCount());
    }

    @Test public void hostVisibilityAndReplacementWinOverStaleControls() {
        Scene s = new Scene(false, true, 7); SlotBoard first = s.show(null); assertNotNull(first);
        Button old = key(s, 0); s.p.setVisibility(View.GONE); old.performClick();
        assertFalse(first.live()); assertEquals(View.GONE, s.p.getVisibility()); assertEquals(1, s.slot.getChildCount());
        s.p.setVisibility(View.VISIBLE); layout(); SlotBoard again = s.show(null); assertNotNull(again);
        s.p.setVisibility(View.VISIBLE); assertNull(s.show(again)); assertEquals(View.VISIBLE, s.p.getVisibility());
        SlotBoard third = s.show(null); assertNotNull(third); Button dot = key(s, 9);
        ViewGroup.LayoutParams lp = s.p.getLayoutParams(); s.slot.removeView(s.p);
        ImeAlternativeWordsPanel replacement = new ImeAlternativeWordsPanel(activity);
        replacement.setVisibility(View.GONE); s.slot.addView(replacement, lp);
        FrameLayout elsewhere = new FrameLayout(activity); s.root.addView(elsewhere, frame(20, 20, 0, 0));
        elsewhere.addView(s.p, frame(20, 20, 0, 0)); s.p.setVisibility(View.GONE);
        third.remove(); dot.performLongClick(); dot.performClick(); idle(48); layout();
        assertFalse(third.live()); assertEquals(View.GONE, replacement.getVisibility()); assertSame(s.slot, replacement.getParent());
        assertSame(elsewhere, s.p.getParent()); assertEquals(View.GONE, s.p.getVisibility());
        assertEquals(1, s.slot.getChildCount()); assertTrue(s.route.taps.isEmpty()); assertEquals(0, s.route.swaps);
    }

    @Test public void detachReparentAndChangedPanelBoundsRetireOldLease() {
        Scene s = new Scene(true, false, 7); SlotBoard first = s.show(null); assertNotNull(first);
        Button old = key(s, 1); s.p.setTranslationX(4f); old.performClick(); // stale before next pre-draw
        assertFalse(first.live()); assertEquals(4f, s.p.getTranslationX(), 0f); assertEquals(View.VISIBLE, s.p.getVisibility());
        SlotBoard second = s.show(null); assertNotNull(second); Button stale = key(s, 2);
        ViewGroup.LayoutParams lp = s.k.getLayoutParams(); s.root.removeView(s.k);
        FrameLayout newRoot = new FrameLayout(activity); stage.addView(newRoot, frame(KW + 50, KH + 40, 5, 285));
        newRoot.addView(s.k, lp); stale.performClick(); idle(48); layout();
        assertTrue(s.root.isAttachedToWindow()); assertSame(newRoot, s.k.getParent()); assertFalse(second.live());
        assertEquals(1, s.slot.getChildCount()); assertEquals(View.VISIBLE, s.p.getVisibility());
        assertTrue(s.route.taps.isEmpty()); SlotBoard fresh = s.show(null); assertNotNull(fresh); assertTrue(fresh.live());
    }

    @Test public void failedStagingAndPostHideValidationRollBack() {
        Scene s = new Scene(false, true, 7);
        // The host can change the hierarchy *synchronously* during addView. Nothing can send while staging.
        int[] staged = {0};
        s.slot.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) {
                if (child == s.p) return;
                ++staged[0]; assertEquals(View.VISIBLE, s.p.getVisibility());
                Button b = (Button) ((ViewGroup) child).getChildAt(0); b.performClick(); b.setEnabled(false);
            }
            @Override public void onChildViewRemoved(View parent, View child) { }
        });
        assertNull(s.show(null)); assertEquals(1, staged[0]); assertEquals(1, s.slot.getChildCount());
        assertEquals(View.VISIBLE, s.p.getVisibility()); assertTrue(s.route.taps.isEmpty());
        s.slot.setOnHierarchyChangeListener(null);
        // Now fail *after* INVISIBLE was written. At its first write all twelve targets must already be usable.
        int[] hides = {0};
        s.p.addView(new View(activity) {
            @Override protected void onVisibilityChanged(View changedView, int visibility) {
                super.onVisibilityChanged(changedView, visibility);
                if (changedView != s.p || visibility != View.INVISIBLE) return;
                ++hides[0];
                for (int i = 0; i < 12; ++i) {
                    Button b = key(s, i);
                    assertTrue(b.isAttachedToWindow()); assertTrue(b.isShown()); assertTrue(b.isEnabled());
                    assertTrue(b.getMeasuredWidth() >= 32); assertEquals(b.getMeasuredWidth(), b.getWidth());
                }
                key(s, 11).setEnabled(false);
            }
        }, frame(1, 1, 0, 0)); layout();
        assertNull(s.show(null)); assertEquals(1, hides[0]); assertEquals(View.VISIBLE, s.p.getVisibility());
        assertSame(s.p, s.slot.getChildAt(0)); assertEquals(1, s.slot.getChildCount()); assertEquals(PW, s.p.getMeasuredWidth());
        assertTrue(s.route.taps.isEmpty());
    }

    @Test public void refreshReusesControlsAndNeverRetriesAThrowingRoute() {
        Scene s = new Scene(false, true, 7); SlotBoard board = s.show(null); assertNotNull(board); Button first = key(s, 0);
        int[] attempts = {0};
        SlotBoard refreshed = SlotBoard.show(board, s.k, s.slot, rowsCopy(s.rows), new SlotBoard.Keys() {
            @Override public boolean current() { return true; }
            @Override public void tap(String label) { ++attempts[0]; throw new IllegalStateException("route withdrawn"); }
            @Override public void swap() { fail("tap is not a swap"); }
        });
        assertSame(board, refreshed); assertSame(first, key(s, 0)); first.performClick(); first.performClick();
        assertEquals(1, attempts[0]); assertTrue(s.route.taps.isEmpty()); assertFalse(board.live());
        assertEquals(View.VISIBLE, s.p.getVisibility()); assertEquals(1, s.slot.getChildCount());
    }

    private void checkGeometryAndTouch(Scene s) {
        Rect k = bounds(s.k), p = bounds(s.p); ViewGroup pad = (ViewGroup) s.slot.getChildAt(1);
        assertEquals(12, pad.getChildCount()); assertEquals(2, s.slot.getChildCount());
        Rect bank = bounds(pad); assertEquals(p.left, bank.left); assertEquals(p.right, bank.right);
        assertEquals(k.top + s.rows[0].top, bank.top); assertEquals(k.top + s.rows[3].bottom, bank.bottom);
        Rect prev = null;
        for (int i = 0; i < 12; ++i) {
            Button b = key(s, i); assertTrue(Button.class.isAssignableFrom(b.getClass())); assertFalse("numeric glyphs use regular typeface", b.getTypeface().isBold()); assertEquals(400, b.getTypeface().getWeight()); assertEquals(LABELS.get(i), b.getText().toString());
            Rect actual = bounds(b), row = s.rows[i / 3]; assertTrue(bank.contains(actual));
            assertEquals(k.top + row.top, actual.top); assertEquals(k.top + row.bottom, actual.bottom);
            assertEquals(i < 9 ? row.width() : 62, actual.width());
            if (i % 3 != 0) assertTrue(prev.right <= actual.left);
            click((i & 1) == 0 ? actual.left + 1 : actual.right - 2, actual.centerY()); prev = actual;
        }
        assertEquals(LABELS, s.route.taps); assertEquals(0, s.route.swaps); assertTrue(s.originalXs.isEmpty());
        for (int i = 0; i < 3; i++) {
            Rect r = s.rows[i]; click(k.left + r.left + 1, k.top + r.centerY()); click(k.left + r.right - 2, k.top + r.centerY());
            assertEquals(Integer.valueOf(r.left + 1), s.originalXs.get(2 * i));
            assertEquals(Integer.valueOf(r.right - 2), s.originalXs.get(2 * i + 1));
        }
        assertEquals(6, s.originalXs.size()); assertEquals(12, s.route.taps.size());
    }

    private static void assertRowsAtOuterEdge(Scene s) {
        Rect panel = bounds(s.p), keyboard = bounds(s.k);
        boolean right = panel.centerX() > keyboard.centerX();
        for (int row = 0; row < 4; row++) {
            Rect first = bounds(key(s, 3 * row)), last = bounds(key(s, 3 * row + 2));
            if (right) assertEquals("right rows use the panel's outer edge", panel.right, last.right);
            else assertEquals("left rows use the panel's outer edge", panel.left, first.left);
        }
    }

    private static void assertRegularButtons(Scene s) {
        for (int i = 0; i < 12; i++) {
            Button b = key(s, i);
            assertFalse("numeric glyphs use regular typeface", b.getTypeface().isBold());
            assertEquals(400, b.getTypeface().getWeight());
            assertEquals(400, b.getPaint().getTypeface().getWeight());
            assertFalse("numeric glyphs do not use synthetic bold", b.getPaint().isFakeBoldText());
        }
    }

    private static Button key(Scene s, int index) { return (Button) ((ViewGroup) s.slot.getChildAt(1)).getChildAt(index); }
    private static Rect[] rowsCopy(Rect[] rows) { return new Rect[]{new Rect(rows[0]), new Rect(rows[1]), new Rect(rows[2]), new Rect(rows[3])}; }
    private static FrameLayout.LayoutParams frame(int w, int h, int x, int y) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = x; lp.topMargin = y; return lp;
    }
    private static Rect bounds(View v) {
        int[] a = new int[2]; v.getLocationInWindow(a); return new Rect(a[0], a[1], a[0] + v.getWidth(), a[1] + v.getHeight());
    }
    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
    private static void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS); }
    private void layout() {
        View decor = activity.getWindow().getDecorView();
        decor.measure(exact(960), exact(720)); decor.layout(0, 0, 960, 720);
        decor.getViewTreeObserver().dispatchOnPreDraw();
    }
    private void click(int x, int y) {
        long down = SystemClock.uptimeMillis(); event(down, MotionEvent.ACTION_DOWN, x, y); idle(8);
        event(down, MotionEvent.ACTION_UP, x, y); idle(40);
    }
    private void event(long down, int action, int wx, int wy) {
        Rect sr = bounds(stage);
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, wx - sr.left, wy - sr.top, 0);
        try { assertTrue(stage.dispatchTouchEvent(event)); } finally { event.recycle(); }
    }
}
