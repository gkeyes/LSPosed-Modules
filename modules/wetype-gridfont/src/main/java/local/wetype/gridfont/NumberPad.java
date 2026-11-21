package local.wetype.gridfont;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Optional split Chinese T9 layout using WeType's own geometry and key dispatcher. */
final class NumberPad {
    private static final String HLD = "com.tencent.wetype.plugin.hld.";
    private static final int NATIVE_KEYBOARD_LEFT = 1;
    private static final String DELETE_KEY = "⌫";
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
    private final Method getColor;
    private final int keyBackground, keyForeground;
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
        Class<?> color = type(loader, "o");
        getColor = type(loader, "utils.q1").getMethod("m", Context.class, int.class);
        keyBackground = color.getField("ime_color_btn_white_bg").getInt(null);
        keyForeground = color.getField("ime_color_btn_white_text").getInt(null);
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
            panel.addView(binding.keys, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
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

    private LinearLayout createKeys(Binding binding) {
        Context context = binding.panel.getContext();
        boolean dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int background = color(context, keyBackground, dark ? 0xff303236 : 0xfff7f8f8);
        int foreground = color(context, keyForeground, dark ? 0xfff2f2f2 : 0xff212427);
        float density = context.getResources().getDisplayMetrics().density;
        int gap = Math.max(1, Math.round(density * 2));
        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        grid.setPadding(gap, gap, gap, gap);
        String[] labels = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", DELETE_KEY};
        for (int row = 0; row < 4; row++) {
            LinearLayout line = new LinearLayout(context);
            grid.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            for (int col = 0; col < 3; col++) {
                String label = labels[row * 3 + col];
                Button button = new Button(context);
                button.setText(label);
                button.setContentDescription(DELETE_KEY.equals(label) ? "退格" : ".".equals(label) ? "小数点" : label);
                button.setTextColor(foreground);
                button.setTextSize(18);
                button.setMinHeight(0);
                button.setMinimumHeight(0);
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setPadding(0, 0, 0, 0);
                button.setFocusable(false);
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(background);
                shape.setCornerRadius(8 * density);
                button.setBackground(new RippleDrawable(ColorStateList.valueOf(
                        (foreground & 0x00ffffff) | 0x20000000), shape, null));
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                size.setMargins(gap, gap, gap, gap);
                line.addView(button, size);
                button.setOnClickListener(view -> send(binding, label));
            }
        }
        return grid;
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

    private int color(Context context, int id, int fallback) {
        try {
            return (int) getColor.invoke(null, context, id);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return fallback;
        }
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(HLD + name, false, loader);
    }

    private final class Binding implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        final ViewGroup panel;
        final View content, keyboard;
        final LinearLayout keys;
        final int savedVisibility;

        Binding(ViewGroup panel, View content, View keyboard) {
            this.panel = panel;
            this.content = content;
            this.keyboard = keyboard;
            savedVisibility = content.getVisibility();
            keys = createKeys(this);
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
            if (active.get() == this) active.clear();
            panel.removeOnAttachStateChangeListener(this);
            keyboard.removeOnAttachStateChangeListener(this);
            panel.removeOnLayoutChangeListener(this);
            if (keys.getParent() == panel) panel.removeView(keys);
            content.setVisibility(savedVisibility);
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
}
