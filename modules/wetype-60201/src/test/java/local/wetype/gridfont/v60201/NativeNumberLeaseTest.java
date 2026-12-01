package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeNumberLeaseTest {
    private static final class Window implements AutoCloseable {
        final ActivityController<Activity> ctrl = Robolectric.buildActivity(Activity.class).setup();
        final Activity activity = ctrl.get();
        final FrameLayout slot = new FrameLayout(activity);
        final View original = new ImeAlternativeWordsPanel(activity);
        final View nativeView = new FrameLayout(activity);
        final Rect side;
        boolean eligible = true;
        boolean layoutAccepted = true;
        Window() {
            activity.setContentView(slot);
            var p = new FrameLayout.LayoutParams(225, 240, Gravity.LEFT | Gravity.TOP);
            p.leftMargin = 420;
            p.topMargin = 50;
            slot.addView(original, p);
            ctrl.windowFocusChanged(true);
            layout();
            side = bounds(original);
        }
        void layout() {
            shadowOf(Looper.getMainLooper()).idleFor(48, TimeUnit.MILLISECONDS);
            View decor = activity.getWindow().getDecorView();
            decor.measure(exact(960), exact(720));
            decor.layout(0, 0, 960, 720);
        }
        NativeNumberLease stage() {
            Rect box = new Rect(side);
            box.inset(15, 15);
            var p = new NativeNumberBounds.Placement(box, box.left - 10, box.top);
            var prepared = new NativeNumberProbe.Prepared((FrameLayout)nativeView, p, 606, 232);
            return NativeNumberLease.stage(slot, prepared, (own, hidden) -> {
                if (!eligible || original.getParent() != slot) return null;
                Rect rect = bounds(slot);
                return new NativeNumberHostRegion.Figure(original, side, List.of(new Rect(1, 10, 400, 300)),
                        rect.left, rect.top, 606, 232);
            }, (clip, figure) -> layoutAccepted && bounds(clip).equals(box) && nativeView.getParent() == clip, null);
        }
        @Override public void close() { ctrl.close(); }
    }

    @Test public void pendingFrameLeavesStockVisibleAndFailedRevalidationRestoresIt() {
        try (var w = new Window()) {
            var lease = w.stage();
            assertNotNull(lease);
            assertFalse(lease.publish());
            assertEquals(View.VISIBLE, w.original.getVisibility());
            w.layout();
            assertTrue(lease.publish());
            assertTrue(lease.live());
            assertEquals(View.INVISIBLE, w.original.getVisibility());
            w.eligible = false;
            assertFalse(lease.live());
            assertEquals(View.VISIBLE, w.original.getVisibility());
            w.layout();
            assertEquals(1, w.slot.getChildCount());
        }
    }

    @Test public void unknownLayoutAndHostGoneAreNeverPublishedOrResurrected() {
        try (var w = new Window()) {
            var lease = w.stage();
            assertNotNull(lease);
            w.layout();
            w.layoutAccepted = false;
            assertFalse(lease.publish());
            assertEquals(View.VISIBLE, w.original.getVisibility());
        }
        try (var w = new Window()) {
            var lease = w.stage();
            assertNotNull(lease);
            w.layout();
            assertTrue(lease.publish());
            w.original.setVisibility(View.GONE);
            assertFalse(lease.live());
            assertEquals(View.GONE, w.original.getVisibility());
        }
    }

    @Test public void ownPublicationAndRemovalDoNotStartAnIdleHostTransition() {
        try (var w = new Window()) {
            var transition = new LayoutTransition();
            w.slot.setLayoutTransition(transition);
            assertFalse(transition.isRunning());
            var lease = w.stage();
            assertNotNull(lease);
            w.layout();
            assertTrue(lease.publish());
            assertFalse(transition.isRunning());
            assertSame(transition, w.slot.getLayoutTransition());
            assertTrue(transition.isTransitionTypeEnabled(LayoutTransition.APPEARING));
            assertTrue(transition.isTransitionTypeEnabled(LayoutTransition.DISAPPEARING));
            assertTrue(transition.isTransitionTypeEnabled(LayoutTransition.CHANGE_APPEARING));
            assertTrue(transition.isTransitionTypeEnabled(LayoutTransition.CHANGE_DISAPPEARING));
            lease.close();
            w.layout();
            assertEquals(View.VISIBLE, w.original.getVisibility());
            assertEquals(1, w.slot.getChildCount());
            assertFalse(transition.isRunning());
        }
    }

    private static Rect bounds(View v) {
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }
    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
}
