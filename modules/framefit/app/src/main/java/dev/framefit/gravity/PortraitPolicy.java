package dev.framefit.gravity;

/**
 * Admission for the portrait frame whose parent orientation is undefined. Pure: no Android and
 * no package identity.
 *
 * <p>A layout can be physically portrait while the parent's orientation field is
 * {@link #ORIENTATION_UNDEFINED} (0). The ROM still computes its narrow compat frame - with its
 * own centre gravity - in that case, so 2.0 accepts it when BOTH the screen in use and the parent
 * frame are really portrait and the display is not rotating. It never changes an orientation
 * request and never forces a landscape or square area.
 */
final class PortraitPolicy {
    static final int ORIENTATION_UNDEFINED = 0, PORTRAIT = 1, LANDSCAPE = 2;

    private PortraitPolicy() {}

    /**
     * The plain portrait case is unchanged. The extra branch adds only the undefined-parent
     * case, after the caller proved that both configurations refer to the same default display.
     */
    static boolean isLegacy(int orientation) { return orientation == PORTRAIT; }
    static boolean mayTryExtra(boolean enabled,int orientation) { return enabled && orientation==ORIENTATION_UNDEFINED; }

    static boolean extra(boolean enabled,int parentOrientation,int parentWidth,int parentHeight,
                         int displayWidth,int displayHeight,boolean rotating) {
        return mayTryExtra(enabled,parentOrientation) && !rotating
                && parentWidth>0 && parentHeight>parentWidth
                && orientationOf(displayWidth,displayHeight)==PORTRAIT;
    }

    static int orientationOf(int width, int height) {
        if (width <= 0 || height <= 0 || width == height) return ORIENTATION_UNDEFINED;
        return height > width ? PORTRAIT : LANDSCAPE;
    }
}
