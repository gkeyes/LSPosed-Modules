package local.wetype.gridfont.v60201;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercises Android's View matrix and the direct parent's dispatch, not a mirrored hit-test. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE, qualifiers = "w480dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SplitBoardTest {
    private ActivityController<Activity> controller;
    private FrameLayout scene, frame;
    private Probe candidate, underneath, s1;
    private SplitBoard board;
    private Rect[] rows;
    private final List<String> taps = new ArrayList<>();
    private int swaps;
    private boolean swapImmediately;
    private boolean left;
    private final SplitBoard.Keys keys = new SplitBoard.Keys() {
        @Override public void tap(String label) { taps.add(label); }
        @Override public void swap() {
            swaps++;
            if (swapImmediately) showSide(!left);
        }
    };

    private static final class Probe extends View {
        int downs, ups;
        float upX, upY;
        Probe(Context context) { super(context); }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) downs++;
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                ups++; upX = event.getX(); upY = event.getY();
            }
            return true;
        }
    }

    @Before public void attachOffsetKeyboard() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        Activity a = controller.get();
        scene = new FrameLayout(a);
        frame = new FrameLayout(a);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        frame.setPadding(9, 6, 13, 8);
        scene.addView(frame, lp(421, 248, 7, 9));
        // Neither the direct parent, window, nor a match-parent sibling has S1's width.
        candidate = new Probe(a); underneath = new Probe(a); s1 = new Probe(a);
        frame.addView(candidate, lp(380, 32, 3, 1));
        frame.addView(underneath, lp(317, 171, 23, 48));
        frame.addView(s1, lp(317, 171, 23, 48));
        rows = new Rect[] { new Rect(48, 4, 110, 35), new Rect(51, 40, 115, 74),
                new Rect(17, 84, 77, 119), new Rect(2, 127, 311, 164) };
        a.setContentView(scene);
        controller.windowFocusChanged(true);
        pump(350);
        layoutScene();
    }

    @After public void release() {
        if (board != null) board.remove();
        controller.pause().stop().destroy();
        pump(1);
    }

    private static FrameLayout.LayoutParams lp(int w, int h, int l, int t) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h, Gravity.LEFT | Gravity.TOP);
        p.leftMargin = l; p.topMargin = t;
        return p;
    }

    private void layoutScene() {
        scene.measure(View.MeasureSpec.makeMeasureSpec(450, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(280, View.MeasureSpec.EXACTLY));
        scene.layout(0, 0, 450, 280);
    }

    private FrameLayout showSide(boolean onLeft) {
        left = onLeft;
        board = SplitBoard.show(board, s1, rows, onLeft, keys);
        assertNotNull(board);
        layoutScene();
        assertTrue(board.live());
        FrameLayout pad = (FrameLayout) frame.getChildAt(frame.indexOfChild(s1) + 1);
        assertEquals(12, pad.getChildCount());
        return pad;
    }

    /** Maps through the actual View matrix into its parent's viewport. */
    private static float[] toParent(View child, float x, float y) {
        View p = (View) child.getParent();
        float[] xy = { x, y };
        child.getMatrix().mapPoints(xy);
        xy[0] += child.getLeft() - p.getScrollX();
        xy[1] += child.getTop() - p.getScrollY();
        return xy;
    }

    private static float[] cellCenter(FrameLayout pad, int i) {
        View key = pad.getChildAt(i);
        float[] point = toParent(key, key.getWidth() / 2f, key.getHeight() / 2f);
        return toParent(pad, point[0], point[1]);
    }

    private static void pump(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    private boolean dispatch(long down, int action, float[] point) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point[0], point[1], 0);
        try { return frame.dispatchTouchEvent(e); } finally { e.recycle(); }
    }

    private void touch(float[] point, long hold) {
        long down = SystemClock.uptimeMillis();
        assertTrue(dispatch(down, MotionEvent.ACTION_DOWN, point));
        pump(hold);
        dispatch(down, MotionEvent.ACTION_UP, point); // target might have been detached by a long-dot swap
        pump(32);
    }

    @Test public void bothSidesUseActualMatrixAndRowSamplesEvenWithPinnedPivot() {
        s1.setPivotX(21.75f); s1.setPivotY(6.5f);
        ViewGroup.LayoutParams original = s1.getLayoutParams();
        int l = s1.getLeft(), t = s1.getTop(), r = s1.getRight(), count = frame.getChildCount();
        for (boolean onLeft : new boolean[] {false, true}) {
            FrameLayout pad = showSide(onLeft);
            assertSame(original, s1.getLayoutParams());
            assertEquals(317, s1.getWidth());
            assertEquals(count + 1, frame.getChildCount());
            assertEquals(t, toParent(s1, 0, 0)[1], .01f);
            assertEquals(l, onLeft ? toParent(pad, 0, 0)[0] : toParent(s1, 0, 0)[0], .01f);
            assertEquals(r, onLeft ? toParent(s1, s1.getWidth(), 0)[0] : toParent(pad, pad.getWidth(), 0)[0], .01f);
            assertEquals(onLeft ? toParent(pad, pad.getWidth(), 0)[0] : toParent(pad, 0, 0)[0],
                    onLeft ? toParent(s1, 0, 0)[0] : toParent(s1, s1.getWidth(), 0)[0], .01f);
            for (int row = 0; row < 4; row++) {
                // In this fixture row 0 is the median of the three normal key widths. Bottom row
                // deliberately supplies a near-full-width key: its width is NOT a letter sample.
                Rect letter = rows[row == 3 ? 0 : row];
                float expected = toParent(s1, letter.right, 0)[0] - toParent(s1, letter.left, 0)[0];
                for (int col = 0; col < 3; col++) {
                    View key = pad.getChildAt(3 * row + col);
                    assertEquals(expected, key.getWidth(), .51f);
                    assertEquals(rows[row].height(), key.getHeight());
                    assertEquals(t + rows[row].top, toParent(pad, 0, key.getTop())[1], .01f);
                    assertTrue(key.getLeft() >= 0 && key.getRight() <= pad.getWidth());
                }
            }
            // Do not dispatch directly to S1: FrameLayout must deliver unscaled local coordinates.
            touch(toParent(s1, 109.25f, 56.5f), 9);
            assertEquals(109.25f, s1.upX, .02f);
            assertEquals(56.5f, s1.upY, .02f);
        }
        assertEquals(2, s1.downs); assertEquals(2, s1.ups); assertTrue(taps.isEmpty());
        board.remove(); board.remove();
        assertEquals(count, frame.getChildCount()); assertSame(original, s1.getLayoutParams());
        assertEquals(21.75f, s1.getPivotX(), 0f); assertEquals(6.5f, s1.getPivotY(), 0f);
        assertEquals(1f, s1.getScaleX(), 0f); assertEquals(0f, s1.getTranslationX(), 0f);
        assertTrue(s1.getMatrix().isIdentity());
    }

    @Test public void everyLabelOnceThroughFrameIncludingZeroAndDeleteNeverUnderlyingOrCandidate() {
        for (boolean onLeft : new boolean[] {true, false}) {
            FrameLayout pad = showSide(onLeft);
            taps.clear();
            for (int i = 0; i < 12; ++i) touch(cellCenter(pad, i), 10);
            assertEquals(Arrays.asList("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"), taps);
            // In the real inter-row gap a lower full-S1-sized sibling must never receive DOWN.
            touch(toParent(pad, pad.getWidth() / 2f, rows[0].height() + 1f), 12);
            assertEquals(12, taps.size());
            // Same X as the pad but on the independent candidate sibling, above S1.
            touch(new float[] {cellCenter(pad, 1)[0], candidate.getTop() + 12f}, 12);
        }
        assertEquals(0, swaps); assertEquals(0, s1.downs); assertEquals(0, underneath.downs);
        assertEquals(2, candidate.ups);
    }

    @Test public void longDotSwapsSynchronouslyWithoutInsertingOnReleaseAndCancelDoesNotClick() {
        FrameLayout old = showSide(false);
        long hold = ViewConfiguration.getLongPressTimeout() + ViewConfiguration.getTapTimeout() + 100L;
        touch(cellCenter(old, 9), hold); // callback leaves the same control in place through UP
        assertEquals(1, swaps); assertTrue(taps.isEmpty()); assertSame(frame, old.getParent());
        swapImmediately = true;
        touch(cellCenter(old, 9), hold);
        assertNull(old.getParent());
        assertEquals(2, swaps); assertTrue(taps.isEmpty()); assertTrue(board.live());
        FrameLayout now = (FrameLayout) frame.getChildAt(frame.indexOfChild(s1) + 1);
        assertTrue(toParent(now, 0, 0)[0] < toParent(s1, 0, 0)[0]);
        float[] zero = cellCenter(now, 10);
        long down = SystemClock.uptimeMillis();
        assertTrue(dispatch(down, MotionEvent.ACTION_DOWN, zero));
        dispatch(down, MotionEvent.ACTION_CANCEL, zero); pump(40);
        touch(cellCenter(now, 9), 16);
        assertEquals(Arrays.asList("."), taps); assertEquals(2, swaps);
        assertEquals(0, s1.downs); assertEquals(0, underneath.downs);
    }

    @Test public void failedRefreshReleasesAndDoesNotOverwriteOtherOwnersProperties() {
        showSide(false);
        Rect[] overlapping = rows.clone();
        overlapping[1] = new Rect(2, 30, 48, 72);
        assertNull(SplitBoard.show(board, s1, overlapping, false, keys));
        assertFalse(board.live()); assertTrue(s1.getMatrix().isIdentity());
        assertEquals(3, frame.getChildCount());
        showSide(true);
        s1.setPivotX(19f); s1.setRotation(4f); s1.setTranslationX(37.5f);
        assertFalse(board.live()); board.remove();
        assertEquals(1f, s1.getScaleX(), 0f); assertEquals(37.5f, s1.getTranslationX(), 0f);
        assertEquals(4f, s1.getRotation(), 0f); assertEquals(19f, s1.getPivotX(), 0f);
        assertNull(SplitBoard.show(null, s1, rows, true, keys));
        board = null; s1.setRotation(0f); s1.setTranslationX(0f); showSide(false);
        s1.setScaleX(.82f); board.remove();
        assertEquals(.82f, s1.getScaleX(), 0f); assertEquals(0f, s1.getTranslationX(), 0f);
        board = null; s1.setScaleX(1f); showSide(true);
        s1.setScaleX(1f); // Host takes scale back to identity. This show must not grab it again.
        assertNull(SplitBoard.show(board, s1, rows, false, keys));
        assertTrue(s1.getMatrix().isIdentity()); assertEquals(3, frame.getChildCount());
    }

    @Test public void reuseDetachAndOriginallyAutomaticPivot() {
        FrameLayout pad = showSide(true);
        List<String> newer = new ArrayList<>();
        SplitBoard.Keys newKeys = new SplitBoard.Keys() {
            @Override public void tap(String label) { newer.add(label); }
            @Override public void swap() { fail("unexpected swap"); }
        };
        assertSame(board, SplitBoard.show(board, s1, rows.clone(), true, newKeys));
        touch(cellCenter(pad, 10), 10);
        assertEquals(Arrays.asList("0"), newer); assertTrue(taps.isEmpty());
        frame.removeView(s1);
        pump(20);
        assertFalse(board.live()); assertNull(pad.getParent()); assertTrue(s1.getMatrix().isIdentity());
        pad.getChildAt(9).performClick(); // stale control cannot call old or new adapter
        assertEquals(1, newer.size()); assertTrue(taps.isEmpty());
        frame.addView(s1, lp(277, 171, 17, 48)); layoutScene();
        s1.setScaleX(.5f);
        float[] newOrigin = {0f, 0f}; s1.getMatrix().mapPoints(newOrigin);
        assertEquals(277f / 4f, newOrigin[0], .01f); // implicit pivot follows the new centre
        s1.setScaleX(1f);
    }

    @Test public void hostRelayoutCanMoveOrResizeS1WithoutLosingItsOwnParameters() {
        FrameLayout pad = showSide(true);
        FrameLayout.LayoutParams moved = lp(317, 171, 47, 40);
        s1.setLayoutParams(moved); layoutScene();
        assertTrue(board.live()); assertSame(moved, s1.getLayoutParams());
        assertEquals(s1.getLeft(), toParent(pad, 0, 0)[0], .01f);
        assertEquals(s1.getTop() + rows[0].top, toParent(pad, 0, 0)[1], .01f);
        FrameLayout.LayoutParams resized = lp(290, 171, 8, 42);
        s1.setLayoutParams(resized); layoutScene();
        assertFalse(board.live()); assertTrue(s1.getMatrix().isIdentity());
        assertSame(resized, s1.getLayoutParams()); assertNull(pad.getParent());
    }

    @Test public void rejectsInvisibleClippedInvalidRowsAndNonDirectFrame() {
        frame.setAlpha(0f); assertNull(SplitBoard.show(null, s1, rows, false, keys)); frame.setAlpha(1f);
        frame.setClipBounds(new Rect(0, 0, s1.getRight() - 1, frame.getHeight()));
        assertNull(SplitBoard.show(null, s1, rows, false, keys)); frame.setClipBounds(null);
        Rect[] invalid = rows.clone(); invalid[3] = null;
        assertNull(SplitBoard.show(null, s1, invalid, false, keys));
        invalid[3] = new Rect(0, 130, 200, s1.getHeight() + 1);
        assertNull(SplitBoard.show(null, s1, invalid, false, keys));
        s1.setVisibility(View.INVISIBLE); assertNull(SplitBoard.show(null, s1, rows, false, keys));
        s1.setVisibility(View.VISIBLE); frame.removeView(s1);
        assertNull(SplitBoard.show(null, s1, rows, false, keys));
        LinearLayout intermediate = new LinearLayout(frame.getContext());
        frame.addView(intermediate, lp(317, 171, 23, 48));
        intermediate.addView(s1, new LinearLayout.LayoutParams(317, 171)); layoutScene();
        assertNull(SplitBoard.show(null, s1, rows, false, keys));
        assertTrue(s1.getMatrix().isIdentity()); assertEquals(1, intermediate.getChildCount());
    }
}
