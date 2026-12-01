package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NativeNumberClipTest {
    @Test public void previewMeasuresOneOriginalScaleChildAndNeverDelegatesATouch() {
        var child = new FrameLayout(RuntimeEnvironment.getApplication());
        child.setClickable(true);
        int[] touches = {0};
        child.setOnTouchListener((v, event) -> { touches[0]++; return true; });
        var placement = new NativeNumberBounds.Placement(new Rect(400, 120, 592, 320), 370, 100);
        var clip = new NativeNumberClip(new NativeNumberProbe.Prepared(child, placement, 860, 280));
        clip.measure(exact(192), exact(200));
        clip.layout(0, 0, 192, 200);
        assertSame(child, clip.getChildAt(0));
        assertEquals(192, clip.getWidth());
        assertEquals(200, clip.getHeight());
        assertEquals(860, child.getWidth());
        assertEquals(280, child.getHeight());
        assertEquals(-30, child.getLeft());
        assertEquals(-20, child.getTop());
        assertEquals(1f, child.getScaleX(), 0f);
        assertEquals(1f, child.getScaleY(), 0f);
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100, 100, 0);
        try { assertFalse(clip.dispatchTouchEvent(down)); }
        finally { down.recycle(); }
        assertEquals(0, touches[0]);
    }

    @Test public void aValidGestureUsesAndroidChildCoordinatesAndDoesNotFilterNativeSlideOut() {
        TouchFixture f = new TouchFixture();
        assertFalse(f.send(MotionEvent.ACTION_DOWN, 2));
        assertTrue(f.send(MotionEvent.ACTION_DOWN, 40));
        assertTrue(f.send(MotionEvent.ACTION_MOVE, 208));
        assertTrue(f.send(MotionEvent.ACTION_UP, 208));
        assertEquals(List.of(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP), f.actions);
        assertEquals(List.of(70f, 238f, 238f), f.localX);
    }

    @Test public void lostOwnershipCancelsOnlyOnceAndNeverDeliversStaleUp() {
        TouchFixture f = new TouchFixture();
        assertTrue(f.send(MotionEvent.ACTION_DOWN, 40));
        f.live = false;
        assertTrue(f.send(MotionEvent.ACTION_UP, 40));
        assertFalse(f.send(MotionEvent.ACTION_UP, 40));
        assertEquals(List.of(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), f.actions);
    }

    @Test public void hidingAnOwnedClipCancelsBeforeAnyMoreTouches() {
        TouchFixture f = new TouchFixture();
        assertTrue(f.send(MotionEvent.ACTION_DOWN, 40));
        f.clip.setShownForLease(false);
        assertTrue(f.send(MotionEvent.ACTION_CANCEL, 40));
        assertFalse(f.send(MotionEvent.ACTION_CANCEL, 40));
        assertFalse(f.send(MotionEvent.ACTION_DOWN, 40));
        assertEquals(List.of(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), f.actions);
    }

    private static final class TouchFixture implements NativeNumberClip.TouchOwner {
        final List<Integer> actions = new ArrayList<>();
        final List<Float> localX = new ArrayList<>();
        final NativeNumberClip clip;
        boolean live = true;
        TouchFixture() {
            var child = new FrameLayout(RuntimeEnvironment.getApplication());
            child.setOnTouchListener((view, motion) -> {
                actions.add(motion.getActionMasked());
                localX.add(motion.getX());
                return true;
            });
            var placement = new NativeNumberBounds.Placement(new Rect(400, 120, 592, 320), 370, 100);
            clip = new NativeNumberClip(new NativeNumberProbe.Prepared(child, placement, 860, 280));
            clip.setTouchOwner(this);
            clip.measure(exact(192), exact(200));
            clip.layout(0, 0, 192, 200);
        }
        @Override public boolean live() { return live; }
        @Override public boolean startsOnNativeKey(float x, float y) { return x >= 20 && x < 160; }
        @Override public void revoke() { live = false; clip.setShownForLease(false); }
        boolean send(int action, float x) {
            MotionEvent event = MotionEvent.obtain(100, 120, action, x, 100, 0);
            try { return clip.dispatchTouchEvent(event); }
            finally { event.recycle(); }
        }
    }

    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
}
