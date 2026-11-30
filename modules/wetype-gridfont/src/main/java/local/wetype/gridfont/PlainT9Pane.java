package local.wetype.gridfont;

import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;


/** 59201 NORMAL only: the IME's FrameLayout measures a sibling of S1, not a child of
 * the self-drawn keyboard. Android uses the same view matrix for drawing S1 and
 * inverse hit-testing. Never move S1 out of the host's keyboard model or change the
 * process-wide layout mode. No input monitoring: clicks only originate in this pane. */
final class PlainT9Pane extends ViewGroup {
    interface Actions { void press(PlainT9Pane source, String label); void flip(PlainT9Pane source); }
    private final View keyboard;
    private final FrameLayout host;
    private final int[] rows = new int[8];
    private int keyWidth, gap;
    private float appliedScale = 1f, appliedTranslation;
    private boolean owns, released;
    private NumberPadStyle.Skin skin;

    private PlainT9Pane(View keyboard, FrameLayout host, Actions actions) {
        super(keyboard.getContext());
        this.keyboard = keyboard;
        this.host = host;
        setFocusable(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        for (String label : new String[]{"1","2","3","4","5","6","7","8","9",".","0","⌫"}) {
            Button key = new Button(getContext(), null, 0);
            key.setText(label);
            key.setContentDescription("⌫".equals(label) ? "退格" : ".".equals(label) ? "小数点（长按换边）" : label);
            key.setGravity(Gravity.CENTER);
            key.setPadding(0, 0, 0, 0);
            key.setIncludeFontPadding(false);
            key.setFocusable(false);
            key.setStateListAnimator(null);
            key.setBackgroundTintList(null);
            key.setOnClickListener(v -> actions.press(this, label));
            if (".".equals(label)) key.setOnLongClickListener(v -> { actions.flip(this); return true; });
            addView(key);
        }
        paintKeys(NumberPadStyle.Skin.fallback(getContext()));
    }

    /** Only accept a measured, unobstructed, untranslated S1 slot. Never guess missing key rects. */
    static PlainT9Pane place(PlainT9Pane current, View keyboard, int[] geometry, boolean padOnRight,
                             NumberPadStyle.Skin skin, Actions actions) {
        if (!(keyboard.getParent() instanceof FrameLayout parent) || !keyboard.isShown()
                || !keyboard.isAttachedToWindow() || keyboard.getLayoutDirection() != LAYOUT_DIRECTION_LTR
                || keyboard.getTranslationY() != 0f || keyboard.getScaleY() != 1f || keyboard.getRotation() != 0f
                || keyboard.getRotationX() != 0f || keyboard.getRotationY() != 0f || keyboard.getAlpha() != 1f
                || keyboard.getAnimation() != null
                || (parent.getLayoutTransition() != null && parent.getLayoutTransition().isRunning())) return null;
        int w = keyboard.getWidth(), h = keyboard.getHeight();
        if (w != parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight()
                || keyboard.getLeft() != parent.getPaddingLeft() || keyboard.getTop() < parent.getPaddingTop()
                || keyboard.getBottom() > parent.getHeight() - parent.getPaddingBottom() || w <= 0 || h <= 0) return null;
        if (geometry == null || geometry.length < NumberPadStyle.LAYOUT_SIZE) return null;
        int rawKey = geometry[NumberPadStyle.KEY_WIDTH], rawGap = geometry[NumberPadStyle.COLUMN_GAP];
        if (rawKey <= 0 || rawKey > w / 3 || rawGap < 0 || rawGap > rawKey / 2) return null;
        int minTarget = Math.max(1, Math.round(32f * keyboard.getResources().getDisplayMetrics().density));
        int end = 0;
        for (int i = 0; i < 8; i += 2) {
            if (geometry[i] < end || geometry[i+1] - geometry[i] < minTarget || geometry[i+1] > h) return null;
            end = geometry[i+1];
        }
        // Reserve three columns, gaps including half a gap at either outer edge.
        int t9Width = Math.round((float)((double)w * w / (w + 3.0 * (rawKey + rawGap))));
        int padWidth = w - t9Width;
        float scale = t9Width / (float) w;
        int gap = Math.round(rawGap * scale);
        int keyWidth = Math.min(Math.round(rawKey * scale), (padWidth - 2 * gap) / 3);
        if (keyWidth < minTarget || t9Width <= 0 || padWidth <= 0) return null;
        if (current != null) {
            if (current.keyboard != keyboard || current.host != parent || current.getParent() != parent
                    || !current.ownsTransform() || current.released) return null;
        } else if (keyboard.getScaleX() != 1f || keyboard.getTranslationX() != 0f) return null;
        PlainT9Pane p = current != null ? current : new PlainT9Pane(keyboard, parent, actions);
        int left = padOnRight ? t9Width : 0;
        int top = keyboard.getTop() - parent.getPaddingTop();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)p.getLayoutParams();
        if (lp == null || lp.width != padWidth || lp.height != h || lp.leftMargin != left || lp.topMargin != top) {
            lp = new FrameLayout.LayoutParams(padWidth, h, Gravity.LEFT | Gravity.TOP);
            lp.leftMargin = left;
            lp.topMargin = top;
            if (current == null) parent.addView(p, parent.indexOfChild(keyboard) + 1, lp);
            else p.setLayoutParams(lp);
        }
        boolean rowsChanged = false;
        for (int i = 0; i < 8; i++) rowsChanged |= p.rows[i] != geometry[i];
        if (rowsChanged || p.keyWidth != keyWidth || p.gap != gap) {
            System.arraycopy(geometry, 0, p.rows, 0, 8); p.keyWidth = keyWidth; p.gap = gap;
            p.requestLayout();
        }
        // Leave the host's pivot exactly as it was (including automatic pivot semantics).
        float translation = (padOnRight ? 0f : padWidth) - keyboard.getPivotX() * (1f - scale);
        if (keyboard.getScaleX() != scale) keyboard.setScaleX(scale);
        if (keyboard.getTranslationX() != translation) keyboard.setTranslationX(translation);
        p.appliedScale = scale; p.appliedTranslation = translation; p.owns = true;
        p.paintKeys(skin);
        return p;
    }

