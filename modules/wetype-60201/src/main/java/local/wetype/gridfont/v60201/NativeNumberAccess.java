package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import java.util.List;

/** The version-bound host adapter; the scene itself owns timing and the actual view lease. */
interface NativeNumberAccess {
    List<Rect> protectedStock(View stock, Class<?> exactStockType);
    NativeNumberProbe.Prepared measure(ViewGroup containingSlot, int stockWidth, int stockHeight,
                                       Rect sideInWindow, List<Rect> protectedRegions, int minHit);
    default Scene60201.State rejectedMeasureReason() { return null; }
    boolean stillFits(NativeNumberProbe.Prepared prepared, NativeNumberClip clip, Rect liveSideInWindow,
                      List<Rect> protectedRegions, int minHit);
    boolean startsOnNativeKey(NativeNumberProbe.Prepared prepared, NativeNumberClip clip, float x, float y);
}
