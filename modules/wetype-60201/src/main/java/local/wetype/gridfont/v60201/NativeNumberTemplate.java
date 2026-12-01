package local.wetype.gridfont.v60201;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Prepares a private host KeyboardData; does not bind, lay out or touch a keyboard view. */
final class NativeNumberTemplate {
    private static final String BEAN = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.bean.";
    private final Class<?> dataType, keyType;
    private final Method deepCopy, keys, setKeys, config, localGravity, defaultKey, id, type, function;

    static NativeNumberTemplate bind(ClassLoader loader) throws ReflectiveOperationException {
        return new NativeNumberTemplate(Class.forName(BEAN + "KeyboardData", false, loader),
                Class.forName(BEAN + "KeyboardConfig", false, loader),
                Class.forName(BEAN + "KeyData", false, loader));
    }

    NativeNumberTemplate(Class<?> dataType, Class<?> configType, Class<?> keyType)
            throws ReflectiveOperationException {
        this.dataType = dataType;
        this.keyType = keyType;
        deepCopy = method(dataType, "deepCopy", dataType);
        keys = method(dataType, "getKeys", List.class);
        setKeys = method(dataType, "setKeys", void.class, List.class);
        config = method(dataType, "getConfig", configType);
        localGravity = method(configType, "setGravity", void.class, Integer.class);
        defaultKey = method(dataType, "getKeyDefaultConfig", keyType);
        id = method(keyType, "getId", String.class);
        type = method(keyType, "getType", Integer.class);
        function = method(keyType, "getTouchFunctionCode", Integer.class);
    }

    /** Source must be fresh, unmaterialized native S4 data (o.t1), not the live o.r layout. */
    Object project(Object source) throws ReflectiveOperationException {
        if (!exact(source, dataType)) return null;
        Object sourceConfig = config.invoke(source), sourceDefault = defaultKey.invoke(source);
        if (sourceConfig == null || !exact(sourceDefault, keyType)) return null;
        Object clone = deepCopy.invoke(source);
        if (!exact(clone, dataType) || clone == source) return null;
        Object cloneConfig = config.invoke(clone), cloneDefault = defaultKey.invoke(clone);
        if (cloneConfig == null || cloneConfig == sourceConfig || !exact(cloneDefault, keyType)) return null;
        List<List<Object>> sourceRows = readRows(source), copiedRows = readRows(clone);
        if (sourceRows == null || copiedRows == null || sourceRows == copiedRows) return null;
        Set<Object> originals = Collections.newSetFromMap(new IdentityHashMap<>());
        originals.add(sourceDefault);
        for (List<Object> row : sourceRows) originals.addAll(row);
        if (originals.contains(cloneDefault)) return null;
        Map<Object, String> identities = new IdentityHashMap<>();
        for (List<Object> row : copiedRows) {
            for (Object key : row) {
                if (key == cloneDefault || originals.contains(key) || identities.containsKey(key)) return null;
                identities.put(key, (String) id.invoke(key));
            }
        }
        List<List<Object>> digits = NativeNumberRows.select(copiedRows, identities::get);
        if (digits == null) return null;
        for (List<Object> row : digits) {
            for (Object key : row) {
                boolean delete = "delete".equals(identities.get(key));
                if (!Integer.valueOf(delete ? 2 : 1).equals(type.invoke(key))) return null;
                Object code = function.invoke(key);
                if (delete ? !Integer.valueOf(1).equals(code) : code != null && !Integer.valueOf(0).equals(code)) return null;
            }
        }
        // S4's regular template aligns a full keyboard to the display. For this private compact
        // model, native gravity 1 keeps the computed coordinates local, with no font/size changes.
        localGravity.invoke(cloneConfig, 1);
        setKeys.invoke(clone, digits);
        return clone;
    }

    @SuppressWarnings("unchecked") // erased List is challenged at both levels before any key is invoked
    private List<List<Object>> readRows(Object receiver) throws ReflectiveOperationException {
        Object value = keys.invoke(receiver);
        if (!(value instanceof List<?> rows) || rows.size() != 4) return null;
        for (Object entry : rows) {
            if (!(entry instanceof List<?> row) || row.size() > 5) return null;
            for (Object key : row) if (!exact(key, keyType)) return null;
        }
        return (List<List<Object>>) rows;
    }

    private static boolean exact(Object obj, Class<?> type) { return obj != null && obj.getClass() == type; }

    private static Method method(Class<?> receiver, String name, Class<?> returns, Class<?>... params)
            throws ReflectiveOperationException {
        Method method = receiver.getDeclaredMethod(name, params);
        if (method.getReturnType() != returns || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException(name);
        method.setAccessible(true);
        return method;
    }
}