    boolean live() { return !released && ownsTransform() && getParent() == host && keyboard.getParent() == host
            && isAttachedToWindow() && isShown() && keyboard.isShown() && getWidth() > 0 && getHeight() > 0; }
    private boolean ownsTransform() { return owns && keyboard.getScaleX() == appliedScale
            && keyboard.getTranslationX() == appliedTranslation; }

    void release(boolean insideDetachCallback) {
        if (released) return;
        released = true;
        if (owns && keyboard.getScaleX() == appliedScale) keyboard.setScaleX(1f);
        if (owns && keyboard.getTranslationX() == appliedTranslation) keyboard.setTranslationX(0f);
        owns = false;
        setVisibility(GONE);
        if (insideDetachCallback) {
            // Host may be iterating removeAllViews; do not re-enter it.
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (getParent() == host) host.removeView(this);
            });
        } else if (getParent() == host) host.removeView(this);
    }

    private void paintKeys(NumberPadStyle.Skin next) {
        if (next == null || next.equals(skin)) return;
        skin = next;
        ColorStateList colors = new ColorStateList(new int[][]{{android.R.attr.state_pressed}, {}},
                new int[]{next.pressedTextColor(), next.textColor()});
        for (int i = 0; i < getChildCount(); i++) {
            Button k = (Button)getChildAt(i);
            k.setBackground(new NumberPadStyle.KeyBackground(next)); k.setTextColor(colors);
            k.setTextSize(TypedValue.COMPLEX_UNIT_PX, next.textSize());
        }
    }
    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), MeasureSpec.getSize(height));
        for (int i = 0; i < getChildCount(); i++) {
            int row = (i / 3) * 2;
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(keyWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(rows[row+1] - rows[row], MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int edge = Math.max(0, (r-l-3*keyWidth-2*gap)/2);
        for (int i = 0; i < getChildCount(); i++) {
            int row = (i / 3)*2, x = edge + (i%3)*(keyWidth+gap);
            getChildAt(i).layout(x, rows[row], x + keyWidth, rows[row+1]);
        }
    }
}
