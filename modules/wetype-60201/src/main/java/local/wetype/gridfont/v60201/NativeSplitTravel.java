package local.wetype.gridfont.v60201;

/** Horizontal, fixed-width travel in the native split editor's content coordinates. */
final class NativeSplitTravel {
    private NativeSplitTravel() {}

    record Position(int start, int end, int gap, int traveled) {}

    /**
     * Widths and margins are live values at gesture DOWN, not the screen width or key-cap bounds.
     * minStart/minEnd are measured content insets, if any. Does not support an inward request:
     * that gesture still belongs to the host. Null means there is no trustworthy split geometry.
     * Keeping width invariant means each pixel of outward travel consumes one pixel of BOTH
     * outside margins and adds exactly two to the space between the native panel bounds.
     */
    static Position outward(int contentWidth, int leftWidth, int rightWidth,
                            int start, int end, int initialGap, int minStart, int minEnd,
                            int requestedPixels) {
        if (contentWidth <= 0 || leftWidth <= 0 || rightWidth <= 0 || initialGap <= 0
                || minStart < 0 || minEnd < 0 || start < minStart || end < minEnd
                || requestedPixels < 0) return null;
        long occupied = (long) start + leftWidth + initialGap + rightWidth + end;
        if (occupied != contentWidth) return null; // reject mixed coordinate spaces, including rounding drift
        int step = Math.min(requestedPixels, Math.min(start - minStart, end - minEnd));
        // The invariant above bounds the gap by contentWidth even at a very large request.
        return new Position(start - step, end - step, (int) (initialGap + 2L * step), step);
    }
}
