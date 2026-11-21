package local.wetype.gridfont;

import android.content.Context;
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

/** Optional split Chinese T9 layout using WeType's own geometry and key dispatcher. */
final class NumberPad {
    private static final String HLD = "com.tencent.wetype.plugin.hld.";
    private static final int NATIVE_KEYBOARD_LEFT = 1;
    private static final String DELETE_KEY = "⌫";
    private static final String[] LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", DELETE_KEY};
    private static final int[] PRESSED = {android.R.attr.state_pressed};
    private static WeakReference<Binding> active = new WeakReference<>(null);

    private final Entry module;
    private final Class<?> chineseT9;
    private final Method keyboardType, keyboardTypeValue, splitType, getKeyboardGravity;
    private final Field sideMode;
    private final Method getPanel, getContent, alignPanel;
    private final Field keyboardModel;
    private final Method overlayKeyboard, currentKeyboard;
    private final Method getGravity, setGravity;
    private final Field dispatcher, inputModel, lastDeleteStatus;
    private final Method keyPress, functionKey, pendingEmpty;
    private final Constructor<?> textKey, deleteKey;
    private final NumberPadStyle style;
    private final ThreadLocal<Boolean> leftLayout = new ThreadLocal<>();
    private boolean ready;

    static boolean isActive() {
        Binding binding = active.get();
        return binding != null && binding.visible();
    }

    static void install(Entry module, ClassLoader loader) throws ReflectiveOperationException {
        new NumberPad(module, loader).installHooks(loader);
    }

    private NumberPad(Entry module, ClassLoader loader) throws ReflectiveOperationException {
        this.module = module;
        Class<?> selfDrawing = type(loader, "keyboard.selfdraw.o");
        chineseT9 = type(loader, "keyboard.selfdraw.S1ChineseT9Keyboard");
        keyboardType = chineseT9.getMethod("getKeyboardType");
        Class<?> keyboardTypeClass = keyboardType.getReturnType();
        keyboardTypeValue = keyboardTypeClass.getMethod("c");
        getKeyboardGravity = selfDrawing.getMethod("getKeyboardGravity");
        Class<?> sidePreference = type(loader, "utils.E0");
        sideMode = sidePreference.getField("a");
        splitType = sidePreference.getMethod("b", int.class);
        Class<?> controller = type(loader, "alternativet9.a");
        alignPanel = controller.getMethod("e", selfDrawing, Class.forName("wc.a", false, loader));
        getPanel = controller.getMethod("i");
        getContent = getPanel.getReturnType().getDeclaredMethod("getContainer");
        getContent.setAccessible(true);
        Class<?> keyboardState = type(loader, "model.N");
        keyboardModel = keyboardState.getField("a");
        overlayKeyboard = keyboardState.getMethod("p0");
        currentKeyboard = keyboardState.getMethod("l0");
        Class<?> config = type(loader, "keyboard.selfdraw.bean.KeyboardConfig");
        getGravity = config.getMethod("getGravity");
        setGravity = config.getMethod("setGravity", Integer.class);

        Class<?> keyDispatcher = type(loader, "key.d");
        dispatcher = keyDispatcher.getField("a");
        Class<?> key = Class.forName("wa.h", false, loader);
        textKey = key.getConstructor(String.class);
        keyPress = keyDispatcher.getMethod("Q", key);
        Class<?> inputState = type(loader, "model.i0");
        inputModel = inputState.getField("a");
        pendingEmpty = inputState.getMethod("B3");
        Class<?> deleteParams = type(loader, "keyboard.s$a");
        Class<?> deleteStatus = type(loader, "keyboard.s$b");
        deleteKey = deleteParams.getConstructor(int.class, int.class, deleteStatus);
        lastDeleteStatus = deleteStatus.getField("c");
        functionKey = keyDispatcher.getMethod("O", int.class, Object.class);
        style = new NumberPadStyle(selfDrawing);
    }

    private void installHooks(ClassLoader loader) throws ReflectiveOperationException {
        Method leftPreference = type(loader, "utils.E0").getMethod("c");
        Method configure = type(loader, "keyboard.selfdraw.o")
                .getDeclaredMethod("Q1", getGravity.getDeclaringClass());
        Method attachPanel = getPanel.getDeclaringClass().getMethod("a", ViewGroup.class,
                Class.forName("wa.f", false, loader));
        Method panelTouch = getPanel.getReturnType().getMethod("dispatchTouchEvent", MotionEvent.class);
        module.deoptimize(alignPanel);
        module.hook(leftPreference).intercept(chain ->
                ready && Boolean.TRUE.equals(leftLayout.get()) ? true : chain.proceed());
        module.hook(configure).intercept(chain -> {
            if (!applies(chain.getThisObject())) return chain.proceed();
            Object config = chain.getArg(0);
            Integer previous;
            try {
                previous = (Integer) getGravity.invoke(config);
                setGravity.invoke(config, NATIVE_KEYBOARD_LEFT);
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
                clearBinding();
                return chain.proceed();
            }
            Boolean previous = leftLayout.get();
            leftLayout.set(true);
            Object result;
            try {
                result = chain.proceed();
            } finally {
                if (previous == null) leftLayout.remove();
                else leftLayout.set(previous);
            }
            mount(chain.getThisObject(), (View) keyboard);
            return result;
        });
        module.hook(attachPanel).intercept(chain -> {
            Object result = chain.proceed();
            try {
                Object keyboardState = keyboardModel.get(null);
                Object keyboard = overlayKeyboard.invoke(keyboardState);
                if (keyboard == null) keyboard = currentKeyboard.invoke(keyboardState);
                if (applies(keyboard)) alignPanel.invoke(chain.getThisObject(), keyboard, null);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w("GridFont", "Could not place WeType number pad", e);
            }
            return result;
        });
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
    }

