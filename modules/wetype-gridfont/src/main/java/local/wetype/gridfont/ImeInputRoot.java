package local.wetype.gridfont;

import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/** An independent discovery path for 59201, scoped to the actual IME input subtree.
 * WxHldService.onCreateInputView returns its field A, including on reuse. No app decor,
 * editor, view text, accessibility, input connection or keyboard model is used to find S1. */
final class ImeInputRoot {
    private static final int MAX_VIEWS_PER_LAYOUT = 1536;
    private final Class<?> s1;
    private final HostProfile profile;
    private final Consumer<View> found;
    private final Runnable changed;
    private final Field input;
    private final Method create, start, show, finish, hide, destroy;
    private WeakReference<Object> owner = new WeakReference<>(null);
    private final java.util.WeakHashMap<Object, Boolean> superseded = new java.util.WeakHashMap<>();
    private Root current;
    private boolean installed, authoritative;
    private int messages;
    private enum Event { SERVICE_CREATE, SERVICE_START, SERVICE_SHOW, NO_INPUT_ROOT, VERSION_REJECTED,
        INPUT_ROOT_BOUND, ROOT_NOT_ATTACHED, ROOT_NOT_SHOWN, WAITING_FOR_S1, SCAN_LIMIT, OTHER_S1_LOADER,
        S1_FOUND, CALLBACK_UNAVAILABLE }

