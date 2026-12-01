package local.wetype.gridfont.v60201;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/** Preview-only: lets the native view draw itself, clipped at the measured numeric envelope. */
final class NativeNumberClip extends FrameLayout {
    private final View child;
    private final int width, height, childWidth, childHeight, childX, childY;
    private boolean shownForLease = true;

    NativeNumberClip(NativeNumberProbe.Prepared prepared) {
        super(prepared.nativeView().getContext());
        child = prepared.nativeView();
        if (child.getParent() != null || child.isAttachedToWindow()) throw new IllegalArgumentException("S4 is not detached");
        Rect clip = prepared.placement().clip();
        width = clip.width();
        height = clip.height();
        childWidth = prepared.canvasWidth();
        childHeight = prepared.canvasHeight();
        childX = Math.subtractExact(prepared.placement().sourceX(), clip.left);
        childY = Math.subtractExact(prepared.placement().sourceY(), clip.top);
        setClipChildren(true);
        setClipToPadding(true);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(child, new FrameLayout.LayoutParams(childWidth, childHeight));
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(width, w), resolveSize(height, h));
        child.measure(exact(childWidth), exact(childHeight));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        child.layout(childX, childY, Math.addExact(childX, childWidth), Math.addExact(childY, childHeight));
    }

    void setShownForLease(boolean shown) {
        if (shownForLease == shown) return;
        shownForLease = shown;
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (!shownForLease) return;
        int saved = canvas.save();
        try {
            canvas.clipRect(0, 0, getWidth(), getHeight());
            super.dispatchDraw(canvas);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    /** No touches, no native vibration, no input events in the visual proof phase. */
    @Override public boolean dispatchTouchEvent(MotionEvent event) { return false; }

    private static int exact(int n) { return MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY); }
}
