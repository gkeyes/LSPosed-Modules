package local.hapticgate;

import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.ImmutableStringReference;
import org.jf.dexlib2.writer.io.MemoryDataStore;
import org.jf.dexlib2.writer.pool.DexPool;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class SettingFinderTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String KEY = "ime_enable_vibrate_status";
    private static final String OWNER = "L" + Store.class.getName().replace('.', '/') + ";";

    public static class Store {
        public static final Store renamed = new Store();
        private boolean value;
        public boolean x() { return value; }
        public void y(boolean v) { value = v; }
    }

    private static ImmutableMethod method(String name, boolean read, String key) {
        var params = read ? List.<ImmutableMethodParameter>of()
                : List.of(new ImmutableMethodParameter("Z", null, null));
        var code = new ImmutableMethodImplementation(3, List.of(
                new ImmutableInstruction21c(Opcode.CONST_STRING, 0, new ImmutableStringReference(key)),
                new ImmutableInstruction11n(Opcode.CONST_4, 0, 0),
                read ? new ImmutableInstruction11x(Opcode.RETURN, 0) : new ImmutableInstruction10x(Opcode.RETURN_VOID)),
                null, null);
        return new ImmutableMethod(OWNER, name, params, read ? "Z" : "V", 1, null, null, code);
    }

    private String apk(String entry, ImmutableMethod... methods) throws IOException {
        File file = folder.newFile();
        var type = new ImmutableClassDef(OWNER, 1, "Ljava/lang/Object;", null, null, null, null, Arrays.asList(methods));
        var store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(Opcodes.forApi(28), List.of(type)));
        try (var zip = new ZipOutputStream(new FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(store.getData());
        }
        return file.getPath();
    }

    @Test public void findsRenamedPairAcrossSplitsAndCallsSingleton() throws Exception {
        String other = apk("classes.dex", method("q", true, KEY + "_other"));
        String match = apk("classes3.dex", method("x", true, KEY), method("y", false, KEY));
        String path = SettingFinder.discover(new String[]{other, match});
        assertEquals(Store.class.getName() + "#x#y", path);
        Vibration route = SettingFinder.bind(getClass().getClassLoader(), path);
        route.write(true);
        assertTrue(route.read());
        route.write(false);
        assertFalse(route.read());
    }

    @Test public void rejectsDuplicatesAndMissingWriter() throws Exception {
        String partial = apk("classes.dex", method("U2", true, KEY));
        String full = apk("classes2.dex", method("U2", true, KEY), method("T3", false, KEY));
        assertThrows(IOException.class, () -> SettingFinder.discover(new String[]{partial}));
        assertThrows(IOException.class, () -> SettingFinder.discover(new String[]{full, partial}));
        assertTrue(SettingFinder.discover(new String[]{full}).endsWith("#U2#T3"));
    }
}
