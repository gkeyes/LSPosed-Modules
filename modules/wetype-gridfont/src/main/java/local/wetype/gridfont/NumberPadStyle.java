package local.wetype.gridfont;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Resolved key appearance and position from WeType's self-drawn keyboard. */
final class NumberPadStyle {
    private static final String[] ROW_KEYS = {"S1_key_2", "S1_key_5", "S1_key_8", "num"};
    static final int COLUMN_GAP = ROW_KEYS.length * 2;
    static final int KEY_WIDTH = COLUMN_GAP + 1;
    static final int LAYOUT_SIZE = KEY_WIDTH + 1;

    private final Method findKey, drawRect;
    private final Method fill, corner, border, pressedOverlay, shadow, shadowHeight, textSize;
    private final Field textColor, pressedTextColor;

    NumberPadStyle(Class<?> keyboard, String findKeyName) throws ReflectiveOperationException {
        findKey = keyboard.getMethod(findKeyName, String.class, boolean.class);
        Class<?> key = findKey.getReturnType();
        drawRect = key.getMethod("t");
        fill = key.getMethod("i");
        corner = key.getMethod("j");
        border = key.getMethod("k");
        pressedOverlay = key.getMethod("X");
        shadow = key.getMethod("Y");
        shadowHeight = key.getMethod("Z");
        textSize = key.getMethod("T");
        textColor = key.getDeclaredField("s");
        pressedTextColor = key.getDeclaredField("t");
        textColor.setAccessible(true);
        pressedTextColor.setAccessible(true);
    }

    private Object key(View keyboard, String id) throws ReflectiveOperationException {
        return findKey.invoke(keyboard, id, false);
    }

    private Rect bounds(Object key) throws ReflectiveOperationException {
        return key == null ? null : (Rect) drawRect.invoke(key);
    }

    // [row top, row bottom] for each row, followed by the native column gap and key width.
    boolean readRows(View keyboard, int offset, int height, int[] result) {
        try {
            int previousBottom = 0;
            for (int row = 0; row < ROW_KEYS.length; row++) {
                Rect rect = bounds(key(keyboard, ROW_KEYS[row]));
                if (rect == null || rect.isEmpty()) return false;
                int top = rect.top + offset;
                int bottom = rect.bottom + offset;
                if (top < previousBottom || bottom > height) return false;
                result[row * 2] = top;
                result[row * 2 + 1] = bottom;
                previousBottom = bottom;
            }
            Rect left = bounds(key(keyboard, ROW_KEYS[0]));
            Rect right = bounds(key(keyboard, "S1_key_3"));
            if (left == null || right == null || right.isEmpty()) return false;
            result[COLUMN_GAP] = Math.max(0, right.left - left.right);
            result[KEY_WIDTH] = left.width();
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    Skin readSkin(View keyboard) {
        try {
            Object key = key(keyboard, ROW_KEYS[0]);
            if (key == null) return null;
            int size = (int) textSize.invoke(key);
            if (size <= 0) return null;
            return new Skin((int) fill.invoke(key), (int) corner.invoke(key), (int) border.invoke(key),
                    (int) pressedOverlay.invoke(key), (int) shadow.invoke(key), (float) shadowHeight.invoke(key),
                    textColor.getInt(key), pressedTextColor.getInt(key), size);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    record Skin(int fill, float radius, int border, int pressedOverlay, int shadow,
                float shadowHeight, int textColor, int pressedTextColor, float textSize) {
        static Skin fallback(Context context) {
            var resources = context.getResources();
            var metrics = resources.getDisplayMetrics();
            boolean dark = (resources.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            int text = dark ? 0xfff2f2f2 : 0xff212427;
            return new Skin(dark ? 0xff303236 : 0xfff3f3f3, 8 * metrics.density, 0,
                    dark ? 0x24000000 : 0x14000000, 0, 0, text, text,
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, metrics));
        }
    }

    static final class KeyBackground extends Drawable {
        private final Skin skin;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean pressed;

        KeyBackground(Skin skin) {
            this.skin = skin;
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float radius = Math.min(skin.radius, Math.min(bounds.width(), bounds.height()) / 2f);
            if (radius < 0) return;
            float fillBottom = Math.max(bounds.top, bounds.bottom - Math.max(0, skin.shadowHeight));
            paint.setStyle(Paint.Style.FILL);
            if (skin.shadow != 0) {
                paint.setColor(skin.shadow);
                canvas.drawRoundRect(bounds.left, bounds.bottom - 2 * radius, bounds.right,
                        bounds.bottom, radius, radius, paint);
            }
            paint.setColor(skin.fill);
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, fillBottom, radius, radius, paint);
            if (skin.border != 0) {
                paint.setColor(skin.border);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                canvas.drawRoundRect(bounds.left + .5f, bounds.top + .5f, bounds.right - .5f,
                        bounds.bottom - .5f, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (pressed && skin.pressedOverlay != 0) {
                paint.setColor(skin.pressedOverlay);
                canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, fillBottom, radius, radius, paint);
            }
        }

        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] states) {
            boolean nextPressed = false;
            for (int state : states) {
                if (state == android.R.attr.state_pressed) {
                    nextPressed = true;
                    break;
                }
            }
            if (pressed == nextPressed) return false;
            pressed = nextPressed;
            invalidateSelf();
            return true;
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
