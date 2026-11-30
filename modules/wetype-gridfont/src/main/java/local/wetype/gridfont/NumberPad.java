package local.wetype.gridfont;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Split Chinese T9 layout using WeType's own geometry and key dispatcher. */
final class NumberPad {
    private static final String HLD = HostProfile.HLD;
    private static final int NATIVE_KEYBOARD_LEFT = 1;
    private static final int NATIVE_KEYBOARD_RIGHT = 2;
    private static final String DELETE_KEY = "⌫";
    private static final String[] LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", DELETE_KEY};
    private static final int[] PRESSED = {android.R.attr.state_pressed};
    private static WeakReference<Binding> active = new WeakReference<>(null);

    private final Entry module;
    private final HostProfile profile;
    private final Class<?> chineseT9;
    private final Method keyboardType, keyboardTypeValue, splitType, preferLeft, getKeyboardGravity;
    private final Field sideMode;
    private final Method getPanel, getContent, alignPanel, configure, attachPanel, panelTouch;
    private final Field keyboardModel;
    private final Method overlayKeyboard, currentKeyboard;
    private final Method getGravity, setGravity;
    private final Field dispatcher, inputModel, lastDeleteStatus;
    private final Method keyPress, functionKey, pendingEmpty;
    private final Constructor<?> textKey, deleteKey;
    private final NumberPadStyle style;
    private final Method keyboardShown, sideChanged, getPanelContainer, readKeyboardData, alignBridge;
    private final Field panelController;
    private final Method keyboardAttached, floatFlow, flowValue;
    private final java.util.WeakHashMap<View, WeakReference<Watch>> watches = new java.util.WeakHashMap<>();
    private Boolean plainSideOverride, lastPreference;
    private ImeInputRoot imeRoot;
    private boolean ready, reportedKeyboardVersionRejected;

    static boolean isActive() {
        Binding binding = active.get();
        return binding != null && binding.visible();
    }

