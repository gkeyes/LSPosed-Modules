package local.wetype.gridfont.v60201;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.Animation;
import android.widget.Button;
import android.widget.FrameLayout;

import java.util.Arrays;

/** A visibility lease on the native side panel of an already wide 60201 S1. No host hit remapping. */
final class SlotBoard implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    private static final int SLOT_ID = 0x7f0903c3;
    private static final String S1 = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard";
    private static final String PANEL = "com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel";
    private static final String[] LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"};
    private static final Typeface REGULAR = Build.VERSION.SDK_INT >= 28
            ? Typeface.create(Typeface.SANS_SERIF, 400, false)
            : Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private final ViewGroup keyboard;
    private final FrameLayout slot;
    private final View original, root;
    private final ViewParent keyboardParent;
    private final IBinder window;
    private final Plan plan;
    private final Pad pad;
    private final Button[] buttons = new Button[LABELS.length];
    private final int[] kxy = new int[2], sxy = new int[2], xy = new int[2];
    private final Rect tmp = new Rect();
    private ViewTreeObserver tree;
    interface Keys { boolean current(); void tap(String label); void swap(); }
    private Keys actions;
    private volatile boolean revoked;
    private boolean cleaned, watching, hidOriginal;

    /** UI thread. A null route means no permission to install, not a disabled replacement panel. */
    static SlotBoard show(SlotBoard previous, View keyboard, FrameLayout slot, Rect[] rows, Keys actions) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            if (previous != null) previous.remove();
            return null;
        }
        if (previous != null) {
            if (actions != null && previous.keyboard == keyboard && previous.slot == slot
                    && Arrays.equals(rows, previous.plan.rows)) {
                if (!previous.live()) return null; // don't immediately overwrite a host change
                previous.actions = actions;
                return previous;
            }
            previous.remove(); // revoke before validating the replacement (the old root can still be attached)
        }
        if (actions == null || !(keyboard instanceof ViewGroup k) || !S1.equals(k.getClass().getName())
                || slot == null || slot.getClass() != FrameLayout.class || !directSlot(k, slot)
                || slot.isInLayout() || !k.isShown() || !slot.isShown()) return null;

        SlotBoard board = null;
        try {
            View original = original(slot);
            if (original == null || !original.isShown() || !measured(k) || !measured(slot) || !measured(original)) return null;
            Plan p = Plan.from(k, slot, original, rows);
            if (p == null) return null;
            board = new SlotBoard(k, slot, original, p);
            if (board.install(actions)) return board;
        } catch (RuntimeException changedDuringInstall) {
            // Synchronous hierarchy callbacks may remove/replace a view, even from addView().
        }
        if (board != null) board.remove();
        return null;
    }

    private SlotBoard(ViewGroup k, FrameLayout slot, View original, Plan p) {
        keyboard = k; this.slot = slot; this.original = original; plan = p;
        keyboardParent = k.getParent(); root = k.getRootView(); window = k.getWindowToken();
        pad = new Pad(slot.getContext(), p.x, p.y);
    }

    /** The host chooses the template. A wide window, a sideways phone or an empty zd is not a panel.
     * Look only at direct children, never inside a candidate list. A mounted original is INVISIBLE
     * because of our own lease; show()/live() check ownership, visibility and usable geometry. */
    static FrameLayout templateSlot(View k) {
        if (!(k instanceof ViewGroup group)) return null;
        FrameLayout found = null;
        for (int i = 0; i < group.getChildCount(); ++i) {
            View v = group.getChildAt(i);
            if (v.getId() != SLOT_ID) continue;
            if (found != null || v.getClass() != FrameLayout.class) return null;
            found = (FrameLayout)v;
        }
        if (found == null || !found.isShown()) return null;
        View side = original(found);
        return side != null && side.getVisibility() != View.GONE ? found : null;
    }

    boolean forTemplate(View k, FrameLayout frame) {
        return !revoked && k == keyboard && frame == slot && original.getParent() == slot
                && original.getVisibility() == View.INVISIBLE;
    }

    private static boolean directSlot(ViewGroup k, FrameLayout slot) {
        if (slot.getId() != SLOT_ID || slot.getParent() != k) return false;
        int count = 0;
        for (int i = 0; i < k.getChildCount(); i++) if (k.getChildAt(i).getId() == SLOT_ID) ++count;
        return count == 1;
    }

    private static View original(FrameLayout slot) {
        View result = null;
        for (int i = 0; i < slot.getChildCount(); i++) {
            View v = slot.getChildAt(i); // no descent into a candidate item, or inspection of its content
            if (PANEL.equals(v.getClass().getName())) {
                if (result != null) return null;
                result = v;
            }
        }
        return result;
    }

    private static boolean measured(View v) {
        return v.isAttachedToWindow() && v.isLaidOut() && v.getWidth() > 0 && v.getHeight() > 0
                && v.getWidth() == v.getMeasuredWidth() && v.getHeight() == v.getMeasuredHeight();
    }

    private boolean install(Keys route) {
        if (!stage(false)) return false;
        makeButtons();
        pad.measure(exact(plan.w), exact(plan.h));
        watching = true;
        keyboard.addOnAttachStateChangeListener(this);
        slot.addOnAttachStateChangeListener(this);
        original.addOnAttachStateChangeListener(this);
        pad.addOnAttachStateChangeListener(this);
        // Limit even the gutter hitbox to the native side; slot itself may extend over the whole S1.
        slot.addView(pad, new FrameLayout.LayoutParams(plan.w, plan.h, Gravity.TOP | Gravity.LEFT));
        if (revoked || pad.getParent() != slot) return false;
        pad.measure(exact(plan.w), exact(plan.h));
        pad.layout(plan.x, plan.y, plan.x + plan.w, plan.y + plan.h);
        if (!stage(false) || !controlsFit()) return false;
        tree = slot.getViewTreeObserver();
        if (!tree.isAlive()) return false;
        tree.addOnPreDrawListener(this);
        // Commit last. The host panel keeps its parent, index, LayoutParams, listeners and measurement.
        hidOriginal = true;
        original.setVisibility(View.INVISIBLE);
        if (!stage(true) || !controlsFit()) return false;
        actions = route;
        return true;
    }

    /** Compare real, current extents; a slot moving sides needs fresh rows, never an inferred mirror. */
    private boolean stage(boolean hidden) {
        if (revoked || window == null || keyboard.getWindowToken() != window || keyboard.getRootView() != root
                || keyboard.getParent() != keyboardParent || !directSlot(keyboard, slot)
                || original.getParent() != slot || original(slot) != original || original.getWindowToken() != window
                || original.getVisibility() != (hidden ? View.INVISIBLE : View.VISIBLE)
                || !measured(keyboard) || !measured(slot) || !measured(original) || !slot.isShown()
                || !keyboard.isEnabled() || !slot.isEnabled() || !original.isEnabled()
                || keyboard.getWidth() != plan.kw || keyboard.getHeight() != plan.kh
                || slot.getWidth() != plan.sw || slot.getHeight() != plan.sh
                || original.getWidth() != plan.w || original.getHeight() != plan.ph
                || slot.getLayoutTransition() != null || slot.getLayoutAnimation() != null) return false;
        keyboard.getLocationInWindow(kxy); slot.getLocationInWindow(sxy); original.getLocationInWindow(xy);
        if (xy[0] - kxy[0] != plan.panelKx || xy[1] - kxy[1] != plan.panelKy
                || xy[0] - sxy[0] != plan.x || kxy[1] + plan.rows[0].top - sxy[1] != plan.y) return false;
        int wx = xy[0], wy = sxy[1] + plan.y;
        // These window-pixel differences are meaningful only for unscaled, axis-aligned coordinates.
        // Check clipping on the path too: an attached panel need not be visible at these four rows.
        for (View v = original; ; ) {
            if ((v != original && v.getVisibility() != View.VISIBLE) || v.getWindowVisibility() != View.VISIBLE
                    || !(v.getAlpha() > 0f) || !translationOnly(v) || v.getScrollX() != 0 || v.getScrollY() != 0)
                return false;
            v.getLocationInWindow(xy);
            int l = wx - xy[0], t = wy - xy[1], r = l + plan.w, b = t + plan.h;
            if (l < 0 || t < 0 || r > v.getWidth() || b > v.getHeight()
                    || (v.getClipBounds(tmp) && !tmp.contains(l, t, r, b))) return false;
            if (v != original && v instanceof ViewGroup group && group.getClipToPadding()
                    && (l < v.getPaddingLeft() || t < v.getPaddingTop() || r > v.getWidth() - v.getPaddingRight()
                    || b > v.getHeight() - v.getPaddingBottom())) return false;
            ViewParent parent = v.getParent();
            if (!(parent instanceof View ancestor)) break;
            v = ancestor;
        }
        if (!slot.getLocalVisibleRect(tmp) || !tmp.contains(plan.x, plan.y, plan.x + plan.w, plan.y + plan.h)) return false;
        for (int i = 0; i < slot.getChildCount(); i++) {
            View other = slot.getChildAt(i);
            if (other != original && other != pad && (other instanceof Pad || mightCover(other, wx, wy))) return false;
        }
        // A later S1 layer can own touches even if getLocalVisibleRect() reports the entire pad.
        // Consider only direct siblings; do not inspect listeners or descend into host controls.
        int index = keyboard.indexOfChild(slot);
        for (int i = 0; i < keyboard.getChildCount(); i++) {
            View other = keyboard.getChildAt(i);
            if (other != slot && (other.getZ() > slot.getZ() || (other.getZ() == slot.getZ() && i > index))
                    && mightCover(other, wx, wy)) return false;
        }
        return true;
    }

    private boolean mightCover(View other, int wx, int wy) {
        if (other.getVisibility() != View.VISIBLE) return false;
        // Alpha zero is not a touch exclusion. Unknown transformed bounds are not proof of clearance.
        if (!other.isAttachedToWindow() || !other.isLaidOut() || !translationOnly(other)) return true;
        if (other.getWidth() <= 0 || other.getHeight() <= 0) return false;
        other.getLocationInWindow(xy);
        return wx < xy[0] + other.getWidth() && wx + plan.w > xy[0]
                && wy < xy[1] + other.getHeight() && wy + plan.h > xy[1];
    }

    private static boolean translationOnly(View v) {
        Animation a = v.getAnimation();
        if (a != null && (!a.hasEnded() || a.getFillAfter())) return false;
        if (Build.VERSION.SDK_INT >= 29) {
            Matrix m = v.getAnimationMatrix();
            if (m != null && !m.isIdentity()) return false;
        }
        return v.getScaleX() == 1f && v.getScaleY() == 1f && v.getRotation() == 0f
                && v.getRotationX() == 0f && v.getRotationY() == 0f
                && v.getTranslationX() == (int) v.getTranslationX() && v.getTranslationY() == (int) v.getTranslationY();
    }

    private boolean controlsFit() {
        if (pad.getParent() != slot || !measured(pad) || !pad.isShown() || !pad.isEnabled() || !pad.isClickable()
                || pad.getWindowToken() != window || !(pad.getAlpha() > 0f) || !translationOnly(pad)
                || pad.getWidth() != plan.w || pad.getHeight() != plan.h || pad.getChildCount() != buttons.length
                || pad.getScrollX() != 0 || pad.getScrollY() != 0 || !pad.getLocalVisibleRect(tmp)
                || !tmp.contains(0, 0, plan.w, plan.h)
                || (pad.getClipBounds(tmp) && !tmp.contains(0, 0, plan.w, plan.h))) return false;
        pad.getLocationInWindow(xy);
        if (xy[0] != sxy[0] + plan.x || xy[1] != sxy[1] + plan.y) return false;
        for (int i = 0; i < buttons.length; i++) {
            Button v = buttons[i];
            Rect r = plan.cells[i];
            if (v == null || pad.getChildAt(i) != v || !measured(v) || v.getVisibility() != View.VISIBLE
                    || !(v.getAlpha() > 0f) || !v.isEnabled() || !v.isClickable() || !v.getMatrix().isIdentity()
                    || !translationOnly(v) || (i == 9 && !v.isLongClickable())
                    || v.getLeft() != r.left || v.getTop() != r.top || v.getRight() != r.right || v.getBottom() != r.bottom
                    || (v.getClipBounds(tmp) && !tmp.contains(0, 0, r.width(), r.height()))) return false;
        }
        return true;
    }

    private static int exact(int n) { return View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY); }

    /** Only our view is positioned. The next real FrameLayout pass may use padding/foreground insets/RTL. */
    private static final class NumericButton extends Button {
        NumericButton(Context context) { super(context); }

        boolean enforceRegular() {
            boolean changed = false;
            if (!REGULAR.equals(getTypeface())) {
                setTypeface(REGULAR, Typeface.NORMAL);
                changed = true;
            }
            if (getPaint().isFakeBoldText()) {
                getPaint().setFakeBoldText(false);
                changed = true;
            }
            return changed;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            enforceRegular();
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            enforceRegular();
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (enforceRegular()) super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        @Override protected void onConfigurationChanged(Configuration newConfig) {
            super.onConfigurationChanged(newConfig);
            enforceRegular();
        }
    }

    private final class Pad extends FrameLayout {
        final int x, y;
        Pad(Context context, int x, int y) {
            super(context); this.x = x; this.y = y;
            setClickable(true); setFocusable(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            // Host can withdraw its panel between two frames. Decline a NEW gesture at our own
            // boundary so Android can deliver the same DOWN to the host; never replay an event.
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !acceptDown()) return false;
            return super.dispatchTouchEvent(event);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (getTranslationX() != x - getLeft()) setTranslationX(x - getLeft());
            if (getTranslationY() != y - getTop()) setTranslationY(y - getTop());
        }
    }

    private void makeButtons() {
        DisplayMetrics dm = slot.getResources().getDisplayMetrics();
        boolean night = (slot.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        for (int i = 0; i < buttons.length; i++) {
            final String label = LABELS[i]; Rect r = plan.cells[i];
            NumericButton b = (NumericButton) (buttons[i] = new NumericButton(slot.getContext()));
            b.setAllCaps(false); b.setGravity(Gravity.CENTER); b.setSingleLine(true); b.setIncludeFontPadding(false);
            b.setMinWidth(0); b.setMinHeight(0); b.setMinimumWidth(0); b.setMinimumHeight(0);
            b.setPadding(0, 0, 0, 0); b.setStateListAnimator(null); b.setBackgroundTintList(null); b.setFocusable(false);
            b.setText(label); b.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            b.setTextColor(night ? 0xfff2f2f3 : 0xff202124);
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(Math.min(.68f * r.width(), .58f * r.height()),
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, dm)));
            b.enforceRegular();
            GradientDrawable face = new GradientDrawable();
            face.setColor(night ? 0xff414247 : 0xfffafafa); face.setCornerRadius(4f * dm.density);
            face.setStroke(Math.max(1, Math.round(dm.density)), night ? 0xff505156 : 0xffdadce0);
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(night ? 0x44ffffff : 0x22000000), face, null));
            b.setOnClickListener(v -> send(label, false));
            if (i == 9) {
                b.setContentDescription("小数点，长按切换数字区位置");
                b.setOnLongClickListener(v -> { send(label, true); return true; }); // consume UP; no tap after a hold
            } else if (i == 11) b.setContentDescription("退格");
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(r.width(), r.height(), Gravity.LEFT | Gravity.TOP);
            lp.leftMargin = r.left; lp.topMargin = r.top; pad.addView(b, lp);
        }
    }

    private boolean acceptDown() {
        if (revoked || actions == null || Looper.myLooper() != Looper.getMainLooper()) return false;
        try { if (actions.current() && stage(true) && controlsFit()) return true; }
        catch (RuntimeException changedDuringDispatch) { /* hand this DOWN back unchanged */ }
        // Disable and restore immediately; don't change the parent's child array mid-dispatch.
        release(true);
        return false;
    }

    private void send(String label, boolean hold) {
        if (!live()) return;
        try {
            if (hold) actions.swap(); else actions.tap(label);
        } catch (RuntimeException unavailableRoute) {
            remove(); // An action can fail after acting. Never retry or dispatch through another route.
        }
    }

    boolean live() {
        if (Looper.myLooper() != Looper.getMainLooper() || revoked || actions == null) return false;
        try { if (stage(true) && controlsFit()) return true; }
        catch (RuntimeException staleHierarchy) { /* release only what we still own */ }
        remove(); return false;
    }

    @Override public boolean onPreDraw() { live(); return true; }
    @Override public void onViewAttachedToWindow(View v) { }
    @Override public void onViewDetachedFromWindow(View v) { release(true); }

    void remove() {
        revoked = true;
        if (Looper.myLooper() == Looper.getMainLooper()) release(false); else UI.post(() -> release(false));
    }

    private void release(boolean deferUnlink) {
        revoked = true;
        if (cleaned) return;
        cleaned = true; actions = null;
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        tree = null;
        if (watching) {
            keyboard.removeOnAttachStateChangeListener(this); slot.removeOnAttachStateChangeListener(this);
            original.removeOnAttachStateChangeListener(this); pad.removeOnAttachStateChangeListener(this);
        }
        for (Button b : buttons) if (b != null) { b.setOnClickListener(null); b.setOnLongClickListener(null); }
        pad.setVisibility(View.INVISIBLE);
        try {
            if (hidOriginal && original.getParent() == slot && slot.getParent() == keyboard
                    && original.getVisibility() == View.INVISIBLE)
                original.setVisibility(View.VISIBLE); // compare-and-restore; never change a replacement or GONE panel
        } catch (RuntimeException changedDuringRestore) {
            // A synchronous visibility callback can throw after changing the hierarchy. Never write a second time.
        } finally {
            if (deferUnlink) UI.post(this::unlink); else unlink(); // ViewGroup may be traversing its child array
        }
    }

    private void unlink() {
        if (pad.getParent() instanceof ViewGroup parent) {
            try { parent.removeView(pad); } // only this exact owned object
            catch (RuntimeException changedDuringRemoval) { /* no second removal against an unknown/new parent */ }
        }
    }

    private static final class Plan {
        final int kw, kh, sw, sh, panelKx, panelKy, ph, x, y, w, h;
        final Rect[] rows, cells;
        Plan(View k, View s, Rect pk, int x, int y, Rect[] rows, Rect[] cells) {
            kw = k.getWidth(); kh = k.getHeight(); sw = s.getWidth(); sh = s.getHeight();
            panelKx = pk.left; panelKy = pk.top; ph = pk.height(); this.x = x; this.y = y;
            w = pk.width(); h = rows[3].bottom - rows[0].top; this.rows = rows; this.cells = cells;
        }
        static Plan from(View k, View s, View p, Rect[] input) {
            if (input == null || input.length != 4) return null;
            Rect[] rows = new Rect[4];
            for (int i = 0; i < rows.length; i++) {
                if (input[i] == null) return null;
                Rect r = rows[i] = new Rect(input[i]);
                if (r.isEmpty() || r.left < 0 || r.top < 0 || r.right > k.getWidth() || r.bottom > k.getHeight()
                        || (i != 0 && r.top < rows[i-1].bottom)) return null;
            }
            int[] ka = new int[2], sa = new int[2], pa = new int[2];
            k.getLocationInWindow(ka); s.getLocationInWindow(sa); p.getLocationInWindow(pa);
            int l = pa[0] - ka[0], t = pa[1] - ka[1], x = pa[0] - sa[0], py = pa[1] - sa[1];
            Rect pk = new Rect(l, t, l + p.getWidth(), t + p.getHeight());
            if (!new Rect(0, 0, k.getWidth(), k.getHeight()).contains(pk) || x < 0 || py < 0
                    || x + p.getWidth() > s.getWidth() || py + p.getHeight() > s.getHeight()
                    || rows[0].top < pk.top || rows[3].bottom > pk.bottom) return null;
            // Exact 60201 row samples: key_2 (middle), key_4 and key_7 (first column); space supplies Y only.
            // Protect the *third*, unsampled column as well. A panel crossing the letter bank is not side geometry.
            int gap = rows[0].left - rows[1].right;
            if (gap < 0) return null;
            long mainLeft = Math.min(Math.min(rows[1].left, rows[2].left), (long) rows[0].left - gap - rows[0].width());
            long mainRight = Math.max((long) rows[0].right + gap + rows[0].width(), Math.max(
                    rows[1].left + 3L * rows[1].width() + 2L * gap, rows[2].left + 3L * rows[2].width() + 2L * gap));
            boolean panelOnRight = pk.left >= mainRight;
            if (!(pk.right <= mainLeft || panelOnRight)) return null;
            float density = k.getResources().getDisplayMetrics().density;
            if (!Float.isFinite(density) || density <= 0f) return null;
            int min = Math.max(1, (int) Math.ceil(32f * density)); // keep a usable touch floor; only a too-narrow panel shrinks columns
            int[] widths = {rows[0].width(), rows[1].width(), rows[2].width()}; Arrays.sort(widths);
            int gapLimit = Math.min(gap, Math.round(4f * density));
            if (pk.width() < 3L * min) return null;
            Rect[] cells = new Rect[LABELS.length];
            for (int i = 0; i < 4; i++) {
                int natural = i < 3 ? rows[i].width() : widths[1];
                int width = 3L * natural <= pk.width()
                        ? natural
                        : Math.max(min, Math.min(natural, (pk.width() - 2 * gapLimit) / 3));
                if (width < min || 3L * width > pk.width() || rows[i].height() < min) return null;
                int rowGutter = Math.min(gapLimit, (pk.width() - 3 * width) / 2);
                int slack = pk.width() - 3 * width - 2 * rowGutter;
                // Keep the whole custom bank inside the native panel, but use spare room
                // toward the screen-facing edge: left panel => left edge, right panel => right edge.
                int start = panelOnRight ? slack : 0;
                for (int j = 0; j < 3; j++) {
                    int left = start + j * (width + rowGutter);
                    cells[3 * i + j] = new Rect(left, rows[i].top - rows[0].top, left + width, rows[i].bottom - rows[0].top);
                }
            }
            return new Plan(k, s, pk, x, ka[1] + rows[0].top - sa[1], rows, cells);
        }
    }
}
