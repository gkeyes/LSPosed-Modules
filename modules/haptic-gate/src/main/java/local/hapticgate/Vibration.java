package local.hapticgate;

import java.io.IOException;

/** Keep the original snapshot across repeated OFF events, process death and failed writes. */
interface Vibration {
    String KEY = "isEnableKeyVibrate";
    boolean read() throws ReflectiveOperationException;
    void write(boolean enabled) throws ReflectiveOperationException;

    interface Snapshot {
        Boolean load();
        boolean save(Boolean value);
    }

    static void sync(Boolean master, Snapshot snapshot, Vibration setting)
            throws ReflectiveOperationException, IOException {
        if (master == null) return;
        Boolean old = snapshot.load();
        if (master && old == null) return;
        boolean now = setting.read();
        if (!master && old == null && !snapshot.save(now)) {
            throw new IOException("Cannot persist keyboard snapshot");
        }
        // Do not undo a manual re-enable while the master was off.
        boolean target = master && (now || Boolean.TRUE.equals(old));
        if (now != target) {
            setting.write(target);
            if (setting.read() != target) throw new IOException("Keyboard readback mismatch");
        }
        if (master && !snapshot.save(null)) throw new IOException("Cannot clear keyboard snapshot");
    }
}
