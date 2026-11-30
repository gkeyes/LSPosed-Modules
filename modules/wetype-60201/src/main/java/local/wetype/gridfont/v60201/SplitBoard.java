package local.wetype.gridfont.v60201;

import android.animation.LayoutTransition;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.Animation;
import android.widget.Button;
import android.widget.FrameLayout;

import java.util.Arrays;

/** A sibling of the caller-identified S1, never a child of the keyboard's drawing surface. */
final class SplitBoard implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    interface Keys {
        void tap(String label);
        void swap();
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final String[] LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"};

    private final View keyboard;
    private final FrameLayout frame, pad;
    private final Plan plan;
    private final boolean left;
    private final Rect scratch = new Rect();
    private final float[] points = new float[6];
    private final float originalScale, originalTx;
    private final Button[] controls = new Button[LABELS.length];
    private final View.OnLayoutChangeListener onPadLayout = (v, l, t, r, b, ol, ot, or, ob) -> alignPad();
    private float ourScale, ourTx, padTx, padTy;
    private boolean wroteScale, wroteTx, padPositioned, yieldedX, closed;
    private ViewTreeObserver observer;
    private Keys keys;

    /**
     * UI thread. rows contains ONE actual key in S1's untransformed local pixels per row,
     * top-to-bottom. The first three must be ordinary letter keys; the fourth supplies Y only.
     * The caller owns identification of the correct keyboard/mode, not layout or hit remapping.
     */
    static SplitBoard show(SplitBoard existing, View keyboard, Rect[] rows, boolean padOnLeft, Keys keys) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            if (existing != null) UI.post(existing::remove);
            return null;
        }
        if (existing != null) {
            // A host may explicitly take scale or translation back to identity. Don't immediately
            // re-acquire that property just because our cleanup leaves the combined matrix neutral.
            if (keyboard == existing.keyboard && existing.interruptedX()) { existing.remove(); return null; }
            if (keys != null && keyboard == existing.keyboard && padOnLeft == existing.left
                    && Arrays.equals(existing.plan.rows, rows) && existing.live()) {
                existing.keys = keys;
                return existing;
            }
            existing.remove();
        }
        if (keys == null || keyboard == null || !(keyboard.getParent() instanceof FrameLayout)) return null;
        FrameLayout parent = (FrameLayout) keyboard.getParent();
        if (!keyboard.isAttachedToWindow() || !keyboard.isShown() || parent.isInLayout()
                || parent.indexOfChild(keyboard) < 0 || !neutral(keyboard)) return null;
        Plan p = Plan.from(keyboard, rows);
        if (p == null) return null;

        SplitBoard b = new SplitBoard(keyboard, parent, p, padOnLeft, keys);
        try {
            if (b.install()) return b;
        } catch (RuntimeException staleHierarchy) {
            // A host can replace the hierarchy synchronously in a layout/hierarchy listener.
        }
        b.remove();
        return null;
    }

    private SplitBoard(View keyboard, FrameLayout frame, Plan plan, boolean left, Keys keys) {
        this.keyboard = keyboard;
        this.frame = frame;
        this.plan = plan;
        this.left = left;
        this.keys = keys;
        originalScale = keyboard.getScaleX();
        originalTx = keyboard.getTranslationX();
        pad = new FrameLayout(keyboard.getContext());
    }

    private static boolean neutral(View v) {
        return v.getScaleX() == 1f && v.getTranslationX() == 0f && v.getMatrix().isIdentity()
                && noCrossAxis(v) && !otherMatrix(v);
    }

    private static boolean noCrossAxis(View v) {
        return v.getScaleY() == 1f && v.getTranslationY() == 0f && v.getRotation() == 0f
                && v.getRotationX() == 0f && v.getRotationY() == 0f;
    }

    private static boolean otherMatrix(View v) {
        Animation a = v.getAnimation();
        if (a != null && (!a.hasEnded() || a.getFillAfter())) return true;
        if (Build.VERSION.SDK_INT >= 29) {
            Matrix m = v.getAnimationMatrix();
            if (m != null && !m.isIdentity()) return true;
        }
        return false;
    }

    private boolean stageFits() {
        if (keyboard.getParent() != frame || !keyboard.isAttachedToWindow() || !keyboard.isShown()
                || keyboard.getWindowVisibility() != View.VISIBLE || keyboard.getWidth() != plan.width
                || keyboard.getHeight() != plan.height || keyboard.getScrollX() != 0 || keyboard.getScrollY() != 0
                || frame.getWidth() <= 0 || frame.getHeight() <= 0
                || (frame.getLayoutTransition() != null && frame.getLayoutTransition().isRunning())
                || (frame.getLayoutAnimation() != null && !frame.getLayoutAnimation().isDone())) return false;
        // Common ancestor translations move both children together. Don't infer unscaled local
        // visibility from an ancestor under a rotation/scale or a legacy drawing-only animation.
        for (View v = keyboard; ; ) {
            if (!(v.getAlpha() > 0f) || (Build.VERSION.SDK_INT >= 29 && !(v.getTransitionAlpha() > 0f))
                    || otherMatrix(v)) return false;
            if (v != keyboard && (v.getScaleX() != 1f || v.getScaleY() != 1f || v.getRotation() != 0f
                    || v.getRotationX() != 0f || v.getRotationY() != 0f)) return false;
            ViewParent up = v.getParent();
            if (!(up instanceof View)) break;
            v = (View) up;
        }
        int l = keyboard.getLeft(), r = keyboard.getRight();
        int t = keyboard.getTop() + plan.top(), b = keyboard.getTop() + plan.bottom();
        if (!keyboard.getGlobalVisibleRect(scratch) || scratch.isEmpty()) return false;
        if (keyboard.getClipBounds(scratch) && !scratch.contains(0, plan.top(), plan.width, plan.bottom())) return false;
        if (frame.getClipBounds(scratch) && !scratch.contains(l, t, r, b)) return false;
        if (!frame.getLocalVisibleRect(scratch) || !scratch.contains(l, t, r, b)) return false;
        if (!frame.getClipToPadding()) return true;
        int x = frame.getScrollX(), y = frame.getScrollY();
        return l >= x + frame.getPaddingLeft() && r <= x + frame.getWidth() - frame.getPaddingRight()
                && t >= y + frame.getPaddingTop() && b <= y + frame.getHeight() - frame.getPaddingBottom();
    }

    private boolean install() {
        if (!stageFits()) return false;
        makeCells();
        // Do NOT set a pivot (even restoring its numeric value would pin an originally auto pivot).
        // Instead compensate the origin measured through the actual framework matrix.
        ourScale = (float) plan.core / plan.width;
        wroteScale = true;
        keyboard.setScaleX(ourScale);
        points[0] = points[1] = 0f;
        keyboard.getMatrix().mapPoints(points, 0, points, 0, 1);
        ourTx = originalTx + origin() - points[0];
        wroteTx = true;
        keyboard.setTranslationX(ourTx);
        if (!matrixFits()) return false;

        pad.setZ(keyboard.getZ());
        changeOwnedChild(frame, true, () -> frame.addView(pad, frame.indexOfChild(keyboard) + 1,
                new FrameLayout.LayoutParams(plan.padWidth(), plan.padHeight(), Gravity.LEFT | Gravity.TOP)));
        // The parent may have padding, foreground insets, RTL, a narrow/offset S1, etc. Its next
        // layout owns pad.left/top. Compensate relative to those actual bounds, not screen width.
        pad.addOnLayoutChangeListener(onPadLayout);
        pad.measure(exact(plan.padWidth()), exact(plan.padHeight()));
        pad.layout(0, 0, plan.padWidth(), plan.padHeight());
        alignPad();
        keyboard.addOnAttachStateChangeListener(this);
        pad.addOnAttachStateChangeListener(this);
        observer = frame.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        return live();
    }

    private int origin() { return left ? plan.padWidth() : 0; }

    private boolean matrixFits() {
        if (keyboard.getScaleX() != ourScale || keyboard.getTranslationX() != ourTx || !noCrossAxis(keyboard)) return false;
        points[0] = 0f; points[1] = 0f;
        points[2] = plan.width; points[3] = 0f;
        points[4] = 0f; points[5] = plan.height;
        keyboard.getMatrix().mapPoints(points);
        return near(points[0], origin()) && near(points[1], 0) && near(points[2], origin() + plan.core)
                && near(points[3], 0) && near(points[4], origin()) && near(points[5], plan.height);
    }

    private static boolean near(float value, int target) { return Math.abs(value - target) <= 0.25f; }
    private static int exact(int pixels) { return View.MeasureSpec.makeMeasureSpec(pixels, View.MeasureSpec.EXACTLY); }

    private boolean alignPad() {
        if (closed || pad.getParent() != frame || (padPositioned
                && (pad.getTranslationX() != padTx || pad.getTranslationY() != padTy))) return false;
        if (!(pad.getAlpha() > 0f) || pad.getScaleX() != 1f || pad.getScaleY() != 1f
                || pad.getRotation() != 0f || pad.getRotationX() != 0f || pad.getRotationY() != 0f
                || otherMatrix(pad)) return false;
        padTx = keyboard.getLeft() + (left ? 0 : plan.core) - pad.getLeft();
        padTy = keyboard.getTop() + plan.top() - pad.getTop();
        padPositioned = true;
        if (pad.getTranslationX() != padTx) pad.setTranslationX(padTx);
        if (pad.getTranslationY() != padTy) pad.setTranslationY(padTy);
        return true;
    }

    private void makeCells() {
        pad.setPadding(0, 0, 0, 0);
        pad.setForeground(null);
        pad.setClickable(true); // Own the gutters, too. Never forward/synthesize a MotionEvent to S1.
        pad.setFocusable(false);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // children remain accessible
        DisplayMetrics dm = pad.getResources().getDisplayMetrics();
        boolean night = (pad.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        for (int i = 0; i < LABELS.length; i++) {
            int row = i / 3, col = i % 3, width = plan.cell[row], height = plan.rows[row].height();
            String label = LABELS[i];
            Button key = controls[i] = new Button(pad.getContext());
            key.setTextIsSelectable(false); key.setLongClickable(false);
            key.setAllCaps(false); key.setMinWidth(0); key.setMinHeight(0);
            key.setMinimumWidth(0); key.setMinimumHeight(0); key.setStateListAnimator(null);
            key.setLetterSpacing(0f); key.setBackgroundTintList(null);
            key.setPadding(0, 0, 0, 0);
            key.setGravity(Gravity.CENTER);
            key.setSingleLine(true);
            key.setIncludeFontPadding(false);
            key.setText(label);
            key.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(Math.min(width * .72f, height * .58f),
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, dm)));
            key.setTextColor(night ? 0xfff2f2f3 : 0xff202124);
            GradientDrawable face = new GradientDrawable();
            face.setColor(night ? 0xff414247 : 0xfffafafa);
            face.setCornerRadius(Math.min(5f * dm.density, Math.min(height, width) / 6f));
            face.setStroke(Math.max(1, Math.round(dm.density)), night ? 0xff505156 : 0xffdadce0);
            key.setBackground(new RippleDrawable(ColorStateList.valueOf(night ? 0x44ffffff : 0x22000000), face, null));
            key.setOnClickListener(v -> {
                if (live()) keys.tap(label);
            });
            if (i == 9) {
                key.setContentDescription("小数点，长按切换数字区位置");
                key.setOnLongClickListener(v -> {
                    if (live()) keys.swap();
                    return true; // Android suppresses performClick on the subsequent UP.
                });
            } else if (i == 11) {
                key.setContentDescription("退格");
            }
            key.setFocusable(false);
            int span = 3 * width + 2 * plan.gap;
            int start = (plan.padWidth() - plan.gap - span) / 2 + (left ? 0 : plan.gap);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height, Gravity.LEFT | Gravity.TOP);
            lp.leftMargin = start + col * (width + plan.gap);
            lp.topMargin = plan.rows[row].top - plan.top();
            pad.addView(key, lp);
        }
    }

    /** Checks the transform lease as well as attachment; stale controls lose their callbacks. UI thread. */
    boolean live() {
        if (closed || Looper.myLooper() != Looper.getMainLooper()) return false;
        if (pad.getParent() != frame || !pad.isAttachedToWindow() || !pad.isShown() || !stageFits()
                || !matrixFits() || pad.getWidth() != plan.padWidth() || pad.getHeight() != plan.padHeight()
                || !alignPad()) {
            remove();
            return false;
        }
        return !closed;
    }

    @Override public boolean onPreDraw() { live(); return true; }
    @Override public void onViewAttachedToWindow(View v) { }
    @Override public void onViewDetachedFromWindow(View v) { close(true); }

    void remove() {
        if (Looper.myLooper() != Looper.getMainLooper()) { UI.post(this::remove); return; }
        close(false);
    }

    private boolean interruptedX() {
        return closed ? yieldedX : (wroteScale && keyboard.getScaleX() != ourScale)
                || (wroteTx && keyboard.getTranslationX() != ourTx);
    }

    private void close(boolean fromDetach) {
        if (closed) return;
        yieldedX = interruptedX();
        closed = true;
        keys = null;
        pad.removeOnLayoutChangeListener(onPadLayout);
        pad.cancelPendingInputEvents();
        for (Button key : controls) if (key != null) {
            key.setOnClickListener(null); key.setOnLongClickListener(null);
            key.setClickable(false); key.setLongClickable(false);
        }
        pad.setClickable(false);
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        keyboard.removeOnAttachStateChangeListener(this);
        pad.removeOnAttachStateChangeListener(this);
        // Compare each property independently: do not undo a newer animation/assignment by the host.
        if (wroteScale && keyboard.getScaleX() == ourScale) keyboard.setScaleX(originalScale);
        if (wroteTx && keyboard.getTranslationX() == ourTx) keyboard.setTranslationX(originalTx);
        if (fromDetach) {
            // ViewGroup can be traversing its child array. Disarm synchronously; unlink next UI turn.
            pad.setVisibility(View.INVISIBLE);
            UI.post(this::unlink);
        } else {
            unlink();
        }
    }

    // Adding this one child must not start the parent's APPEARING sequence for the pad:
    // it starts at alpha zero and would instantly invalidate its own hit-test lease. Scope
    // the two documented switches to the synchronous UI write, then restore the original
    // values on that same object. Never cancel an active host animation or change its timing.
    private static void changeOwnedChild(ViewGroup parent, boolean adding, Runnable mutation) {
        LayoutTransition lt=parent.getLayoutTransition();
        if(lt==null || lt.isRunning()){mutation.run();return;}
        int direct=adding?LayoutTransition.APPEARING:LayoutTransition.DISAPPEARING;
        int affected=adding?LayoutTransition.CHANGE_APPEARING:LayoutTransition.CHANGE_DISAPPEARING;
        boolean a=lt.isTransitionTypeEnabled(direct), b=lt.isTransitionTypeEnabled(affected);
        try{
            if(a)lt.disableTransitionType(direct);
            if(b)lt.disableTransitionType(affected);
            mutation.run();
        }finally{
            if(b)lt.enableTransitionType(affected);
            if(a)lt.enableTransitionType(direct);
        }
    }
    private void unlink() {
        ViewParent p=pad.getParent();
        if(p instanceof ViewGroup g)changeOwnedChild(g,false,()->g.removeView(pad));
    }

    private static final class Plan {
        final int width, height, core, gap;
        final Rect[] rows;
        final int[] cell;

        Plan(int w, int h, int core, int gap, Rect[] rows, int[] cell) {
            width = w; height = h; this.core = core; this.gap = gap; this.rows = rows; this.cell = cell;
        }
        int padWidth() { return width - core; }
        int top() { return rows[0].top; }
        int bottom() { return rows[3].bottom; }
        int padHeight() { return bottom() - top(); }

        static Plan from(View keyboard, Rect[] samples) {
            int w = keyboard.getWidth(), h = keyboard.getHeight();
            if (samples == null || samples.length != 4 || w <= 0 || h <= 0) return null;
            Rect[] rows = new Rect[4];
            int shortest = h;
            for (int i = 0; i < rows.length; ++i) {
                if (samples[i] == null) return null;
                Rect r = rows[i] = new Rect(samples[i]);
                if (r.isEmpty() || r.left < 0 || r.top < 0 || r.right > w || r.bottom > h
                        || (i != 0 && r.top < rows[i - 1].bottom)) return null;
                shortest = Math.min(shortest, r.height());
            }
            int[] widths = { rows[0].width(), rows[1].width(), rows[2].width() };
            int[] gaps = { rows[1].top - rows[0].bottom, rows[2].top - rows[1].bottom,
                    rows[3].top - rows[2].bottom };
            Arrays.sort(widths); Arrays.sort(gaps);
            if (3L * widths[2] > (long) w + 2) return null; // not a representative of a three-key row
            float density = keyboard.getResources().getDisplayMetrics().density;
            if (!(density > 0f) || Float.isInfinite(density)) return null;
            int cap = Math.min(Math.round(4f * density), Math.min(widths[0] / 12, shortest / 8));
            int gap = Math.min(cap, gaps[1] > 0 ? gaps[1] : Math.round(2f * density));

            // Maximum integer host width C satisfying C + 3*round(C*maxKey/W) + 3*gap <= W.
            // Two inter-key gaps + one seam. Including the seam in the pad's hitbox leaves no slit.
            int low = 0, high = w;
            while (low < high) {
                int mid = low + (int) (((long) high - low + 1) / 2);
                if (mid + 3L * scaled(mid, widths[2], w) + 3L * gap <= w) low = mid;
                else high = mid - 1;
            }
            if (low <= 0 || low >= w) return null;
            int[] cell = new int[4];
            for (int i = 0; i < 4; ++i) {
                cell[i] = scaled(low, i < 3 ? rows[i].width() : widths[1], w);
                // Refuse a strip too small to target; heights already follow the host key faces.
                if (cell[i] < Math.ceil(30f * density) || rows[i].height() < Math.ceil(26f * density)) return null;
            }
            return new Plan(w, h, low, gap, rows, cell);
        }

        private static int scaled(int c, int key, int w) { return (int) Math.round((double) c * key / w); }
    }
}