    static ImeInputRoot resolve(ClassLoader loader, Class<?> keyboard, HostProfile profile,
            Consumer<View> found, Runnable changed) throws ReflectiveOperationException {
        if (profile != HostProfile.V59201) throw new IllegalArgumentException("Unsupported IME root profile");
        Class<?> service = Class.forName(HostProfile.HLD + "WxHldService", false, loader);
        if (!InputMethodService.class.isAssignableFrom(service)) throw new NoSuchMethodException("IME service base");
        return new ImeInputRoot(service, keyboard, profile, found, changed);
    }
    private ImeInputRoot(Class<?> service, Class<?> keyboard, HostProfile profile,
            Consumer<View> found, Runnable changed) throws ReflectiveOperationException {
        this.profile = profile; this.s1 = keyboard; this.found = found; this.changed = changed;
        input = service.getDeclaredField("A");
        if (!ViewGroup.class.isAssignableFrom(input.getType())) throw new NoSuchFieldException("IME input root type");
        input.setAccessible(true);
        create = service.getDeclaredMethod("onCreateInputView");
        start = service.getDeclaredMethod("onStartInputView", EditorInfo.class, boolean.class);
        show = service.getDeclaredMethod("onWindowShown");
        finish = service.getDeclaredMethod("onFinishInputView", boolean.class);
        hide = service.getDeclaredMethod("onWindowHidden");
        destroy = service.getDeclaredMethod("onDestroy");
        if (create.getReturnType() != View.class) throw new NoSuchMethodException("IME input root return type");
    }
    void install(Entry module) {
        for (Method m : new Method[]{create, start, show, finish, hide, destroy}) {
            module.hook(m).intercept(chain -> {
                Object result = chain.proceed(); // exactly once; never read args (including EditorInfo)
                if (!installed || Looper.myLooper() != Looper.getMainLooper()) return result;
                try {
                    Object service = chain.getThisObject();
                    if (superseded.containsKey(service)) return result;
                    if (m == finish || m == hide || m == destroy) {
                        if (owner.get() == service) replace(null);
                        if (m == destroy) superseded.put(service, true);
                    } else {
                        note(m == create ? Event.SERVICE_CREATE : m == start ? Event.SERVICE_START : Event.SERVICE_SHOW);
                        Object candidate = m == create ? result : input.get(service);
                        if (!(candidate instanceof ViewGroup root)) {
                            if (owner.get() == service) replace(null);
                            note(Event.NO_INPUT_ROOT);
                        } else if (current != null && owner.get() == service && current.view.get() == root) {
                            current.start();
                        } else if (Entry.supportsVersion(root.getContext(), profile)) {
                            Object previousService = owner.get();
                            if (previousService != null && previousService != service) superseded.put(previousService, true);
                            owner = new WeakReference<>(service);
                            authoritative = true;
                            replace(root);
                        } else {
                            if (owner.get() == service) replace(null);
                            note(Event.VERSION_REJECTED);
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) { note(Event.CALLBACK_UNAVAILABLE); }
                return result;
            });
        }
        installed = true;
    }
    // Before a verified service supplies an input root, retain the pre-existing host hooks.
    // Once it does, stale model entries from another root can never take ownership or dispatch.
    boolean permits(View view) {
        if (!authoritative) return true;
        View root = current == null ? null : current.view.get();
        if (root == null || !root.isAttachedToWindow()) return false;
        for (View v = view; v != null;) {
            if (v == root) return true;
            ViewParent p = v.getParent(); v = p instanceof View parent ? parent : null;
        }
        return false;
    }
    private void replace(ViewGroup next) {
        Root previous = current;
        current = next == null ? null : new Root(next);
        if (previous != null) previous.dispose();
        changed.run(); // clear old pane/matrix even if its old root remains attached
        if (current != null) {
            next.addOnAttachStateChangeListener(current);
            note(Event.INPUT_ROOT_BOUND); current.start();
        }
    }
    private void note(Event e) {
        int bit = 1 << e.ordinal();
        if ((messages & bit) != 0) return;
        messages |= bit;
        Log.i("WeTypeSplit", "IME entry 2.7.3: " + e.name());
    }
    private final class Root implements View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalLayoutListener {
        final WeakReference<ViewGroup> view;
        ViewTreeObserver observer;
        Root(ViewGroup root) { view = new WeakReference<>(root); }
        void start() {
            ViewGroup root = view.get();
            if (current != this || root == null) return;
            if (!root.isAttachedToWindow()) { note(Event.ROOT_NOT_ATTACHED); return; }
            ViewTreeObserver tree = root.getViewTreeObserver();
            if (tree != observer && tree.isAlive()) {
                stopObserving(); observer = tree; tree.addOnGlobalLayoutListener(this);
            }
            scan(root);
        }
        void stopObserving() {
            if (observer != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
            observer = null;
        }
        void dispose() {
            stopObserving(); ViewGroup root = view.get();
            if (root != null) root.removeOnAttachStateChangeListener(this);
        }
        @Override public void onViewAttachedToWindow(View v) { start(); }
        @Override public void onViewDetachedFromWindow(View v) { stopObserving(); }
        @Override public void onGlobalLayout() {
            ViewGroup root = view.get();
            if (current == this && root != null && root.isAttachedToWindow()) scan(root);
        }
        private void scan(ViewGroup root) {
            try { discover(root); }
            catch (RuntimeException ignored) { note(Event.CALLBACK_UNAVAILABLE); }
        }
        private void discover(ViewGroup root) {
            if (!root.isShown()) { note(Event.ROOT_NOT_SHOWN); return; }
            // Only on service/real layout changes, bounded breadth-first; no timers, per-frame
            // full-tree scans, text, IDs inferred by name, or replacing host hierarchy listeners.
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
            int inspected = 1; boolean any = false, truncated = false;
            while (!queue.isEmpty() && current == this) {
                View v = queue.removeFirst();
                if (v.getVisibility() != View.VISIBLE) continue;
                if (s1.isInstance(v)) {
                    any = true; note(Event.S1_FOUND); found.accept(v); continue;
                }
                if (v.getClass().getName().equals(s1.getName())) note(Event.OTHER_S1_LOADER);
                if (!(v instanceof ViewGroup g)) continue;
                int count = g.getChildCount();
                for (int i = 0; i < count; i++) {
                    if (inspected >= MAX_VIEWS_PER_LAYOUT) { truncated = true; break; }
                    inspected++;
                    View child = g.getChildAt(i);
                    if (child != null && child.getVisibility() == View.VISIBLE) queue.addLast(child);
                }
            }
            if (!any) note(truncated ? Event.SCAN_LIMIT : Event.WAITING_FOR_S1);
        }
    }
}
