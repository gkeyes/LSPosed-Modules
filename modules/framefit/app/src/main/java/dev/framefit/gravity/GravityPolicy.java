package dev.framefit.gravity;

/** Pure geometry policy. Values 3/5 are physical LEFT/RIGHT, not RTL start/end. */
final class GravityPolicy {
    static final int STOCK = 0, LEFT = 3, RIGHT = 5;
    private GravityPolicy() {}

    static int fromPreference(String value) {
        if ("left".equals(value)) return LEFT;
        if ("right".equals(value)) return RIGHT;
        return STOCK;
    }

    static int withRoom(int oldGravity, int side, int logicalWidth, int parentWidth, float scale) {
        if ((side != LEFT && side != RIGHT) || logicalWidth <= 0 || parentWidth <= 0
                || !(scale > 0f) || !Float.isFinite(scale)) return oldGravity;
        // MIUI multiplies in float, then adds 0.5 in double. The fake-screen Rect's
        // logical width need not equal the number of pixels it occupies on screen.
        int drawnWidth = (int) ((double) (logicalWidth * scale) + 0.5d);
        if (drawnWidth <= 0 || drawnWidth >= parentWidth) return oldGravity;
        return (oldGravity & ~7) | side;
    }
}