    NumberPad(Entry module, ClassLoader loader, HostProfile profile) throws ReflectiveOperationException {
        this.module = module;
        this.profile = profile;
        HostProfile.Pad names = profile.pad;
        Class<?> selfDrawing = type(loader, "keyboard.selfdraw." + names.drawingView());
        chineseT9 = type(loader, "keyboard.selfdraw.S1ChineseT9Keyboard");
        if (!View.class.isAssignableFrom(selfDrawing) || !selfDrawing.isAssignableFrom(chineseT9)) {
            throw new NoSuchMethodException("Unexpected T9 view hierarchy");
        }
        keyboardType = chineseT9.getMethod("getKeyboardType");
        Class<?> keyboardTypeClass = keyboardType.getReturnType();
        keyboardTypeValue = keyboardTypeClass.getMethod("c");
        getKeyboardGravity = selfDrawing.getMethod("getKeyboardGravity");
        Class<?> sidePreference = type(loader, "utils.E0");
        sideMode = sidePreference.getField("a");
        splitType = sidePreference.getMethod("b", int.class);
        preferLeft = sidePreference.getMethod("c");
        Class<?> controller = type(loader, "alternativet9.a");
        alignPanel = controller.getMethod("e", selfDrawing, Class.forName(names.alignCallback(), false, loader));
        getPanel = controller.getMethod("i");
        if (!ViewGroup.class.isAssignableFrom(getPanel.getReturnType())) {
            throw new NoSuchMethodException("Unexpected alternate panel view");
        }
        getContent = getPanel.getReturnType().getDeclaredMethod("getContainer");
        getContent.setAccessible(true);
        Class<?> keyboardState = type(loader, "model.N");
        keyboardModel = keyboardState.getField("a");
        overlayKeyboard = keyboardState.getMethod(names.overlayKeyboard());
        currentKeyboard = keyboardState.getMethod(names.currentKeyboard());
        Class<?> config = type(loader, "keyboard.selfdraw.bean.KeyboardConfig");
        getGravity = config.getMethod("getGravity");
        setGravity = config.getMethod("setGravity", Integer.class);

        Class<?> keyDispatcher = type(loader, "key.d");
        dispatcher = keyDispatcher.getField("a");
        Class<?> key = Class.forName(names.textKey(), false, loader);
        textKey = key.getConstructor(String.class);
        keyPress = keyDispatcher.getMethod("Q", key);
        Class<?> inputState = type(loader, "model.i0");
        inputModel = inputState.getField("a");
        pendingEmpty = inputState.getMethod(names.pendingEmpty());
        Class<?> deleteParams = type(loader, "keyboard.s$a");
        Class<?> deleteStatus = type(loader, "keyboard.s$b");
        deleteKey = deleteParams.getConstructor(int.class, int.class, deleteStatus);
        lastDeleteStatus = deleteStatus.getField("c");
        functionKey = keyDispatcher.getMethod("O", int.class, Object.class);
        style = new NumberPadStyle(selfDrawing, names.findKey());
        configure = selfDrawing.getDeclaredMethod(names.configure(), config);
        attachPanel = controller.getMethod("a", ViewGroup.class,
                Class.forName(names.actionListener(), false, loader));
        panelTouch = getPanel.getReturnType().getMethod("dispatchTouchEvent", MotionEvent.class);

        HostProfile.LayoutLifecycle lifecycle = profile.layoutLifecycle();
        if (lifecycle != null) {
            Class<?> owner = type(loader, "keyboard.selfdraw." + lifecycle.keyboardOwner());
            keyboardShown = owner.getDeclaredMethod(lifecycle.shown(),
                    attachPanel.getParameterTypes()[1], android.os.Bundle.class);
            sideChanged = chineseT9.getDeclaredMethod(lifecycle.sideChanged());
            getPanelContainer = owner.getDeclaredMethod("getPanelContainer");
            getPanelContainer.setAccessible(true);
            panelController = controller.getField("a");
            keyboardAttached = selfDrawing.getDeclaredMethod("onAttachedToWindow");
            floatFlow = type(loader, "float.h").getDeclaredMethod("h");
            flowValue = floatFlow.getReturnType().getMethod("getValue");
            readKeyboardData = selfDrawing.getDeclaredMethod(lifecycle.readKeyboardData(),
                    type(loader, "keyboard.selfdraw.bean.KeyboardData"));
            alignBridge = controller.getDeclaredMethod(lifecycle.alignBridge(), controller, selfDrawing,
                    alignPanel.getParameterTypes()[1], int.class, Object.class);
        } else {
            keyboardShown = sideChanged = getPanelContainer = readKeyboardData = alignBridge = null;
            panelController = null;
            keyboardAttached = floatFlow = flowValue = null;
        }
    }

