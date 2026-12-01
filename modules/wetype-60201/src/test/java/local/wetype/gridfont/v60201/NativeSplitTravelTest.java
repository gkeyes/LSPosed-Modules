package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class NativeSplitTravelTest {
    @Test public void eachHalfMovesWithoutResizingAndTheActualGapGrowsByTwiceTheDelta() {
        int width = 1000, left = 380, right = 400;
        var next = NativeSplitTravel.outward(width, left, right, 40, 60, 120, 0, 0, 28);
        assertEquals(new NativeSplitTravel.Position(12, 32, 176, 28), next);
        assertEquals(width, next.start() + left + next.gap() + right + next.end());
    }

    @Test public void nearerPhysicalInsetLimitsBothHalvesAndPreservesAsymmetry() {
        assertEquals(new NativeSplitTravel.Position(16, 36, 168, 24),
                NativeSplitTravel.outward(1000, 380, 400, 40, 60, 120, 16, 2, Integer.MAX_VALUE));
        assertEquals(new NativeSplitTravel.Position(16, 36, 168, 0),
                NativeSplitTravel.outward(1000, 380, 400, 16, 36, 168, 16, 2, 28));
    }

    @Test public void mismatchedGeometryOverlapsAndInwardDragDoNotBecomeOutwardMotion() {
        assertNull(NativeSplitTravel.outward(1001, 380, 400, 40, 60, 120, 0, 0, 28));
        assertNull(NativeSplitTravel.outward(1000, 380, 400, 40, 190, -10, 0, 0, 28));
        assertNull(NativeSplitTravel.outward(1000, 380, 400, 40, 60, 120, 42, 0, 28));
        assertNull(NativeSplitTravel.outward(1000, 380, 400, 40, 60, 120, 0, 0, -28));
        assertNull(NativeSplitTravel.outward(Integer.MAX_VALUE, Integer.MAX_VALUE, 1,
                Integer.MAX_VALUE, 0, 1, 0, 0, Integer.MAX_VALUE));
    }
}
