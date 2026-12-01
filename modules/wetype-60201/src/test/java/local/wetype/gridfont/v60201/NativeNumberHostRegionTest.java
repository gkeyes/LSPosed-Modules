package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeNumberHostRegionTest {
    @Test public void reservesTheLivePanelAndTopAndRejectsAmbiguousOrTransformedSlots() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            Activity context = activity.get();
            var root = new FrameLayout(context);
            var keyboard = new FrameLayout(context);
            var slot = new FrameLayout(context);
            slot.setId(0x7f0903c3);
            var candidateBar = new View(context);
            candidateBar.setId(0x7f0900e7);
            var side = new ImeAlternativeWordsPanel(context);
            context.setContentView(root);
            layoutAt(root, candidateBar, 600, 40, 0, 0);
            layoutAt(root, keyboard, 600, 280, 0, 40);
            layoutAt(keyboard, slot, 600, 280, 0, 0);
            layoutAt(slot, side, 195, 225, 392, 12);
            activity.windowFocusChanged(true);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(48, java.util.concurrent.TimeUnit.MILLISECONDS);
            View decor = context.getWindow().getDecorView();
            decor.measure(exact(800), exact(640));
            decor.layout(0, 0, 800, 640);
            var stock = List.of(new Rect(0, 50, 370, 300));
            var figure = NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock);
            assertNotNull(figure);
            assertEquals(side, figure.original());
            assertEquals(rect(side), figure.side());
            assertTrue(figure.protectedRegions().contains(rect(candidateBar)));
            assertTrue(figure.protectedRegions().contains(stock.get(0)));
            var transition = new LayoutTransition() {
                boolean running;
                @Override public boolean isRunning() { return running; }
            };
            keyboard.setLayoutTransition(transition);
            assertNotNull("a configured but idle transition must not kill the side", NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock));
            transition.running = true;
            assertNull("a running transition still blocks capture", NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock));
            transition.running = false;
            assertNotNull("the identical geometry is accepted after the transition", NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock));
            keyboard.setLayoutTransition(null);
            assertNull(NativeNumberHostRegion.capture(root, keyboard, slot, null, true, stock));
            side.setVisibility(View.INVISIBLE);
            assertNotNull(NativeNumberHostRegion.capture(root, keyboard, slot, null, true, stock));
            side.setVisibility(View.VISIBLE);
            slot.setScaleX(.8f);
            assertNull(NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock));
            slot.setScaleX(1f);
            layoutAt(slot, new ImeAlternativeWordsPanel(context), 100, 100, 0, 0);
            assertNull(NativeNumberHostRegion.capture(root, keyboard, slot, null, false, stock));
        }
    }

    private static void layoutAt(FrameLayout parent, View child, int w, int h, int x, int y) {
        var p = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.LEFT);
        p.leftMargin = x;
        p.topMargin = y;
        parent.addView(child, p);
    }

    private static Rect rect(View v) {
        int[] location = new int[2];
        v.getLocationInWindow(location);
        return new Rect(location[0], location[1], location[0] + v.getWidth(), location[1] + v.getHeight());
    }

    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
}
