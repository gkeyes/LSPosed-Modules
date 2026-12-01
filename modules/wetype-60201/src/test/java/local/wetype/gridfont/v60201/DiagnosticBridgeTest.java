package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.net.Uri;
import android.os.Process;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Android IPC payload and opt-in state tests; not LSPosed injection or a stock IME test. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DiagnosticBridgeTest {
    private static final String MODULE = "local.wetype.gridfont.nativetrial3";
    private static final String NONCE = "0123456789abcdef0123456789abcdef";
    private static final int UID = 13512;
    private static final Scene60201.State LOADED = Scene60201.State.MODULE_LOADED;
    private static final Scene60201.State READY = Scene60201.State.PACKAGE_READY;
    private static final Scene60201.State REJECTED = Scene60201.State.ARCHIVE_REJECTED;
    private final List<Scene60201.State> written = new ArrayList<>();
    private final DiagnosticTrace trace = new DiagnosticTrace(written::add, false);
    private final DiagnosticBridge bridge = new DiagnosticBridge(trace);
    private final Application app = RuntimeEnvironment.getApplication();

    @Test public void loggingIsOptInBoundedAndDoesNotGateLivePhaseSnapshot() {
        trace.record(LOADED);
        trace.record(READY);
        trace.record(LOADED);
        assertTrue(written.isEmpty());
        assertEquals(LOADED.ordinal(), trace.snapshot().latest());
        assertTrue(DiagnosticWire.validPhases(trace.snapshot().phases(), trace.snapshot().latest()));
        trace.setLogging(true);
        assertEquals(List.of(LOADED, READY), written);
        trace.record(READY);
        trace.setLogging(false);
        trace.record(REJECTED);
        assertEquals(List.of(LOADED, READY), written);
        trace.setLogging(true);
        assertEquals(List.of(LOADED, READY, REJECTED), written);
    }

    @Test public void acceptsOnlyFreshModuleOwnedBroadcastCallbackAndReturnsFixedFields() {
        trace.record(LOADED);
        trace.record(READY);
        PendingIntent rightful = callback(UID, PendingIntent.FLAG_MUTABLE, 1);
        long now = SystemClock.elapsedRealtime();
        bridge.receive(app, request(rightful, NONCE, now).putExtra(DiagnosticWire.LOGS, true), MODULE, UID);
        bridge.receive(app, request(rightful, NONCE, now + DiagnosticWire.WINDOW_MS + 1), MODULE, UID);
        bridge.receive(app, request(rightful, "malformed", now + 1000), MODULE, UID);
        bridge.receive(app, request(rightful, NONCE, now + 1000).setPackage("other.package"), MODULE, UID);
        bridge.receive(app, request(callback(UID + 1, PendingIntent.FLAG_MUTABLE, 2), NONCE, now + 1000)
                .putExtra(DiagnosticWire.LOGS, true), MODULE, UID);
        bridge.receive(app, request(callback(UID, PendingIntent.FLAG_IMMUTABLE, 3), NONCE, now + 1000), MODULE, UID);
        assertTrue(shadowOf(app).getBroadcastIntents().isEmpty());
        assertTrue(written.isEmpty());

        bridge.receive(app, request(rightful, NONCE, now + 1000), MODULE, UID);
        List<Intent> sent = shadowOf(app).getBroadcastIntents();
        assertEquals(1, sent.size());
        Intent reply = sent.get(0);
        assertEquals(DiagnosticWire.RESULT, reply.getAction());
        assertEquals(NONCE, reply.getStringExtra(DiagnosticWire.NONCE));
        assertEquals(Set.of(DiagnosticWire.NONCE, DiagnosticWire.PHASES, DiagnosticWire.LATEST, DiagnosticWire.PID),
                reply.getExtras().keySet());
        assertEquals(trace.snapshot().phases(), reply.getLongExtra(DiagnosticWire.PHASES, 0L));
        assertEquals(READY.ordinal(), reply.getIntExtra(DiagnosticWire.LATEST, -1));
        assertEquals(Process.myPid(), reply.getIntExtra(DiagnosticWire.PID, -1));
        assertTrue(written.isEmpty());
        bridge.receive(app, new Intent(DiagnosticWire.REQUEST).setPackage(Build60201.APP)
                .putExtra(DiagnosticWire.LOGS, true), MODULE, UID);
        assertEquals(List.of(LOADED, READY), written);
    }

    @Test public void doesNotRegisterTheHostReceiverInAModuleOrUnrelatedProcess() {
        var module = new ApplicationInfo();
        module.packageName = MODULE;
        module.uid = UID;
        assertFalse(bridge.attach(app, module));
        assertTrue(shadowOf(app).getRegisteredReceivers().isEmpty());
    }

    @Test public void receiverRegistrationIsBoundToTheVerifiedModuleSignaturePermission() {
        class VerifiedHost extends Application {
            int count;
            @Override public String getPackageName() { return Build60201.APP; }
            @Override public ApplicationInfo getApplicationInfo() {
                var info = new ApplicationInfo();
                info.uid = Process.myUid();
                return info;
            }
            @Override public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter,
                    String permission, Handler handler, int flags) {
                assertNotNull(receiver);
                assertEquals(DiagnosticWire.REQUEST, filter.getAction(0));
                assertEquals(1, filter.countActions());
                assertEquals(MODULE + ".permission.DIAGNOSTICS", permission);
                assertEquals(Context.RECEIVER_EXPORTED, flags);
                count++;
                return null;
            }
        }
        var host = new VerifiedHost();
        var module = new ApplicationInfo();
        module.packageName = "other.package";
        module.uid = UID;
        assertFalse(bridge.attach(host, module));
        module.packageName = MODULE;
        assertTrue(bridge.attach(host, module));
        assertTrue(bridge.attach(host, module));
        assertEquals(1, host.count);
    }

    private PendingIntent callback(int uid, int flags, int code) {
        var intent = new Intent(app, DiagnosticResultReceiver.class).setAction(DiagnosticWire.RESULT)
                .setData(Uri.parse("wetype-diagnostic:" + NONCE)).putExtra(DiagnosticWire.NONCE, NONCE);
        PendingIntent token = PendingIntent.getBroadcast(app, code, intent, flags);
        shadowOf(token).setCreatorPackage(MODULE);
        shadowOf(token).setCreatorUid(uid);
        return token;
    }

    private static Intent request(PendingIntent token, String nonce, long until) {
        return new Intent(DiagnosticWire.REQUEST).setPackage(Build60201.APP).putExtra(DiagnosticWire.NONCE, nonce)
                .putExtra(DiagnosticWire.UNTIL, until).putExtra(DiagnosticWire.REPLY, token);
    }
}
