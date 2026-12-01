package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowSystemClock;

/** Module-app tests: a simulated host fills in scalar results; never a real IME or framework injection. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public class DiagnosticActivityTest {
    private ActivityController<DiagnosticActivity> controller;
    private DiagnosticActivity activity;

    @Before public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("diagnostic_settings", Context.MODE_PRIVATE).edit().clear().commit();
        shadowOf(RuntimeEnvironment.getApplication()).clearBroadcastIntents();
        create(null);
    }

    private void create(Bundle saved) {
        controller = Robolectric.buildActivity(DiagnosticActivity.class);
        if (saved == null) controller.setup(); else controller.setup(saved);
        activity = controller.get();
    }

    @After public void close() { if (controller != null) controller.close(); }

    private <T extends View> T widget(String tag) {
        T v = activity.getWindow().getDecorView().findViewWithTag("diag." + tag);
        assertNotNull(tag, v); return v;
    }

    private List<Intent> broadcasts(String action) {
        List<Intent> matches = new ArrayList<>();
        for (Intent i : shadowOf(activity).getBroadcastIntents()) if (action.equals(i.getAction())) matches.add(i);
        return matches;
    }

    private Intent last(String action) {
        List<Intent> list = broadcasts(action); assertFalse(action, list.isEmpty());
        return list.get(list.size() - 1);
    }

    private String status() { return this.<TextView>widget("status").getText().toString(); }
    private Intent start() { this.<Button>widget("test").performClick(); return last(DiagnosticWire.REQUEST); }
    @SuppressWarnings("deprecation")
    private static PendingIntent token(Intent request) {
        PendingIntent pi = request.getParcelableExtra(DiagnosticWire.REPLY); assertNotNull(pi); return pi;
    }
    private static Intent base(PendingIntent pi) { return new Intent(shadowOf(pi).getSavedIntent()); }
    private static Intent fields(long phases, int latest, int pid) {
        return new Intent().putExtra(DiagnosticWire.PHASES, phases).putExtra(DiagnosticWire.LATEST, latest)
                .putExtra(DiagnosticWire.PID, pid);
    }
    private void accept(Intent i) { new DiagnosticResultReceiver().onReceive(activity, i); }
    private static void idle(long millis) { shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS); }

    private void sendAsHost(PendingIntent pi, Intent fillIn) throws PendingIntent.CanceledException {
        pi.send(activity, 0, fillIn);
        // Use the actual broadcast recorded by the emulator after Android's fill-in operation. Explicitly
        // deliver it to the real receiver so the unit test also works without manifest resource merging.
        accept(last(DiagnosticWire.RESULT));
    }

    @Test public void openingPageIsQuietAndEditorIsNeverRestored() {
        assertTrue(broadcasts(DiagnosticWire.REQUEST).isEmpty());
        assertFalse(this.<Switch>widget("logs").isChecked());
        assertEquals("尚未测试。", status());
        EditText input = widget("editor");
        assertEquals(0, input.length());
        assertFalse(input.isSaveEnabled()); assertFalse(input.isSaveFromParentEnabled());
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, input.getImportantForAutofill());
        assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS, input.getImportantForContentCapture());
        assertTrue((input.getImeOptions() & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
        input.setText("synthetic-editor-marker");
        Bundle saved = new Bundle(); controller.saveInstanceState(saved); controller.close(); create(saved);
        assertEquals(0, this.<EditText>widget("editor").length());
        assertTrue(broadcasts(DiagnosticWire.REQUEST).isEmpty());
        assertTrue(activity.getSharedPreferences("diagnostic_settings", Context.MODE_PRIVATE).getAll().isEmpty());
    }

    @Test public void requestUsesExplicitMutableReplyAndAcceptsOnlyFixedPhases() throws Exception {
        long before = SystemClock.elapsedRealtime(); Intent request = start();
        assertEquals(Build60201.APP, request.getPackage());
        assertTrue((request.getFlags() & Intent.FLAG_RECEIVER_REGISTERED_ONLY) != 0);
        assertEquals(Set.of(DiagnosticWire.NONCE, DiagnosticWire.UNTIL, DiagnosticWire.LOGS, DiagnosticWire.REPLY),
                request.getExtras().keySet());
        assertFalse(request.getBooleanExtra(DiagnosticWire.LOGS, true));
        String nonce = request.getStringExtra(DiagnosticWire.NONCE); assertTrue(DiagnosticWire.validNonce(nonce));
        long until = request.getLongExtra(DiagnosticWire.UNTIL, -1);
        assertTrue(until >= before + DiagnosticWire.WINDOW_MS && until <= SystemClock.elapsedRealtime() + DiagnosticWire.WINDOW_MS);
        PendingIntent pi = token(request); Intent dest = base(pi);
        assertTrue(pi.isBroadcast()); assertFalse(pi.isImmutable());
        assertTrue((shadowOf(pi).getFlags() & PendingIntent.FLAG_MUTABLE) != 0);
        assertEquals(activity.getPackageName(), pi.getCreatorPackage());
        assertEquals(DiagnosticWire.RESULT, dest.getAction());
        assertEquals(activity.getPackageName(), dest.getPackage());
        assertEquals(new ComponentName(activity, DiagnosticResultReceiver.class), dest.getComponent());
        assertEquals(nonce, dest.getData().getLastPathSegment());
        assertEquals(Collections.singleton(DiagnosticWire.NONCE), dest.getExtras().keySet());
        assertEquals(nonce, dest.getStringExtra(DiagnosticWire.NONCE));
        int first = Scene60201.State.MODULE_LOADED.ordinal(), last = Scene60201.State.REGISTERED.ordinal();
        sendAsHost(pi, fields((1L << first) | (1L << last), last, 2345)); idle(1000);
        assertTrue(status().contains("PID 2345")); assertTrue(status().contains("MODULE_LOADED"));
        assertTrue(status().contains("REGISTERED")); assertFalse(status().contains("MOUNTED"));
        assertTrue(status().contains("不等于当前键盘已挂载"));
        // A new process's first snapshot must not inherit stages from the previous PID.
        sendAsHost(pi, fields(0L, -1, 3456)); idle(1000);
        assertTrue(status().contains("PID 3456")); assertTrue(status().contains("尚未报告任何阶段"));
        assertFalse(status().contains("REGISTERED"));
        Scene60201.State[] reasons = {Scene60201.State.HOST_VERSION_REJECTED, Scene60201.State.WIDE_OWNER_UNAVAILABLE,
                Scene60201.State.S4_INFLATION_REJECTED, Scene60201.State.S4_LAYOUT_REJECTED,
                Scene60201.State.S4_KEY_MAP_REJECTED, Scene60201.State.S4_PLACEMENT_REJECTED};
        long mask = 0; for (Scene60201.State reason : reasons) mask |= 1L << reason.ordinal();
        sendAsHost(pi, fields(mask, reasons[5].ordinal(), 3456)); idle(1000);
        for (Scene60201.State reason : reasons) assertTrue(status().contains(reason.name()));
        for (String description : new String[]{"版本不匹配", "侧栏属于当前键盘", "原生 123", "尺寸或属性异常", "数字键未齐", "触摸热区"})
            assertTrue(description, status().contains(description));
    }

    @Test public void wrongNonceRouteTypeAndPidCannotUpdateResult() {
        PendingIntent pi = token(start());
        int ordinal = Scene60201.State.REGISTERED.ordinal();
        Intent good = base(pi).putExtras(fields(1L << ordinal, ordinal, 4567));
        accept(new Intent(good).setAction("wrong")); accept(new Intent(good).setPackage("invalid.example"));
        accept(new Intent(good).setComponent(null)); accept(new Intent(good).setData(Uri.parse("example://wrong")));
        String nonce = good.getStringExtra(DiagnosticWire.NONCE);
        String otherNonce = (nonce.charAt(0) == 'a' ? "b" : "a") + nonce.substring(1);
        accept(new Intent(good).putExtra(DiagnosticWire.NONCE, otherNonce));
        accept(new Intent(good).putExtra(DiagnosticWire.PHASES, 1));
        accept(new Intent(good).putExtra(DiagnosticWire.PHASES, Long.MIN_VALUE));
        accept(new Intent(good).putExtra(DiagnosticWire.LATEST, 999));
        accept(new Intent(good).putExtra(DiagnosticWire.LATEST, Scene60201.State.MODULE_LOADED.ordinal()));
        accept(new Intent(good).putExtra(DiagnosticWire.PID, 0)); accept(new Intent(good).putExtra(DiagnosticWire.PID, 1 << 22));
        accept(new Intent(good).putExtra(DiagnosticWire.PID, "4567"));
        Intent missing = new Intent(good); missing.removeExtra(DiagnosticWire.PID); accept(missing);
        accept(new Intent(good).putExtra("unrelated", "synthetic-value"));
        idle(1000); assertTrue(status().contains("等待微信输入法回执"));
        assertFalse(status().contains("4567")); assertFalse(status().contains("synthetic-value"));
        accept(good); idle(1000); assertTrue(status().contains("PID 4567"));
    }

    @Test public void repeatIsFiniteAndSilenceDoesNotMeanNoInjection() {
        Intent first = start(); PendingIntent pi = token(first);
        idle(1000); idle(1000);
        List<Intent> early = broadcasts(DiagnosticWire.REQUEST); assertEquals(3, early.size());
        for (Intent request : early) {
            assertEquals(first.getStringExtra(DiagnosticWire.NONCE), request.getStringExtra(DiagnosticWire.NONCE));
            assertEquals(first.getLongExtra(DiagnosticWire.UNTIL, -1), request.getLongExtra(DiagnosticWire.UNTIL, -2));
            assertEquals(pi, token(request));
        }
        idle(DiagnosticWire.WINDOW_MS);
        assertTrue(shadowOf(pi).isCanceled()); assertTrue(status().contains("未收到回执"));
        assertTrue(status().contains("不能据此判断模块未注入"));
        int stopped = broadcasts(DiagnosticWire.REQUEST).size(); assertTrue(stopped <= 20);
        idle(5000); assertEquals(stopped, broadcasts(DiagnosticWire.REQUEST).size());
        // The receiver must enforce elapsed time even when the main-thread poll has not woken up.
        PendingIntent next = token(start());
        ShadowSystemClock.simulateDeepSleep(Duration.ofMillis(DiagnosticWire.WINDOW_MS));
        accept(base(next).putExtras(fields(0L, -1, 5678)));
        assertTrue(shadowOf(next).isCanceled()); idle(1000);
        assertTrue(status().contains("未收到回执")); assertFalse(status().contains("5678"));
    }

    @Test public void replacementStopAndDestroyRevokeReplies() throws Exception {
        Intent first = start(), second = start();
        PendingIntent a = token(first), b = token(second);
        assertNotEquals(first.getStringExtra(DiagnosticWire.NONCE), second.getStringExtra(DiagnosticWire.NONCE));
        assertNotEquals(base(a).getData(), base(b).getData()); assertNotEquals(a, b);
        assertThrows(PendingIntent.CanceledException.class, () -> a.send());
        accept(base(a).putExtras(fields(0L, -1, 6789))); idle(1000); assertFalse(status().contains("6789"));
        controller.pause().stop(); assertThrows(PendingIntent.CanceledException.class, () -> b.send());
        int stopped = broadcasts(DiagnosticWire.REQUEST).size(); idle(5000);
        assertEquals(stopped, broadcasts(DiagnosticWire.REQUEST).size());
        controller.restart().start().resume(); assertEquals(stopped, broadcasts(DiagnosticWire.REQUEST).size());
        PendingIntent c = token(start()); controller.close(); controller = null;
        assertThrows(PendingIntent.CanceledException.class, () -> c.send());
    }

    @Test public void loggingPersistsOnlyPolicyAndNeverStartsAProbe() {
        Switch logSwitch = widget("logs"); assertFalse(logSwitch.isChecked()); logSwitch.performClick();
        Intent config = last(DiagnosticWire.REQUEST); assertEquals(Build60201.APP, config.getPackage());
        assertTrue(config.getBooleanExtra(DiagnosticWire.LOGS, false));
        assertEquals(Collections.singleton(DiagnosticWire.LOGS), config.getExtras().keySet());
        assertEquals(Collections.singletonMap(DiagnosticWire.LOGS, true),
                activity.getSharedPreferences("diagnostic_settings", Context.MODE_PRIVATE).getAll());
        controller.close(); create(null); assertTrue(this.<Switch>widget("logs").isChecked());
        for (Intent onlyConfig : broadcasts(DiagnosticWire.REQUEST))
            assertEquals(Collections.singleton(DiagnosticWire.LOGS), onlyConfig.getExtras().keySet());
        assertTrue(start().getBooleanExtra(DiagnosticWire.LOGS, false));
        this.<Switch>widget("logs").performClick();
        assertEquals(Collections.singleton(DiagnosticWire.LOGS), last(DiagnosticWire.REQUEST).getExtras().keySet());
        assertFalse(last(DiagnosticWire.REQUEST).getBooleanExtra(DiagnosticWire.LOGS, true));
        idle(1000); assertFalse(last(DiagnosticWire.REQUEST).getBooleanExtra(DiagnosticWire.LOGS, true));
        assertNotNull(token(last(DiagnosticWire.REQUEST)));
    }

    @Test @Config(sdk = 30) public void legacyReplyStillAcceptsFillInWithoutMutableFlag() throws Exception {
        PendingIntent pi = token(start());
        assertEquals(0, shadowOf(pi).getFlags() & (PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_MUTABLE));
        assertEquals(new ComponentName(activity, DiagnosticResultReceiver.class), base(pi).getComponent());
        sendAsHost(pi, fields(0L, -1, 7890)); idle(1000);
        assertTrue(status().contains("PID 7890"));
    }
}