    private boolean applies(Object keyboard) {
        if (!ready || !chineseT9.isInstance(keyboard)) return false;
        try {
            Context context = ((View) keyboard).getContext();
            return context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_LTR
                    && Entry.supportsWidths(context) && module.topNumberPadEnabled()
                    && (boolean) splitType.invoke(sideMode.get(null), keyboardTypeValue.invoke(keyboardType.invoke(keyboard)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private void mount(Object controller, View keyboard) {
        try {
            ViewGroup panel = (ViewGroup) getPanel.invoke(controller);
            if (!(panel.getLayoutParams() instanceof FrameLayout.LayoutParams params)
                    || (Gravity.getAbsoluteGravity(params.gravity, panel.getLayoutDirection())
                    & Gravity.HORIZONTAL_GRAVITY_MASK) != Gravity.RIGHT
                    || (int) getKeyboardGravity.invoke(keyboard) != NATIVE_KEYBOARD_LEFT
                    || panel.getParent() == null) return;
            Binding previous = active.get();
            if (previous != null && previous.panel == panel && previous.keyboard == keyboard) return;
            clearBinding();
            View content = (View) getContent.invoke(panel);
            if (content.getParent() != panel) return;
            Binding binding = new Binding(panel, content, keyboard);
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
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("GridFont", "Could not mount WeType number pad", e);
        }
    }

    private static void clearBinding() {
        Binding binding = active.get();
        if (binding != null) binding.remove();
    }

    private void send(Binding binding, String label) {
        if (active.get() != binding || !binding.visible() || !applies(binding.keyboard)) return;
        try {
            Object nativeDispatcher = dispatcher.get(null);
            if (DELETE_KEY.equals(label)) {
                int target = (boolean) pendingEmpty.invoke(inputModel.get(null)) ? 2 : 1;
                functionKey.invoke(nativeDispatcher, 1, deleteKey.newInstance(target, 1, lastDeleteStatus.get(null)));
            } else {
                keyPress.invoke(nativeDispatcher, textKey.newInstance(label));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("GridFont", "WeType number pad key failed", e);
        }
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(HLD + name, false, loader);
    }

    private final class Binding implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener,
            ViewTreeObserver.OnPreDrawListener {
        final ViewGroup panel;
        final View content, keyboard;
        final PadGrid keys;
        final int savedVisibility;
        final boolean savedClipToPadding;
        ViewTreeObserver observer;

        Binding(ViewGroup panel, View content, View keyboard) {
            this.panel = panel;
            this.content = content;
            this.keyboard = keyboard;
            savedVisibility = content.getVisibility();
            savedClipToPadding = panel.getClipToPadding();
            keys = new PadGrid(this);
        }

        boolean visible() {
            if (!keys.isAttachedToWindow() || !keys.isShown() || !keyboard.isShown()
                    || !module.topNumberPadEnabled()) return false;
            try {
                Object model = keyboardModel.get(null);
                Object selected = overlayKeyboard.invoke(model);
                return (selected == null ? currentKeyboard.invoke(model) : selected) == keyboard;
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
        private final int[] rows = new int[9];
        private final int[] measuredRows = new int[9];
        private final int[] keyboardPosition = new int[2];
        private final int[] gridPosition = new int[2];
        private final int fallbackGap;
        private boolean nativeRows;
        private NumberPadStyle.Skin skin;

        PadGrid(Binding binding) {
            super(binding.panel.getContext());
            this.binding = binding;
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
            int columnGap = Math.min(width / 4, nativeRows ? rows[8] : fallbackGap);
            int usableWidth = width - 2 * columnGap;
            int start = Math.min(height, binding.panel.getPaddingTop());
            int end = Math.max(start, height - binding.panel.getPaddingBottom());
            int rowGap = Math.min(fallbackGap, (end - start) / 8);
            int usableHeight = end - start - 3 * rowGap;
            boolean exact = nativeRows && rows[7] <= height;
            for (int row = 0; row < 4; row++) {
                int top = exact ? rows[row * 2] : start + row * rowGap + usableHeight * row / 4;
                int bottom = exact ? rows[row * 2 + 1] : start + row * rowGap + usableHeight * (row + 1) / 4;
                for (int col = 0; col < 3; col++) {
                    int left = col * columnGap + usableWidth * col / 3;
                    int right = col * columnGap + usableWidth * (col + 1) / 3;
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
