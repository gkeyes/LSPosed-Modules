package dev.framefit.gravity;

import android.content.res.Configuration;
import android.graphics.Rect;
import java.lang.reflect.Field;

/**
 * Read-only facts for the one parent configuration whose orientation is undefined.
 *
 * <p>The release only needs to know whether the layout really is a portrait frame on the default
 * built-in display while the parent's orientation field is missing. Nothing here writes a field,
 * takes another monitor, calls a getter or crosses into the vendor controller. A missing symbol or
 * a rotating display simply keeps the stock layout.
 */
final class PortraitAdmission {
    private static final String WM = "com.android.server.wm.";
    private final Class<?> dcClass;
    private final Field display, displayId, displayInfo, logicalWidth, logicalHeight,
            rotationState, transforming, configWindow, configBounds;

    PortraitAdmission(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> ar = Class.forName(WM + "ActivityRecord", false, cl);
        dcClass = Class.forName(WM + "DisplayContent", false, cl);
        display = field(ar, "mDisplayContent");
        displayId = field(dcClass, "mDisplayId");
        displayInfo = field(dcClass, "mDisplayInfo");
        Class<?> di = displayInfo.getType();
        logicalWidth = field(di, "logicalWidth");
        logicalHeight = field(di, "logicalHeight");
        rotationState = field(ar, "mFixedRotationTransformState");
        transforming = field(rotationState.getType(), "mIsTransforming");
        configWindow = field(Configuration.class, "windowConfiguration");
        configBounds = field(configWindow.getType(), "mBounds");
    }

    /** Same display object and argument, default built-in display, upright and not rotating. */
    boolean admit(Object ar, Configuration parent, Object layoutDisplay) throws ReflectiveOperationException {
        return reason(ar, parent, layoutDisplay) == null;
    }

    /** Diagnostic only: which fact kept the undefined-orientation frame out. */
    String reason(Object ar, Configuration parent, Object layoutDisplay) throws ReflectiveOperationException {
        if (ar == null) return "no_ar";
        if (layoutDisplay == null) return "no_display_arg";
        if (!dcClass.isInstance(layoutDisplay)) return "display_type";
        if (display.get(ar) != layoutDisplay) return "display_arg";
        if (displayId.getInt(layoutDisplay) != 0) return "display_id";
        Object win = parent == null ? null : configWindow.get(parent);
        Rect bounds = win == null ? null : (Rect)configBounds.get(win);
        if (bounds == null) return "parent_bounds";
        Object info = displayInfo.get(layoutDisplay);
        if (info == null) return "display_info";
        Object rotation = rotationState.get(ar);
        boolean rotating = rotation != null && transforming.getBoolean(rotation);
        if (rotating) return "rotating";
        if (!(bounds.height() > bounds.width())) return "parent_not_portrait";
        if (PortraitPolicy.orientationOf(logicalWidth.getInt(info), logicalHeight.getInt(info))
                != PortraitPolicy.PORTRAIT) return "display_not_portrait";
        return null;
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
}
