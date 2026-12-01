package local.wetype.gridfont.v60201;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/** Native view container: clips paint and admits gestures, but never interprets or emits a key. */
final class NativeNumberClip extends FrameLayout {
    interface TouchOwner {
        boolean live();
        boolean startsOnNativeKey(float x, float y);
        void revoke();
    }

    private final View child;
    private final int width, height, childWidth, childHeight, childX, childY;
    private boolean shownForLease = true, forwarding;
    private TouchOwner touchOwner;
    private MotionEvent last; // private framework event copy, cleared on UP/CANCEL; never logged

    void setTouchOwner(TouchOwner owner) { touchOwner = owner; }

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
        if (!shown && last != null) {
            // Revocation can be triggered by a candidate callback inside native dispatch.
            // Queue cancellation before the lease's queued removal rather than reentering S4.
            new Handler(Looper.getMainLooper()).post(this::cancelGesture);
        }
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

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (Looper.myLooper() != Looper.getMainLooper() || forwarding || event == null) return false;
        boolean down = event.getActionMasked() == MotionEvent.ACTION_DOWN;
        boolean ownedGesture = last != null;
        if (down && ownedGesture) {
            cancelGesture();
            ownedGesture = false;
        }
        if (!down && !ownedGesture) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            cancelGesture();
            return true;
        }
        TouchOwner gate = touchOwner;
        try {
            boolean onePointer = event.getPointerCount() == 1 && (down
                    || (event.getDownTime() == last.getDownTime() && event.getPointerId(0) == last.getPointerId(0)));
            int action = event.getActionMasked();
            if (!shownForLease || gate == null || !onePointer || !Float.isFinite(event.getX())
                    || !Float.isFinite(event.getY()) || !gate.live() || !shownForLease
                    || (down && !gate.startsOnNativeKey(event.getX(), event.getY()))
                    || (!down && action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP)) {
                cancelGesture();
                return ownedGesture;
            }
            remember(event); // retain enough for a single Android CANCEL if the native view is revoked
            forwarding = true;
            boolean took = super.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || (down && !took)) forget();
            return took || ownedGesture;
        } catch (RuntimeException | LinkageError ambiguousNativeResult) {
            // Do not replay an event which may already have reached the host.
            boolean attempted = forwarding;
            if (gate != null) gate.revoke();
            return attempted || ownedGesture;
        } finally {
            forwarding = false;
        }
    }

    private void remember(MotionEvent event) {
        forget();
        last = MotionEvent.obtainNoHistory(event);
    }

    private void forget() {
        if (last != null) { last.recycle(); last = null; }
    }

    private void cancelGesture() {
        MotionEvent event = last;
        last = null;
        if (event == null) return;
        try {
            forwarding = true;
            event.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(event);
        } catch (RuntimeException | LinkageError uncertain) {
            if (touchOwner != null) touchOwner.revoke();
        } finally {
            forwarding = false;
            event.recycle();
        }
    }

    private static int exact(int n) { return MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY); }
}
