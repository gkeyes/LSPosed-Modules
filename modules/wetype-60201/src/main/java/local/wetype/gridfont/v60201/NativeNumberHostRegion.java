package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;

/** Measures the current host side, never reserves a region based on screen width alone. */
final class NativeNumberHostRegion {
    private static final int SLOT = 0x7f0903c3, TOP = 0x7f0900e7;
    private static final String PANEL = Module60201.H + "alternativet9.ImeAlternativeWordsPanel";

    record Figure(View original, Rect side, List<Rect> protectedRegions, int slotX, int slotY,
                  int stockWidth, int stockHeight) {}

    static View original(FrameLayout slot) {
        if (slot == null) return null;
        View original = null;
        for (int i = 0; i < slot.getChildCount(); i++) {
            View child = slot.getChildAt(i);
            if (!PANEL.equals(child.getClass().getName())) continue;
            if (original != null) return null;
            original = child;
        }
        return original;
    }

    static Figure capture(ViewGroup root, View keyboard, FrameLayout slot, View ownClip, boolean hidden,
                          List<Rect> stockRegions) {
        if (!(keyboard instanceof ViewGroup k) || root == k || slot == null || slot.getClass() != FrameLayout.class
                || slot.getId() != SLOT || slot.getParent() != k || !Scene60201.inside(k, root)
                || animationInFlight(slot) || stockRegions == null || stockRegions.isEmpty()) return null;
        View original = original(slot);
        if (original == null || original.getVisibility() != (hidden ? View.INVISIBLE : View.VISIBLE)
                || original.getParent() != slot || !stable(original) || original.getAlpha() <= 0f) return null;
        for (int i = 0; i < k.getChildCount(); i++) {
            View child = k.getChildAt(i);
            if (child != slot && child.getId() == SLOT) return null;
        }
        Object token = root.getWindowToken();
        if (token == null || original.getWindowToken() != token) return null;
        try {
            Rect side = bounds(original);
            if (side == null) return null;
            Rect local = new Rect();
            if (!slot.getLocalVisibleRect(local)) return null;
            int[] sl = location(slot);
            if (!inWindow(local, sl).contains(side)) return null;
            ArrayList<Rect> reserved = new ArrayList<>(stockRegions.size() + 4);
            for (Rect r : stockRegions) {
                if (r == null || r.isEmpty()) return null;
                reserved.add(new Rect(r));
            }
            if (!siblingBounds(slot, original, ownClip, null, token, reserved)) return null;
            // Include painted overlays at all stages from the slot up to the active IME root.
            // Earlier siblings and their native hitboxes are still protected, independent of Z order.
            View child = slot;
            for (;;) {
                if (!(child.getParent() instanceof ViewGroup parent) || !stable(parent)
                        || parent.getWindowToken() != token || parent.getVisibility() != View.VISIBLE
                        || parent.getAlpha() <= 0f || animationInFlight(parent)) return null;
                Rect content = content(parent);
                if (content == null || !content.contains(side)) return null;
                if (!siblingBounds(parent, null, null, child, token, reserved)) return null;
                if (parent == root) break;
                child = parent;
            }
            // Protect the candidate band even if the host temporarily hides the top view.
            View top = root.findViewById(TOP);
            if (top == null || !top.isAttachedToWindow() || top.getWindowToken() != token) return null;
            if (top.getWidth() > 0 && top.getHeight() > 0) {
                Rect rect = bounds(top);
                if (!stable(top) || rect == null) return null;
                reserved.add(rect);
            }
            return new Figure(original, side, List.copyOf(reserved), sl[0], sl[1], k.getWidth(), k.getHeight());
        } catch (ArithmeticException outOfWindow) {
            return null;
        }
    }

    private static boolean siblingBounds(ViewGroup group, View original, View ownClip, View path,
                                         Object token, List<Rect> reserved) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v == original || v == ownClip || v == path || v.getVisibility() != View.VISIBLE) continue;
            if (v.getWindowToken() != token || !v.isLaidOut() || !stable(v)) return false;
            // WeType places a keyboard-sized two-part visual layer beside the content.
            // It remains in the host's normal dispatch order. Its bounds do not
            // describe controls: reserving them blocks BOTH halves of a stock S1.
            if (path != null && stockBackdrop(v)) continue;
            Rect rect = bounds(v);
            if (rect != null) reserved.add(rect);
        }
        return true;
    }

    private static boolean stockBackdrop(View view) {
        if (!(view instanceof android.widget.LinearLayout group) || group.getChildCount() != 2
                || group.isClickable() || group.isLongClickable()) return false;
        View top = group.getChildAt(0), keys = group.getChildAt(1);
        if (top.isClickable() || keys.isClickable() || top.isLongClickable() || keys.isLongClickable()
                || top.getId() == View.NO_ID || keys.getId() == View.NO_ID) return false;
        try {
            return "aeq".equals(view.getResources().getResourceEntryName(top.getId()))
                    && "dv".equals(view.getResources().getResourceEntryName(keys.getId()));
        } catch (android.content.res.Resources.NotFoundException unknown) {
            return false;
        }
    }

    static boolean animationInFlight(ViewGroup group) {
        var transition = group.getLayoutTransition();
        if (transition != null && transition.isRunning()) return true;
        var layoutAnimation = group.getLayoutAnimation();
        return layoutAnimation != null && !layoutAnimation.isDone();
    }

    private static Rect content(ViewGroup v) {
        Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
        if (r.isEmpty()) return null;
        if (v.getClipToPadding() && !r.intersect(v.getPaddingLeft(), v.getPaddingTop(),
                v.getWidth() - v.getPaddingRight(), v.getHeight() - v.getPaddingBottom())) return null;
        Rect clip = v.getClipBounds();
        if (clip != null && !r.intersect(clip)) return null;
        return inWindow(r, location(v));
    }

    private static boolean stable(View v) {
        if (!v.isAttachedToWindow() || !v.isLaidOut() || v.getScrollX() != 0 || v.getScrollY() != 0
                || v.getWindowVisibility() != View.VISIBLE) return false;
        var animation = v.getAnimation();
        if (animation != null && (!animation.hasEnded() || animation.getFillAfter())) return false;
        if (android.os.Build.VERSION.SDK_INT >= 29 && v.getAnimationMatrix() != null
                && !v.getAnimationMatrix().isIdentity()) return false;
        float[] matrix = new float[9];
        v.getMatrix().getValues(matrix);
        return matrix[0] == 1f && matrix[1] == 0f && matrix[3] == 0f && matrix[4] == 1f
                && matrix[6] == 0f && matrix[7] == 0f && matrix[8] == 1f
                && matrix[2] == Math.rint(matrix[2]) && matrix[5] == Math.rint(matrix[5])
                && Float.isFinite(matrix[2]) && Float.isFinite(matrix[5]);
    }

    private static Rect bounds(View v) {
        return v.getWidth() > 0 && v.getHeight() > 0
                ? inWindow(new Rect(0, 0, v.getWidth(), v.getHeight()), location(v)) : null;
    }

    private static int[] location(View v) { int[] at = new int[2]; v.getLocationInWindow(at); return at; }
    private static Rect inWindow(Rect r, int[] a) {
        return new Rect(Math.addExact(r.left, a[0]), Math.addExact(r.top, a[1]),
                Math.addExact(r.right, a[0]), Math.addExact(r.bottom, a[1]));
    }
}
