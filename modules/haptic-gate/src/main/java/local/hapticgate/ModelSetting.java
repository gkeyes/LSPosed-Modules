package local.hapticgate;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Secondary route: use the same partial update as WeType's settings UI. */
final class ModelSetting implements Vibration {
    private final Class<?> model, map;
    private final Method get, apply, put, copy;
    private final Method[] components;
    private final int index;

    ModelSetting(ClassLoader loader) throws ReflectiveOperationException {
        this(loader.loadClass("com.tencent.wetype.plugin.hld.reactnative.model.KeystrokeEffectInfo"),
                loader.loadClass("com.facebook.react.bridge.JavaOnlyMap"),
                loader.loadClass("com.facebook.react.bridge.ReadableMap"));
    }

    ModelSetting(Class<?> model, Class<?> map, Class<?> readable) throws ReflectiveOperationException {
        this.model = model;
        this.map = map;
        get = model.getMethod(KEY);
        apply = model.getMethod("setItemInfo", readable);
        put = map.getMethod("putBoolean", String.class, boolean.class);
        Method found = null;
        for (Method method : model.getDeclaredMethods()) {
            if (!method.getName().equals("copy") || method.getReturnType() != model
                    || Modifier.isStatic(method.getModifiers())) continue;
            if (found != null) throw new NoSuchMethodException("Ambiguous copy");
            found = method;
        }
        if (found == null || get.getReturnType() != boolean.class || apply.getReturnType() != void.class
                || !readable.isAssignableFrom(map)) throw new NoSuchMethodException("Unknown settings model");
        copy = found;
        Class<?>[] types = copy.getParameterTypes();
        components = new Method[types.length];
        for (int i = 0; i < types.length; i++) {
            components[i] = model.getMethod("component" + (i + 1));
            if (components[i].getReturnType() != types[i]) throw new NoSuchMethodException("Component mismatch");
        }
        // Probe copies only. Never call a setter to find a field.
        Object base = snapshot();
        Object[] values = values(base);
        int match = -1;
        for (int i = 0; i < types.length; i++) {
            if (types[i] != boolean.class) continue;
            Object saved = values[i];
            values[i] = false;
            boolean off = (boolean) get.invoke(copy.invoke(base, values));
            values[i] = true;
            boolean on = (boolean) get.invoke(copy.invoke(base, values));
            values[i] = saved;
            if (!off && on) {
                if (match >= 0) throw new NoSuchMethodException("Ambiguous vibration field");
                match = i;
            }
        }
        if (match < 0) throw new NoSuchMethodException("Missing vibration field");
        index = match;
    }

    private Object snapshot() throws ReflectiveOperationException { return model.getConstructor().newInstance(); }

    private Object[] values(Object base) throws ReflectiveOperationException {
        Object[] args = new Object[components.length];
        for (int i = 0; i < args.length; i++) args[i] = components[i].invoke(base);
        return args;
    }

    public boolean read() throws ReflectiveOperationException { return (boolean) get.invoke(snapshot()); }

    public void write(boolean enabled) throws ReflectiveOperationException {
        Object base = snapshot();
        Object[] args = values(base);
        args[index] = enabled;
        Object changed = copy.invoke(base, args);
        if ((boolean) get.invoke(changed) != enabled) throw new IllegalStateException("Invalid model copy");
        Object mask = map.getConstructor().newInstance();
        put.invoke(mask, KEY, enabled);
        apply.invoke(changed, mask);
    }
}
