package local.hapticgate;

import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.StringReference;

/** Discovery runs only in the IME process, off the UI thread. No classes are loaded while scanning. */
final class SettingFinder {
    private static final String STORAGE = "ime_enable_vibrate_status";
    private String owner, getter, setter;

    static String discover(String[] paths) throws IOException {
        SettingFinder result = new SettingFinder();
        for (String path : paths) {
            try (ZipFile zip = new ZipFile(path)) {
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (e.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")) result.scan(zip, e);
                }
            }
        }
        if (result.getter == null || result.setter == null) throw new IOException("No unique vibration pair");
        return result.owner + "#" + result.getter + "#" + result.setter;
    }

    private void scan(ZipFile zip, ZipEntry entry) throws IOException {
        long size = entry.getSize();
        if (size < 112 || size > 32L * 1024 * 1024) throw new IOException("Unsupported dex size");
        byte[] data = new byte[(int) size];
        try (var in = new DataInputStream(zip.getInputStream(entry))) { in.readFully(data); }
        var dex = new DexBackedDexFile(null, data);
        if (Collections.binarySearch(dex.getStringSection(), STORAGE) < 0) return;
        for (var type : dex.getClasses()) {
            for (Method method : type.getMethods()) {
                if (!Modifier.isPublic(method.getAccessFlags())) continue;
                var params = method.getParameterTypes();
                boolean read = "Z".equals(method.getReturnType()) && params.isEmpty();
                boolean write = "V".equals(method.getReturnType()) && params.size() == 1
                        && "Z".contentEquals(params.get(0)) && !method.getName().startsWith("<");
                if ((!read && !write) || !usesKey(method)) continue;
                String descriptor = type.getType();
                String name = descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
                if ((owner != null && !owner.equals(name)) || (read ? getter : setter) != null) {
                    throw new IOException("Ambiguous vibration accessors");
                }
                owner = name;
                if (read) getter = method.getName(); else setter = method.getName();
            }
        }
    }

    private static boolean usesKey(Method method) {
        var body = method.getImplementation();
        if (body == null) return false;
        for (var instruction : body.getInstructions()) {
            Opcode op = instruction.getOpcode();
            if (op != Opcode.CONST_STRING && op != Opcode.CONST_STRING_JUMBO) continue;
            var ref = (StringReference) ((ReferenceInstruction) instruction).getReference();
            if (STORAGE.equals(ref.getString())) return true;
        }
        return false;
    }

    static Vibration bind(ClassLoader loader, String path) throws ReflectiveOperationException {
        String[] names = path.split("#", -1);
        if (names.length != 3) throw new NoSuchMethodException("Bad cached path");
        Class<?> type = loader.loadClass(names[0]);
        var get = type.getDeclaredMethod(names[1]);
        var put = type.getDeclaredMethod(names[2], boolean.class);
        boolean direct = Modifier.isStatic(get.getModifiers());
        if (get.getReturnType() != boolean.class || put.getReturnType() != void.class
                || direct != Modifier.isStatic(put.getModifiers()) || !Modifier.isPublic(get.getModifiers())
                || !Modifier.isPublic(put.getModifiers())) throw new NoSuchMethodException("Bad vibration pair");
        Field singleton = null;
        if (!direct) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType() != type || !Modifier.isStatic(field.getModifiers())
                        || !Modifier.isFinal(field.getModifiers())) continue;
                if (singleton != null) throw new NoSuchFieldException("Ambiguous singleton");
                singleton = field;
            }
            if (singleton == null) throw new NoSuchFieldException("Missing singleton");
            singleton.setAccessible(true);
        }
        Object instance = direct ? null : singleton.get(null);
        if (!direct && instance == null) throw new IllegalStateException("Settings not ready");
        get.setAccessible(true);
        put.setAccessible(true);
        return new Vibration() {
            public boolean read() throws ReflectiveOperationException { return (boolean) get.invoke(instance); }
            public void write(boolean value) throws ReflectiveOperationException { put.invoke(instance, value); }
        };
    }
}
