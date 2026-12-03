package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import java.util.List;

/** Checks the rectangles produced by the host; it neither synthesizes nor edits a key rectangle. */
final class NativeNumberBounds {
    private NativeNumberBounds() {}

    /** Values are snapshots in window coordinates, in native row-major order. */
    record Key(String id, Rect draw, Rect hit, float bottomShadow) {
        Key(String id, Rect draw, Rect hit) { this(id, draw, hit, 0f); }
    }

    /**
     * Only the measured side panel may be replaced. In addition to view clipping, verify every
     * native hit and paint rectangle, since the S4 canvas and hit test use separate model fields.
     * Protected regions are the live S1 key hit regions and any other host controls in that window.
     */
    static boolean fits(Rect side, Rect surface, List<Rect> protectedRegions, List<Key> nativeKeys, int minHit) {
        if (!valid(side) || !valid(surface) || !side.contains(surface) || minHit <= 0
                || protectedRegions == null || protectedRegions.isEmpty() || nativeKeys == null
                || nativeKeys.size() != 12) return false;
        for (Rect original : protectedRegions) {
            if (!valid(original) || Rect.intersects(surface, original)) return false;
        }
        int i = 0, precedingBottom = surface.top;
        for (List<String> row : NativeNumberRows.ids()) {
            int left = surface.left, rowBottom = surface.top;
            for (String id : row) {
                Key key = nativeKeys.get(i++);
                if (key == null || !id.equals(key.id()) || !valid(key.draw()) || !valid(key.hit())) return false;
                Rect hit = key.hit(), draw = key.draw();
                if (!surface.contains(hit) || !hit.contains(draw) || hit.left < left || draw.top < precedingBottom
                        || (long) precedingBottom - hit.top > Math.ceil(key.bottomShadow())
                        || (long) hit.right - hit.left < minHit || (long) hit.bottom - hit.top < minHit
                        || !Float.isFinite(key.bottomShadow()) || key.bottomShadow() < 0f
                        || (double) draw.bottom + Math.ceil(key.bottomShadow()) > surface.bottom) return false;
                left = hit.right;
                rowBottom = Math.max(rowBottom, hit.bottom);
            }
            precedingBottom = rowBottom;
        }
        return true;
    }

    /** Measured, translation-only placement. Never reduce native key or font size to fit. */
    record Placement(Rect clip, int sourceX, int sourceY) {}

    static Placement place(Rect side, int sourceWidth, int sourceHeight,
                           List<Rect> protectedRegions, List<Key> localKeys, int minHit) {
        if (!valid(side) || sourceWidth <= 0 || sourceHeight <= 0 || localKeys == null || localKeys.size() != 12)
            return null;
        Rect full = new Rect(0, 0, sourceWidth, sourceHeight), extent = new Rect();
        for (Key key : localKeys) {
            if (key == null || !valid(key.draw()) || !valid(key.hit()) || !Float.isFinite(key.bottomShadow())
                    || key.bottomShadow() < 0f || !full.contains(key.hit()) || !key.hit().contains(key.draw())) return null;
            double bottom = key.draw().bottom + Math.ceil(key.bottomShadow());
            if (bottom > sourceHeight) return null;
            extent.union(key.hit());
            extent.union(key.draw().left, key.draw().top, key.draw().right, (int) bottom);
        }
        long freeX = (long) side.right - side.left - extent.width();
        long freeY = (long) side.bottom - side.top - extent.height();
        if (freeX < 0 || freeY < 0) return null;
        try {
            int x = Math.toIntExact(side.left + freeX / 2 - extent.left);
            int y = Math.toIntExact(side.top + freeY / 2 - extent.top);
            Rect clip = moved(extent, x, y);
            var placed = new java.util.ArrayList<Key>(12);
            for (Key key : localKeys) placed.add(new Key(key.id(), moved(key.draw(), x, y), moved(key.hit(), x, y), key.bottomShadow()));
            return fits(side, clip, protectedRegions, placed, minHit) ? new Placement(clip, x, y) : null;
        } catch (ArithmeticException badSpace) {
            return null;
        }
    }

    private static Rect moved(Rect r, int x, int y) {
        return new Rect(Math.addExact(r.left, x), Math.addExact(r.top, y),
                Math.addExact(r.right, x), Math.addExact(r.bottom, y));
    }

    private static boolean valid(Rect r) { return r != null && !r.isEmpty(); }
}
