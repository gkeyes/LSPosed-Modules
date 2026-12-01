package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NativeNumberBoundsTest {
    private static final Rect SIDE = new Rect(420, 100, 640, 340);
    private static final Rect NUMBER_SURFACE = new Rect(432, 118, 624, 318);
    private static final List<Rect> PROTECTED = List.of(new Rect(12, 118, 402, 318), new Rect(12, 52, 640, 114));

    private static List<NativeNumberBounds.Key> keys() {
        List<NativeNumberBounds.Key> result = new ArrayList<>();
        var rows = NativeNumberRows.ids();
        for (int i = 0; i < rows.size(); i++) {
            for (int j = 0; j < rows.get(i).size(); j++) {
                int x = 432 + j * 64, y = 118 + i * 50;
                result.add(new NativeNumberBounds.Key(rows.get(i).get(j),
                        new Rect(x + 4, y + 4, x + 59, y + 45), new Rect(x, y, x + 64, y + 50)));
            }
        }
        return result;
    }

    @Test public void nativePaintCanBeInsetAndAdjacentNativeHitAreasCanShareAnEdge() {
        assertTrue(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys(), 32));
    }

    @Test public void paintedKeysCannotHideWrongTouchGeometry() {
        var keys = keys();
        var old = keys.get(2);
        // 3 is still drawn at the right place, but one pixel of its hit region exits the surface.
        keys.set(2, new NativeNumberBounds.Key(old.id(), old.draw(), new Rect(560, 118, 625, 168)));
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
        keys.set(2, new NativeNumberBounds.Key(old.id(), old.draw(), new Rect(559, 118, 624, 168)));
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
        keys.set(2, new NativeNumberBounds.Key(old.id(), old.draw(), new Rect(562, 118, 624, 134)));
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
    }

    @Test public void stockThirdColumnAndCandidatesRemainReservedEvenWhenCustomKeysAreInset() {
        var extra = new ArrayList<>(PROTECTED);
        extra.add(new Rect(392, 119, 433, 160));
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, extra, keys(), 32));
        assertFalse(NativeNumberBounds.fits(SIDE, new Rect(432, 113, 624, 318), PROTECTED, keys(), 32));
        assertFalse(NativeNumberBounds.fits(SIDE, new Rect(410, 118, 624, 318), PROTECTED, keys(), 32));
    }

    @Test public void nativeShadowMayExtendBeyondItsHitButMustRemainInTheSurface() {
        var keys = keys();
        var last = keys.get(11);
        Rect hit = new Rect(last.hit());
        hit.bottom--;
        keys.set(11, new NativeNumberBounds.Key(last.id(), last.draw(), hit, 5f));
        assertTrue(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
        keys.set(11, new NativeNumberBounds.Key(last.id(), last.draw(), hit, 5.1f));
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
    }

    @Test public void stockPixelsAreTranslatedWithoutMirroringOrScaling() {
        var pos = NativeNumberBounds.place(SIDE, 700, 500, PROTECTED, keys(), 32);
        org.junit.Assert.assertNotNull(pos);
        org.junit.Assert.assertEquals(new Rect(434, 120, 626, 320), pos.clip());
        org.junit.Assert.assertEquals(2, pos.sourceX());
        org.junit.Assert.assertEquals(2, pos.sourceY());
        // Peak touch extents need 192x200. Do not compress three columns to fit 191 px.
        org.junit.Assert.assertNull(NativeNumberBounds.place(new Rect(420, 100, 611, 340),
                700, 500, PROTECTED, keys(), 32));
    }

    @Test public void missingOrReorderedNativeControlFailsClosed() {
        var keys = keys();
        keys.remove(11);
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
        keys = keys();
        java.util.Collections.swap(keys, 10, 11);
        assertFalse(NativeNumberBounds.fits(SIDE, NUMBER_SURFACE, PROTECTED, keys, 32));
    }
}
