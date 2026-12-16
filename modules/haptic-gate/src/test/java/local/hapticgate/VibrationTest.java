package local.hapticgate;

import static org.junit.Assert.*;
import java.io.IOException;
import java.util.HashMap;
import org.junit.Test;

public class VibrationTest implements Vibration, Vibration.Snapshot {
    private Boolean saved;
    private boolean current, ignore, failed;
    private int writes;
    public Boolean load() { return saved; }
    public boolean save(Boolean value) { if (failed) return false; saved = value; return true; }
    public boolean read() { return current; }
    public void write(boolean on) { writes++; if (!ignore) current = on; }
    private void master(Boolean on) throws Exception { Vibration.sync(on, this, this); }

    @Test public void restoresOnlyOnce() throws Exception {
        current = true;
        master(null); master(true);
        assertNull(saved);
        master(false); master(false);
        assertFalse(current);
        assertEquals(Boolean.TRUE, saved);
        master(true); master(true);
        assertTrue(current);
        assertNull(saved);
        assertEquals(2, writes);
    }

    @Test public void preservesDisabledAndManualChange() throws Exception {
        master(false); master(true);
        assertFalse(current);
        master(false); current = true; master(true);
        assertTrue(current);
        assertEquals(0, writes);
    }

    @Test public void refusesWithoutSnapshot() {
        current = true; failed = true;
        assertThrows(IOException.class, () -> master(false));
        assertTrue(current);
        assertEquals(0, writes);
    }

    @Test public void failedRestoreCanRetry() throws Exception {
        saved = true; ignore = true;
        assertThrows(IOException.class, () -> master(true));
        assertEquals(Boolean.TRUE, saved);
        ignore = false; master(true);
        assertTrue(current);
        assertNull(saved);
    }

    public static class Mask extends HashMap<String, Boolean> {
        public void putBoolean(String key, boolean value) { put(key, value); }
    }

    public static class Model {
        static boolean vibrate;
        final boolean value;
        public Model() { value = vibrate; }
        Model(boolean v) { value = v; }
        public boolean isEnableKeyVibrate() { return value; }
        public boolean component1() { return value; }
        public int component2() { return 42; }
        public boolean component3() { return true; }
        public Model copy(boolean v, int volume, boolean sound) {
            assertEquals(42, volume);
            return new Model(v);
        }
        public void setItemInfo(Mask mask) {
            assertEquals(1, mask.size());
            assertEquals(value, (boolean) mask.get(KEY));
            vibrate = value;
        }
    }

    @Test public void modelCanReorderAndRemoveFields() throws Exception {
        Model.vibrate = true;
        Vibration route = new ModelSetting(Model.class, Mask.class, Mask.class);
        assertTrue(route.read());
        route.write(false);
        assertFalse(route.read());
        route.write(true);
        assertTrue(route.read());
    }
}
