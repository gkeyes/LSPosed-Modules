package local.wetype.gridfont;

import android.text.Editable;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

final class CandidateFit implements TextWatcher, View.OnAttachStateChangeListener,
        View.OnLayoutChangeListener, ViewTreeObserver.OnPreDrawListener {
    private final View cell;
    private final TextView label;
    private final ViewGroup content;
    private final float preferredPx;
    private final int originalMaxWidth;
    private final TextPaint measurePaint = new TextPaint();
    private ViewTreeObserver pending;

    CandidateFit(View cell, TextView label, ViewGroup content, float preferredPx) {
        this.cell = cell;
        this.label = label;
        this.content = content;
        this.preferredPx = preferredPx;
        originalMaxWidth = label.getMaxWidth();
        label.setHorizontallyScrolling(false);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.addTextChangedListener(this);
        label.addOnLayoutChangeListener(this);
        cell.addOnLayoutChangeListener(this);
        cell.addOnAttachStateChangeListener(this);
        schedule();
    }

    private void schedule() {
        if (pending != null || !cell.isAttachedToWindow()) return;
        pending = cell.getViewTreeObserver();
        pending.addOnPreDrawListener(this);
    }

    private void clearPending() {
        if (pending == null) return;
        if (pending.isAlive()) pending.removeOnPreDrawListener(this);
        pending = null;
    }

    @Override public boolean onPreDraw() {
        clearPending();
        if (label.getVisibility() != View.VISIBLE || TextUtils.isEmpty(label.getText())) return true;

        // The text and its container wrap content. Use the allocated grid cell instead.
        // The label's left offset already includes preceding icons and their spacing.
        int labelBudget = cell.getWidth() - cell.getPaddingLeft() - cell.getPaddingRight()
                - horizontalMargins(content) - Math.max(content.getPaddingLeft(), label.getLeft())
                - content.getPaddingRight() - rightMargin(label);
        if (originalMaxWidth >= 0) labelBudget = Math.min(labelBudget, originalMaxWidth);
        int textBudget = labelBudget - label.getCompoundPaddingLeft() - label.getCompoundPaddingRight();
        if (textBudget <= 0) return true;

        CharSequence text = label.getText();
        measurePaint.set(label.getPaint());
        float minimumPx = Math.min(preferredPx, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                8, label.getResources().getDisplayMetrics()));
        float fittedPx = fitText(text, textBudget, minimumPx);
        boolean widthChanged = label.getMaxWidth() != labelBudget;
        boolean sizeChanged = Math.abs(label.getTextSize() - fittedPx) > 0.1f;
        if (widthChanged) label.setMaxWidth(labelBudget);
        if (sizeChanged) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, fittedPx);
        return !widthChanged && !sizeChanged;
    }

    private float fitText(CharSequence text, int width, float minPx) {
        measurePaint.setTextSize(preferredPx);
        if (Layout.getDesiredWidth(text, measurePaint) <= width) return preferredPx;
        float high = preferredPx;
        float low = minPx;
        while (high - low > 0.25f) {
            float size = (low + high) / 2;
            measurePaint.setTextSize(size);
            if (Layout.getDesiredWidth(text, measurePaint) <= width) low = size;
            else high = size;
        }
        return low;
    }

    private static int horizontalMargins(View view) {
        return view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams margins
                ? margins.leftMargin + margins.rightMargin : 0;
    }

    private static int rightMargin(View view) {
        return view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams margins
                ? margins.rightMargin : 0;
    }

    @Override public void onViewAttachedToWindow(View view) { schedule(); }
    @Override public void onViewDetachedFromWindow(View view) { clearPending(); }
    @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
            int oldLeft, int oldTop, int oldRight, int oldBottom) { schedule(); }
    @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
    @Override public void afterTextChanged(Editable text) { schedule(); }
}
