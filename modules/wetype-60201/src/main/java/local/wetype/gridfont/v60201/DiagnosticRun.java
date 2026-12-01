package local.wetype.gridfont.v60201;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import java.security.SecureRandom;

/** A single in-memory reply capability in the module app process. Activity and receiver use the main thread. */
final class DiagnosticRun {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static DiagnosticRun current;

    private final String nonce;
    private final Uri address;
    private final PendingIntent reply;
    final long until;
    private boolean open = true;
    private int pid, latest = -1;
    private long phases;

    private DiagnosticRun(Context app) {
        byte[] raw = new byte[16];
        RANDOM.nextBytes(raw);
        char[] encoded = new char[raw.length * 2];
        for (int i = 0; i < raw.length; i++) {
            encoded[2 * i] = HEX[(raw[i] & 255) >>> 4];
            encoded[2 * i + 1] = HEX[raw[i] & 15];
        }
        nonce = new String(encoded);
        String pkg = app.getPackageName();
        // Extras are not part of PendingIntent identity. Bind the nonce to its immutable routing data too.
        address = new Uri.Builder().scheme("wetype-diagnostic").authority(pkg).appendPath(nonce).build();
        Intent destination = new Intent(DiagnosticWire.RESULT).setClass(app, DiagnosticResultReceiver.class)
                .setPackage(pkg).setData(address).putExtra(DiagnosticWire.NONCE, nonce);
        int flags = PendingIntent.FLAG_CANCEL_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        reply = PendingIntent.getBroadcast(app, 0, destination, flags);
        until = SystemClock.elapsedRealtime() + DiagnosticWire.WINDOW_MS;
    }

    static DiagnosticRun start(Context context) {
        if (current != null) current.cancel();
        current = new DiagnosticRun(context.getApplicationContext());
        return current;
    }

    boolean active() {
        if (open && SystemClock.elapsedRealtime() >= until) cancel();
        return open && current == this;
    }

    void cancel() {
        if (!open) return;
        open = false;
        if (current == this) current = null;
        reply.cancel();
    }

    // Registered host receivers check the SENDER's signature permission. Requiring the unrelated
    // host APK to possess that permission as a receiver would silently prevent delivery.
    private static Intent toHost(boolean logs) {
        return new Intent(DiagnosticWire.REQUEST).setPackage(Build60201.APP)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY).putExtra(DiagnosticWire.LOGS, logs);
    }

    static void configure(Context context, boolean logs) { context.sendBroadcast(toHost(logs)); }

    void request(Context context, boolean logs) {
        if (active()) context.sendBroadcast(toHost(logs).putExtra(DiagnosticWire.NONCE, nonce)
                .putExtra(DiagnosticWire.UNTIL, until).putExtra(DiagnosticWire.REPLY, reply));
    }

    /** Inspect only the four named protocol scalars; never open the URI, log or persist a payload. */
    @SuppressWarnings("deprecation") // Bundle#get to check the exact scalar type rather than a coercion/default.
    static void receive(Context context, Intent result) {
        DiagnosticRun r = current;
        if (r == null || result == null || !r.active()) return;
        try {
            if (!DiagnosticWire.RESULT.equals(result.getAction()) || !r.address.equals(result.getData())
                    || !context.getPackageName().equals(result.getPackage())
                    || !new ComponentName(context, DiagnosticResultReceiver.class).equals(result.getComponent())) return;
            Bundle fields = result.getExtras();
            if (fields == null || fields.size() != 4
                    || !(fields.get(DiagnosticWire.NONCE) instanceof String n)
                    || !DiagnosticWire.validNonce(n) || !r.nonce.equals(n)
                    || !(fields.get(DiagnosticWire.PHASES) instanceof Long bits)
                    || !(fields.get(DiagnosticWire.LATEST) instanceof Integer last)
                    || !(fields.get(DiagnosticWire.PID) instanceof Integer process)
                    || process <= 0 || process >= (1 << 22) || !DiagnosticWire.validPhases(bits, last)) return;
            // A restart can yield a new PID during the window. Never merge milestones of two processes.
            r.pid = process; r.phases = bits; r.latest = last;
        } catch (RuntimeException malformed) {
            // A malformed callback has no diagnostic meaning. Never print its contents or exceptions.
        }
    }

    int pid() { return pid; }
    int latest() { return latest; }
    long phases() { return phases; }
}
