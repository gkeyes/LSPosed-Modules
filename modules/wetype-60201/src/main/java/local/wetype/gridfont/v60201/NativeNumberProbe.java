package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.util.List;

/** Measures a detached real S4 without displaying, activating, or forwarding touches to it. */
final class NativeNumberProbe implements NativeNumberAccess {
    private final NativeNumberInflation factory;
    private final NativeNumberLiveKeys keys;
    private Scene60201.State rejectedMeasure;
    private boolean geometryReported;
    private Rect reportedFive;

    @Override public Scene60201.State rejectedMeasureReason() { return rejectedMeasure; }

    private Prepared reject(Scene60201.State reason) {
        rejectedMeasure = reason;
        return null;
    }

    record Prepared(ViewGroup nativeView, NativeNumberBounds.Placement placement,
                    int canvasWidth, int canvasHeight) {}

    NativeNumberProbe(NativeNumberInflation factory, NativeNumberLiveKeys keys) {
        this.factory = factory;
        this.keys = keys;
    }

    static NativeNumberProbe connect(Module60201 module, ClassLoader loader) {
        try {
            String prefix = Module60201.H + "keyboard.selfdraw.";
            NativeNumberLiveKeys keys = new NativeNumberLiveKeys(
                    Class.forName(prefix + "S4NumberKeyboard", false, loader),
                    Class.forName(prefix + "o", false, loader), Class.forName(prefix + "j", false, loader));
            NativeNumberInflation factory = NativeNumberInflation.connect(module, loader);
            return factory == null ? null : new NativeNumberProbe(factory, keys);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    @Override public List<Rect> protectedStock(View stock, Class<?> exactStockType) {
        if (stock == null || !stock.isAttachedToWindow()) return null;
        try {
            int[] location = new int[2];
            stock.getLocationInWindow(location);
            return keys.protectedKeys(stock, exactStockType, location[0], location[1]);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    /**
     * Use stock keyboard dimensions for native measurement. Only the resulting compact region
     * can be placed into the side. Applies no scale to a key, to the canvas, or to its font.
     */
    @Override public Prepared measure(ViewGroup containingSlot, int stockWidth, int stockHeight, Rect sideInWindow,
                     List<Rect> protectedRegions, int minHit) {
        rejectedMeasure = null;
        Scene60201.State step = Scene60201.State.S4_LAYOUT_REJECTED;
        if (Looper.myLooper() != Looper.getMainLooper() || containingSlot == null
                || !containingSlot.isAttachedToWindow() || stockWidth <= 0 || stockHeight <= 0
                || stockWidth >= (1 << 24) || stockHeight >= (1 << 24)
                || sideInWindow == null || sideInWindow.isEmpty()) return reject(step);
        try {
            step = Scene60201.State.S4_INFLATION_REJECTED;
            View view = factory.createDetached(containingSlot.getContext(), containingSlot);
            if (!(view instanceof ViewGroup s4) || s4.isAttachedToWindow() || s4.getParent() != null) return reject(step);
            step = Scene60201.State.S4_LAYOUT_REJECTED;
            // Native XML may construct support views for the full 123 screen. Leave those owned
            // children available for native lookups but never display or hit any of them.
            if (!knownSupportViews(s4)) return reject(step);
            hideSupportViews(s4);
            s4.measure(exact(stockWidth), exact(stockHeight));
            if (s4.getMeasuredWidth() != stockWidth || s4.getMeasuredHeight() != stockHeight) return reject(step);
            s4.layout(0, 0, stockWidth, stockHeight);
            if (!factory.valid(s4) || s4.getWidth() != stockWidth || s4.getHeight() != stockHeight
                    || s4.getParent() != null || !s4.getMatrix().isIdentity() || !supportViewsHidden(s4)) return reject(step);
            step = Scene60201.State.S4_KEY_MAP_REJECTED;
            var nativeKeys = keys.snapshot(s4, 0, 0);
            if (nativeKeys == null) return reject(step);
            step = Scene60201.State.S4_PLACEMENT_REJECTED;
            var where = NativeNumberBounds.place(sideInWindow, stockWidth, stockHeight,
                    protectedRegions, nativeKeys, minHit);
            if (where == null && !geometryReported && "userdebug".equals(android.os.Build.TYPE)) {
                geometryReported = true;
                android.util.Log.i("WeType60201", "S4 native geometry canvas=" + stockWidth + "x" + stockHeight
                        + " side=" + sideInWindow + " min=" + minHit + " keys=" + nativeKeys);
                android.util.Log.i("WeType60201", "S1 reserved geometry=" + protectedRegions);
            }
            return where == null ? reject(step) : new Prepared(s4, where, stockWidth, stockHeight);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return reject(step);
        }
    }

    /** Recheck after the host's actual layout pass; an attach or theme update can move native keys. */
    @Override public boolean stillFits(Prepared prepared, NativeNumberClip clip, Rect liveSideInWindow,
                      List<Rect> protectedRegions, int minHit) {
        if (prepared == null || clip == null || Looper.myLooper() != Looper.getMainLooper()) return false;
        ViewGroup s4 = prepared.nativeView();
        if (!factory.valid(s4) || s4.getParent() != clip || clip.getChildCount() != 1
                || !s4.isAttachedToWindow() || !clip.isAttachedToWindow() || !clip.isShown()
                || !s4.getMatrix().isIdentity() || s4.getScrollX() != 0 || s4.getScrollY() != 0
                || s4.getWidth() != prepared.canvasWidth() || s4.getHeight() != prepared.canvasHeight()
                || !knownSupportViews(s4) || !supportViewsHidden(s4)) return false;
        try {
            int[] location = new int[2];
            clip.getLocationInWindow(location);
            Rect windowClip = new Rect(location[0], location[1],
                    Math.addExact(location[0], clip.getWidth()), Math.addExact(location[1], clip.getHeight()));
            if (!windowClip.equals(prepared.placement().clip())) return false;
            Rect visible = new Rect();
            if (!clip.getLocalVisibleRect(visible) || !visible.contains(0, 0, clip.getWidth(), clip.getHeight())) return false;
            s4.getLocationInWindow(location);
            if (location[0] != prepared.placement().sourceX() || location[1] != prepared.placement().sourceY())
                return false;
            var liveKeys = keys.snapshot(s4, location[0], location[1]);
            boolean fits = NativeNumberBounds.fits(liveSideInWindow, windowClip, protectedRegions, liveKeys, minHit);
            if (fits && "userdebug".equals(android.os.Build.TYPE)) {
                Rect five = new Rect(liveKeys.get(4).draw());
                int[] screen = new int[2];
                s4.getLocationOnScreen(screen);
                five.offset(screen[0] - location[0], screen[1] - location[1]);
                if (!five.equals(reportedFive)) {
                    reportedFive = five;
                    android.util.Log.i("WeType60201", "S4_TEST_KEY5 " + five.centerX() + " " + five.centerY());
                }
            }
            return fits;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    @Override public boolean startsOnNativeKey(Prepared prepared, NativeNumberClip clip, float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0
                || x >= clip.getWidth() || y >= clip.getHeight()) return false;
        try {
            var placement = prepared.placement();
            int wx = Math.addExact(placement.clip().left, (int) x);
            int wy = Math.addExact(placement.clip().top, (int) y);
            var current = keys.snapshot(prepared.nativeView(), placement.sourceX(), placement.sourceY());
            if (current != null) for (var key : current) if (key.hit().contains(wx, wy)) return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { }
        return false;
    }

    // Verified XML: stock ex.xml owns a symbol strip; wide ey.xml owns the same strip
    // and an empty local FrameLayout. Never hide a shared panel or an unknown child.
    private static boolean knownSupportViews(ViewGroup s4) {
        boolean hasSymbols = false, hasPanel = false;
        for (int i = 0; i < s4.getChildCount(); i++) {
            View child = s4.getChildAt(i);
            if (!hasSymbols && child.getId() == 0x7f090498
                    && child.getClass().getName().equals(Module60201.H + "oldsymbol.ImeSboAndSybKeysScrollView")) {
                hasSymbols = true;
            } else if (!hasPanel && child.getId() == 0x7f0903c3 && child.getClass() == FrameLayout.class
                    && ((FrameLayout) child).getChildCount() == 0) {
                hasPanel = true;
            } else return false;
        }
        return hasSymbols;
    }

    static boolean supportViewsHidden(ViewGroup s4) {
        for (int i = 0; i < s4.getChildCount(); i++) if (s4.getChildAt(i).getVisibility() != View.GONE) return false;
        return true;
    }

    private static void hideSupportViews(ViewGroup s4) {
        for (int i = 0; i < s4.getChildCount(); i++) s4.getChildAt(i).setVisibility(View.GONE);
    }

    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }
}
