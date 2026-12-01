package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;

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

    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
}
