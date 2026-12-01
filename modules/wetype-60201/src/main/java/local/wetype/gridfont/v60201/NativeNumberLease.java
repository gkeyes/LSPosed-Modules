package local.wetype.gridfont.v60201;

import android.animation.LayoutTransition;
import android.graphics.Rect;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** Owns one staged S4 clip. Only commits after Android lays it out inside the checked host side. */
final class NativeNumberLease implements View.OnAttachStateChangeListener {
    interface Region { NativeNumberHostRegion.Figure capture(View ownClip, boolean originalHidden); }
    interface Validator { boolean fits(NativeNumberClip clip, NativeNumberHostRegion.Figure figure); }
    interface StartHit { boolean contains(NativeNumberClip clip, float x, float y); }

    private final FrameLayout slot;
    private final View original;
    private final NativeNumberClip clip;
    private final Region region;
    private final Validator validator;
    private boolean closed, published, hidOriginal;

    private NativeNumberLease(FrameLayout slot, View original, NativeNumberClip clip,
                              Region region, Validator validator) {
        this.slot = slot;
        this.original = original;
        this.clip = clip;
        this.region = region;
        this.validator = validator;
    }

    /** Publish is a separate, explicit call; this doesn't touch the real candidate panel. */
    static NativeNumberLease stage(FrameLayout slot, NativeNumberProbe.Prepared data,
                                   Region region, Validator validator, StartHit startHit) {
        if (Looper.myLooper() != Looper.getMainLooper() || slot == null || data == null
                || region == null || validator == null || slot.isInLayout() || !slot.isAttachedToWindow()) return null;
        NativeNumberLease lease = null;
        try {
            var figure = region.capture(null, false);
            Rect box = data.placement().clip();
            if (figure == null || !figure.side().contains(box)) return null;
            NativeNumberClip clip = new NativeNumberClip(data);
            // It must be VISIBLE for Android's actual clipping/measurement check, but the pending
            // clip emits no draw/accessibility/touch until publish(). Keep the original visible.
            clip.setShownForLease(false);
            lease = new NativeNumberLease(slot, figure.original(), clip, region, validator);
            NativeNumberLease owner = lease;
            if (startHit != null) clip.setTouchOwner(new NativeNumberClip.TouchOwner() {
                @Override public boolean live() { return owner.live(); }
                @Override public boolean startsOnNativeKey(float x, float y) { return startHit.contains(clip, x, y); }
                @Override public void revoke() { owner.close(); }
            });
            slot.addOnAttachStateChangeListener(lease);
            figure.original().addOnAttachStateChangeListener(lease);
            clip.addOnAttachStateChangeListener(lease);
            var attrs = new FrameLayout.LayoutParams(box.width(), box.height(), Gravity.LEFT | Gravity.TOP);
            attrs.leftMargin = Math.subtractExact(Math.subtractExact(box.left, figure.slotX()), slot.getPaddingLeft());
            attrs.topMargin = Math.subtractExact(Math.subtractExact(box.top, figure.slotY()), slot.getPaddingTop());
            changeOwnedChild(slot, true, () -> slot.addView(clip, attrs));
            if (!lease.closed && clip.getParent() == slot && figure.original().getParent() == slot) return lease;
        } catch (RuntimeException | LinkageError unavailable) { /* host changed during staging */ }
        if (lease != null) lease.close();
        return null;
    }

    boolean belongs(FrameLayout currentSlot, View currentOriginal) {
        return !closed && slot == currentSlot && original == currentOriginal;
    }

    /** Called from the active root's pre-draw, after it has already confirmed keyboard ownership. */
    boolean publish() {
        if (closed) return false;
        if (published) return live();
        if (!clip.isLaidOut()) return false; // keep the stock panel until the next pass
        if (!verify(false)) { close(); return false; }
        try {
            hidOriginal = true; // install the visibility lease before invoking callback-capable code
            changeOwnedChild(slot, false, () -> original.setVisibility(View.INVISIBLE));
            if (!verify(true)) { close(); return false; }
            clip.setShownForLease(true);
            published = true;
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            close();
            return false;
        }
    }

    boolean live() {
        if (!published || closed) return false;
        if (verify(true)) return true;
        close();
        return false;
    }

    boolean closed() { return closed; }

    private boolean verify(boolean hidden) {
        try {
            if (closed || clip.getParent() != slot || original.getParent() != slot
                    || original.getVisibility() != (hidden ? View.INVISIBLE : View.VISIBLE)) return false;
            var figure = region.capture(clip, hidden);
            return figure != null && figure.original() == original && validator.fits(clip, figure) && !closed;
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        published = false;
        clip.setShownForLease(false);
        slot.removeOnAttachStateChangeListener(this);
        clip.removeOnAttachStateChangeListener(this);
        original.removeOnAttachStateChangeListener(this);
        // Don't resurrect a view removed or hidden differently by the host.
        if (hidOriginal && original.getParent() == slot && NativeNumberHostRegion.original(slot) == original
                && original.getVisibility() == View.INVISIBLE) {
            changeOwnedChild(slot, true, () -> original.setVisibility(View.VISIBLE));
        }
        if (clip.getParent() == slot) {
            // Close can run in a layout/attach callback. The clip is already nonvisual and inert.
            new android.os.Handler(Looper.getMainLooper()).post(() -> {
                if (clip.getParent() == slot) changeOwnedChild(slot, false, () -> slot.removeView(clip));
            });
        }
    }

    private static void changeOwnedChild(FrameLayout parent, boolean showing, Runnable operation) {
        LayoutTransition transition = parent.getLayoutTransition();
        if (transition == null || transition.isRunning()) { operation.run(); return; }
        int own = showing ? LayoutTransition.APPEARING : LayoutTransition.DISAPPEARING;
        int siblings = showing ? LayoutTransition.CHANGE_APPEARING : LayoutTransition.CHANGE_DISAPPEARING;
        boolean ownEnabled = transition.isTransitionTypeEnabled(own);
        boolean siblingsEnabled = transition.isTransitionTypeEnabled(siblings);
        try {
            if (ownEnabled) transition.disableTransitionType(own);
            if (siblingsEnabled) transition.disableTransitionType(siblings);
            operation.run();
        } finally {
            if (siblingsEnabled) transition.enableTransitionType(siblings);
            if (ownEnabled) transition.enableTransitionType(own);
        }
    }

    @Override public void onViewAttachedToWindow(View v) { }
    @Override public void onViewDetachedFromWindow(View v) { close(); }
}