    void installHooks() {
        if (keyboardShown != null) {
            // These are the actual 59201 callers of the configuration and alignment hooks.
            module.deoptimize(readKeyboardData);
            module.deoptimize(alignBridge);
            module.deoptimize(keyboardShown);
            module.deoptimize(sideChanged);
            for (Method event : new Method[]{keyboardAttached, keyboardShown, sideChanged}) {
                module.hook(event).intercept(chain -> {
                    Object result = chain.proceed();
                    Object keyboard = chain.getThisObject();
                    // A NORMAL S1 never passes E0.b() and its XML has no panel_container.
                    if (chineseT9.isInstance(keyboard)) reconcileNativePanel((View) keyboard);
                    return result;
                });
            }
        }
        module.hook(configure).intercept(chain -> {
            if (!applies(chain.getThisObject())) return chain.proceed();
            Object config = chain.getArg(0);
            Integer previous;
            try {
                previous = (Integer) getGravity.invoke(config);
                boolean keyboardOnLeft = (boolean) preferLeft.invoke(sideMode.get(null));
                setGravity.invoke(config, keyboardOnLeft ? NATIVE_KEYBOARD_LEFT : NATIVE_KEYBOARD_RIGHT);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return chain.proceed();
            }
            try {
                return chain.proceed();
            } finally {
                try {
                    setGravity.invoke(config, previous);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Native view has already copied its layout configuration.
                }
            }
        });
        module.hook(alignPanel).intercept(chain -> {
            Object keyboard = chain.getArg(0);
            if (!applies(keyboard)) {
                if (keyboardShown == null) clearBinding();
                return chain.proceed();
            }
            Object result = chain.proceed();
            if (keyboardShown == null) mount(chain.getThisObject(), (View) keyboard);
            else reconcileNativePanel((View) keyboard);
            return result;
        });
        if (keyboardShown == null) {
            module.hook(attachPanel).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    Object keyboard = selectedKeyboard();
                    if (applies(keyboard)) alignPanel.invoke(chain.getThisObject(), keyboard, null);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Log.w("WeTypeSplit", "Could not place WeType number pad", e);
                }
                return result;
            });
        }
        module.hook(panelTouch).intercept(chain -> {
            Binding binding = active.get();
            if (binding == null || binding.panel != chain.getThisObject() || !binding.visible()) {
                return chain.proceed();
            }
            // The native candidate pane normally interprets drags as handwriting.
            MotionEvent event = MotionEvent.obtain((MotionEvent) chain.getArg(0));
            try {
                event.offsetLocation(binding.panel.getScrollX() - binding.keys.getLeft(),
                        binding.panel.getScrollY() - binding.keys.getTop());
                binding.keys.dispatchTouchEvent(event);
                return true;
            } finally {
                event.recycle();
            }
        });
        ready = true;
        if (profile == HostProfile.V59201) {
            try {
                // Install independently of all private S1 lifecycle events. Optional: a service
                // binding failure must leave the existing layout hooks usable (also on 55206).
                imeRoot = ImeInputRoot.resolve(chineseT9.getClassLoader(), chineseT9, profile,
                        this::reconcileNativePanel, this::retireOutsideImeRoot);
                imeRoot.install(module);
                Log.i("WeTypeSplit", "IME entry 2.7.3: REGISTERED");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                imeRoot = null;
                Log.i("WeTypeSplit", "IME entry 2.7.3: REGISTRATION_UNAVAILABLE");
            }
        }
    }

    private boolean inImeRoot(View keyboard) { return imeRoot == null || imeRoot.permits(keyboard); }

    /** The host caches its container field: identity alone no longer proves ownership after reparenting. */
    private boolean ownsNativePanel(View keyboard, View panel) {
        if (profile != HostProfile.V59201) return true;
        if (panel == null || !inImeRoot(panel)) return false;
        for (android.view.ViewParent p = panel.getParent(); p != null; p = p.getParent())
            if (p == keyboard) return true;
        return false;
    }

    private void retireOutsideImeRoot() {
        for (View keyboard : new java.util.ArrayList<>(watches.keySet())) {
            if (keyboard == null || inImeRoot(keyboard)) continue;
            WeakReference<Watch> ref = watches.remove(keyboard);
            Watch w = ref == null ? null : ref.get();
            if (w == null) continue;
            w.retired = true;
            keyboard.removeOnAttachStateChangeListener(w);
            if (w.observer != null && w.observer.isAlive()) w.observer.removeOnPreDrawListener(w);
            w.observer = null; w.dropPlain(false); w.dropNative();
        }
    }

    private boolean applies(Object keyboard) {
        if (!ready || !chineseT9.isInstance(keyboard)) return false;
        try {
            View keyboardView = (View) keyboard;
            return inImeRoot(keyboardView) && keyboardView.getLayoutDirection() == View.LAYOUT_DIRECTION_LTR
                    && Entry.supportsVersion(keyboardView.getContext(), profile)
                    && (boolean) splitType.invoke(sideMode.get(null), keyboardTypeValue.invoke(keyboardType.invoke(keyboard)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private Object selectedKeyboard() throws ReflectiveOperationException {
        Object model = keyboardModel.get(null);
        Object selected = overlayKeyboard.invoke(model);
        if (profile == HostProfile.V59201 && selected instanceof View v
                && (!v.isAttachedToWindow() || !v.isShown())) selected = null;
        return selected == null ? currentKeyboard.invoke(model) : selected;
    }

    /** Called by real S1 attach/show/side events, even when the native split predicate is false. */
    private void reconcileNativePanel(View keyboard) {
        if (!ready || Looper.myLooper() != Looper.getMainLooper() || !chineseT9.isInstance(keyboard) || !inImeRoot(keyboard)) return;
        WeakReference<Watch> ref = watches.get(keyboard);
        Watch w = ref == null ? null : ref.get();
        if (w == null) {
            if (!Entry.supportsVersion(keyboard.getContext(), profile)) {
                if (!reportedKeyboardVersionRejected) {
                    reportedKeyboardVersionRejected = true;
                    Log.i("WeTypeSplit", "IME entry 2.7.3: KEYBOARD_VERSION_REJECTED");
                }
                return;
            }
            w = new Watch(keyboard);
            watches.put(keyboard, new WeakReference<>(w));
            keyboard.addOnAttachStateChangeListener(w);
            w.note(Phase.WATCH_INSTALLED);
        }
        if (keyboard.isAttachedToWindow()) w.observe();
    }

    // Fixed layout phases only: no user data, keyboard content, window dimensions or per-key logging.
    private enum Phase { WATCH_INSTALLED, PRE_DRAW_ENTERED, NOT_CURRENT, TEMPLATE_TRANSITION, FLOATING,
        KEY_BOUNDS, SLOT_OR_SIZE, WAIT_NATIVE_PANEL, NATIVE_GEOMETRY, NORMAL_ATTACHED, HOST_UNAVAILABLE }

    private final class Watch implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener,
            PlainT9Pane.Actions {
        final View keyboard;
        final int[] rows = new int[NumberPadStyle.LAYOUT_SIZE];
        ViewTreeObserver observer;
        PlainT9Pane plain;
        int reported;
        boolean retired;
        Watch(View keyboard) { this.keyboard = keyboard; }
        void note(Phase phase) {
            int bit = 1 << phase.ordinal();
            if ((reported & bit) != 0) return;
            reported |= bit; // one message per fixed phase per S1 instance, never per frame/keypress
            Log.i("WeTypeSplit", "S1 layout: " + phase.name());
        }
        void observe() {
            if (retired) return;
            ViewTreeObserver tree = keyboard.getViewTreeObserver();
            if (tree != observer && tree.isAlive()) {
                if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
                observer = tree; observer.addOnPreDrawListener(this);
                keyboard.invalidate();
            }
        }
        void dropPlain(boolean detaching) {
            if (plain != null) { plain.release(detaching); plain = null; }
        }
        void dropNative() {
            Binding b = active.get();
            if (b != null && b.keyboard == keyboard) b.remove();
        }
        boolean selected() throws ReflectiveOperationException {
            return inImeRoot(keyboard) && keyboard.isAttachedToWindow() && keyboard.isShown()
                    && keyboard.getLayoutDirection() == View.LAYOUT_DIRECTION_LTR && selectedKeyboard() == keyboard;
        }
        boolean nativeSplit() throws ReflectiveOperationException {
            return (boolean)splitType.invoke(sideMode.get(null), keyboardTypeValue.invoke(keyboardType.invoke(keyboard)));
        }
        boolean docked() throws ReflectiveOperationException {
            return Boolean.FALSE.equals(flowValue.invoke(floatFlow.invoke(null)));
        }
        boolean side() throws ReflectiveOperationException {
            boolean preference = (boolean)preferLeft.invoke(sideMode.get(null));
            if (lastPreference != null && lastPreference != preference) plainSideOverride = null;
            lastPreference = preference;
            return plainSideOverride != null ? plainSideOverride : preference;
        }
        @Override public boolean onPreDraw() {
            // Event driven: never post a timer or request another draw just to poll model.N.
            // Initial geometry, model replacement and host panel insertion can settle on different frames.
            if (retired) return true; // removal can race a TreeObserver listener snapshot on the same thread
            note(Phase.PRE_DRAW_ENTERED);
            try {
                if (!selected()) { dropPlain(false); dropNative(); note(Phase.NOT_CURRENT); return true; }
                Object container = getPanelContainer.invoke(keyboard);
                if (!nativeSplit()) {
                    dropNative();
                    if (container != null) { dropPlain(false); note(Phase.TEMPLATE_TRANSITION); return true; }
                    if (!docked()) { dropPlain(false); note(Phase.FLOATING); return true; }
                    if (!style.readRows(keyboard, 0, keyboard.getHeight(), rows)) {
                        dropPlain(false); note(Phase.KEY_BOUNDS); return true;
                    }
                    PlainT9Pane next = PlainT9Pane.place(plain, keyboard, rows, side(), style.readSkin(keyboard), this);
                    if (next == null) { dropPlain(false); note(Phase.SLOT_OR_SIZE); }
                    else { plain = next; note(Phase.NORMAL_ATTACHED); }
                } else {
                    dropPlain(false);
                    if (container == null) { dropNative(); note(Phase.TEMPLATE_TRANSITION); return true; }
                    Object controller = panelController.get(null);
                    ViewGroup panel = (ViewGroup)getPanel.invoke(controller);
                    if (panel == null || panel.getParent() != container || !ownsNativePanel(keyboard, panel) || !panel.isShown()) {
                        dropNative(); note(Phase.WAIT_NATIVE_PANEL); return true;
                    }
                    mount(controller, keyboard);
                    Binding b = active.get();
                    if (b == null || b.keyboard != keyboard) note(Phase.NATIVE_GEOMETRY);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                dropPlain(false); dropNative();
                note(Phase.HOST_UNAVAILABLE);
            }
            return true;
        }
        @Override public void onViewAttachedToWindow(View v) { observe(); }
        @Override public void onViewDetachedFromWindow(View v) {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null; dropPlain(true);
            // The View retains its attach listener if the host caches and reuses this S1.
        }
        boolean dispatchable(PlainT9Pane p) throws ReflectiveOperationException {
            return p == plain && p.live() && selected() && !nativeSplit() && docked()
                    && getPanelContainer.invoke(keyboard) == null;
        }
        @Override public void press(PlainT9Pane p, String label) {
            try { if (dispatchable(p)) emitKey(label); }
            catch (ReflectiveOperationException | RuntimeException ignored) { /* stale keyboard */ }
        }
        @Override public void flip(PlainT9Pane p) {
            try { if (dispatchable(p)) { plainSideOverride = !side(); keyboard.invalidate(); } }
            catch (ReflectiveOperationException | RuntimeException ignored) { /* stale keyboard */ }
        }
    }

    private void mount(Object controller, View keyboard) {
        try {
            ViewGroup panel = (ViewGroup) getPanel.invoke(controller);
            Binding previous = active.get();
            boolean mine = previous != null && previous.keyboard == keyboard && previous.panel == panel;
            if (panel == null || !ownsNativePanel(keyboard, panel)) { if (mine) previous.remove(); return; }
            if (!(panel.getLayoutParams() instanceof FrameLayout.LayoutParams params) || panel.getParent() == null
                    || (profile == HostProfile.V59201 && (panel.getWidth() <= 0 || panel.getHeight() <= 0))) {
                if (mine) previous.remove();
                return;
            }
            int panelSide = Gravity.getAbsoluteGravity(params.gravity, panel.getLayoutDirection())
                    & Gravity.HORIZONTAL_GRAVITY_MASK;
            int keyboardSide = (int) getKeyboardGravity.invoke(keyboard);
            boolean padOnRight = panelSide == Gravity.RIGHT;
            if (!(padOnRight && keyboardSide == NATIVE_KEYBOARD_LEFT)
                    && !(panelSide == Gravity.LEFT && keyboardSide == NATIVE_KEYBOARD_RIGHT)) {
                if (mine) previous.remove();
                return;
            }
            if (mine && previous.keys.padOnRight == padOnRight && previous.keys.getParent() == panel
                    && previous.content.getParent() == panel && panel.getParent() == previous.owner) return;
            View content = (View) getContent.invoke(panel);
            if (content == null || content.getParent() != panel) { if (mine) previous.remove(); return; }
            clearBinding();
            Binding binding = new Binding(panel, content, keyboard, padOnRight);
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            // The native candidate pane reserves vertical padding for its own frame and shadow.
            // Let the number pad reach the first and last native key edges.
            size.topMargin = -panel.getPaddingTop();
            size.bottomMargin = -panel.getPaddingBottom();
            panel.setClipToPadding(false);
            panel.addView(binding.keys, size);
            binding.observer = panel.getViewTreeObserver();
            binding.observer.addOnPreDrawListener(binding);
            panel.addOnAttachStateChangeListener(binding);
            keyboard.addOnAttachStateChangeListener(binding);
            panel.addOnLayoutChangeListener(binding);
            content.setVisibility(View.INVISIBLE);
            active = new WeakReference<>(binding);
            Log.i("WeTypeSplit", "Native split number pad mounted for " + profile.versionCode);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("WeTypeSplit", "Could not mount WeType number pad", e);
        }
    }

    private static void clearBinding() {
        Binding binding = active.get();
        if (binding != null) binding.remove();
    }

    private void send(Binding binding, String label) {
        if (active.get() != binding || !binding.visible() || !applies(binding.keyboard)) return;
        emitKey(label);
    }

    private void emitKey(String label) {
        try {
            Object nativeDispatcher = dispatcher.get(null);
            if (DELETE_KEY.equals(label)) {
                int target = (boolean) pendingEmpty.invoke(inputModel.get(null)) ? 2 : 1;
                functionKey.invoke(nativeDispatcher, 1, deleteKey.newInstance(target, 1, lastDeleteStatus.get(null)));
            } else {
                keyPress.invoke(nativeDispatcher, textKey.newInstance(label));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("WeTypeSplit", "WeType number pad key failed");
        }
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(HLD + name, false, loader);
    }

    private final class Binding implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener,
            ViewTreeObserver.OnPreDrawListener {
        final ViewGroup panel;
        final android.view.ViewParent owner;
        final View content, keyboard;
        final PadGrid keys;
        final int savedVisibility;
        final boolean savedClipToPadding;
        ViewTreeObserver observer;

        Binding(ViewGroup panel, View content, View keyboard, boolean padOnRight) {
            this.panel = panel;
            this.owner = panel.getParent();
            this.content = content;
            this.keyboard = keyboard;
            savedVisibility = content.getVisibility();
            savedClipToPadding = panel.getClipToPadding();
            keys = new PadGrid(this, padOnRight);
        }

        boolean visible() {
            if (!inImeRoot(keyboard) || !ownsNativePanel(keyboard, panel) || !keys.isAttachedToWindow() || !keys.isShown() || !keyboard.isShown()
                    || panel.getParent() != owner || keys.getParent() != panel) return false;
            try {
                return selectedKeyboard() == keyboard;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return false;
            }
        }

        void remove() {
            if (active.get() != this) return;
            active.clear();
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            else panel.getViewTreeObserver().removeOnPreDrawListener(this);
            panel.removeOnAttachStateChangeListener(this);
            keyboard.removeOnAttachStateChangeListener(this);
            panel.removeOnLayoutChangeListener(this);
            if (keys.getParent() == panel) panel.removeView(keys);
            panel.setClipToPadding(savedClipToPadding);
            content.setVisibility(savedVisibility);
        }

        @Override public boolean onPreDraw() {
            if (active.get() == this && keys.isShown() && keyboard.isShown()) keys.refresh();
            return true;
        }

        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (!panel.isAttachedToWindow() || !keyboard.isAttachedToWindow()) remove();
            });
        }

        @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                int oldL, int oldT, int oldR, int oldB) {
            if (!applies(keyboard)) remove();
        }
    }

    private final class PadGrid extends ViewGroup {
        private final Binding binding;
        private final int[] rows = new int[NumberPadStyle.LAYOUT_SIZE];
        private final int[] measuredRows = new int[NumberPadStyle.LAYOUT_SIZE];
        private final int[] keyboardPosition = new int[2];
        private final int[] gridPosition = new int[2];
        private final int fallbackGap;
        private final boolean padOnRight;
        private boolean nativeRows;
        private NumberPadStyle.Skin skin;

        PadGrid(Binding binding, boolean padOnRight) {
            super(binding.panel.getContext());
            this.binding = binding;
            this.padOnRight = padOnRight;
            setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            fallbackGap = Math.max(1, Math.round(getResources().getDisplayMetrics().density * 4));
            Typeface typeface;
            try {
                typeface = Typeface.createFromAsset(binding.keyboard.getContext().getAssets(), "fonts/WE-Regular.ttf");
            } catch (RuntimeException e) {
                typeface = Typeface.DEFAULT;
            }
            for (String label : LABELS) {
                Button key = new Button(getContext(), null, 0);
                key.setText(label);
                key.setContentDescription(DELETE_KEY.equals(label) ? "退格" : ".".equals(label) ? "小数点" : label);
                key.setGravity(Gravity.CENTER);
                key.setTypeface(typeface);
                key.setIncludeFontPadding(false);
                key.setStateListAnimator(null);
                key.setElevation(0);
                key.setTranslationZ(0);
                key.setBackgroundTintList(null);
                key.setPadding(0, 0, 0, 0);
                key.setFocusable(false);
                key.setOnClickListener(view -> send(binding, label));
                addView(key, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            }
            applySkin(NumberPadStyle.Skin.fallback(getContext()));
        }

        private void applySkin(NumberPadStyle.Skin value) {
            if (value == null || value.equals(skin)) return;
            skin = value;
            ColorStateList colors = new ColorStateList(new int[][]{PRESSED, new int[0]},
                    new int[]{skin.pressedTextColor(), skin.textColor()});
            for (int i = 0; i < getChildCount(); i++) {
                Button key = (Button) getChildAt(i);
                key.setTextSize(TypedValue.COMPLEX_UNIT_PX, skin.textSize());
                key.setTextColor(colors);
                key.setBackground(new NumberPadStyle.KeyBackground(skin));
            }
        }

        void refresh() {
            FrameLayout.LayoutParams size = (FrameLayout.LayoutParams) getLayoutParams();
            int topMargin = -binding.panel.getPaddingTop();
            int bottomMargin = -binding.panel.getPaddingBottom();
            if (size.topMargin != topMargin || size.bottomMargin != bottomMargin) {
                size.topMargin = topMargin;
                size.bottomMargin = bottomMargin;
                setLayoutParams(size);
            }
            binding.keyboard.getLocationInWindow(keyboardPosition);
            getLocationInWindow(gridPosition);
            boolean valid = style.readRows(binding.keyboard, keyboardPosition[1] - gridPosition[1],
                    getHeight(), measuredRows);
            if (valid != nativeRows || (valid && !Arrays.equals(rows, measuredRows))) {
                nativeRows = valid;
                if (valid) System.arraycopy(measuredRows, 0, rows, 0, rows.length);
                requestLayout();
            }
            applySkin(style.readSkin(binding.keyboard));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(width, height);
            placeKeys(width, height, true);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            placeKeys(right - left, bottom - top, false);
        }

        private void placeKeys(int width, int height, boolean measure) {
            int columnGap = Math.min(width / 4, nativeRows ? rows[NumberPadStyle.COLUMN_GAP] : fallbackGap);
            int maxKeyWidth = (width - 2 * columnGap) / 3;
            int keyWidth = Math.min(maxKeyWidth, nativeRows ? rows[NumberPadStyle.KEY_WIDTH] : width / 5);
            int firstKeyLeft = padOnRight ? width - 3 * keyWidth - 2 * columnGap : 0;
            int start = Math.min(height, binding.panel.getPaddingTop());
            int end = Math.max(start, height - binding.panel.getPaddingBottom());
            int rowGap = Math.min(fallbackGap, (end - start) / 8);
            int usableHeight = end - start - 3 * rowGap;
            boolean exact = nativeRows && rows[7] <= height;
            for (int row = 0; row < 4; row++) {
                int top = exact ? rows[row * 2] : start + row * rowGap + usableHeight * row / 4;
                int bottom = exact ? rows[row * 2 + 1] : start + row * rowGap + usableHeight * (row + 1) / 4;
                for (int col = 0; col < 3; col++) {
                    int left = firstKeyLeft + col * (keyWidth + columnGap);
                    int right = left + keyWidth;
                    View key = getChildAt(row * 3 + col);
                    if (measure) {
                        key.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY));
                    } else {
                        key.layout(left, top, right, bottom);
                    }
                }
            }
        }
    }
}
