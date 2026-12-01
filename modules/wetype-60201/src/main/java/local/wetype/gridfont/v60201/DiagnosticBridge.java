package local.wetype.gridfont.v60201;

import android.app.Application;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;

/** App-to-host requests require the module's signature permission; replies use its private callback. */
final class DiagnosticBridge {
    private final DiagnosticTrace trace;
    private boolean attached;

    DiagnosticBridge(DiagnosticTrace trace) { this.trace = trace; }

    synchronized boolean attach(Application app, ApplicationInfo module) {
        if (attached) return true;
        // Process name was checked at the entry before installing this one-shot observation.
        // Do not require a build-specific Application subclass: the UI must be able to report
        // ARCHIVE_REJECTED even when WeType has updated or changed its host class hierarchy.
        if (app == null || !Build60201.APP.equals(app.getPackageName()) || app.getApplicationInfo().uid != Process.myUid()
                || module == null || !isModulePackage(module.packageName) || module.uid <= 0
                || !Process.myUserHandle().equals(UserHandle.getUserHandleForUid(module.uid))) return false;
        String modulePackage = module.packageName;
        int moduleUid = module.uid;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent request) {
                receive(context, request, modulePackage, moduleUid);
            }
        };
        IntentFilter filter = new IntentFilter(DiagnosticWire.REQUEST);
        String permission = DiagnosticWire.permission(modulePackage);
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, permission, null, Context.RECEIVER_EXPORTED);
            else app.registerReceiver(receiver, filter, permission, null);
            attached = true;
            return true;
        } catch (RuntimeException | LinkageError denied) { return false; }
    }

    private static boolean isModulePackage(String pkg) {
        return "local.wetype.gridfont".equals(pkg) || (pkg != null && pkg.matches("local\\.wetype\\.gridfont\\.nativetrial[0-9]+"));
    }

    // The receiver exists only in the checked host process. It never takes a text/command payload,
    // saves a reply token, starts an activity, changes scope, or interacts with an editor.
    @SuppressWarnings("deprecation")
    void receive(Context context, Intent request, String modulePackage, int moduleUid) {
        if (request == null || !DiagnosticWire.REQUEST.equals(request.getAction())
                || !Build60201.APP.equals(request.getPackage())) return;
        try {
            if (!request.hasExtra(DiagnosticWire.NONCE) && !request.hasExtra(DiagnosticWire.REPLY)
                    && !request.hasExtra(DiagnosticWire.UNTIL)) {
                if (request.hasExtra(DiagnosticWire.LOGS)) trace.setLogging(request.getBooleanExtra(DiagnosticWire.LOGS, false));
                return;
            }
            String nonce = request.getStringExtra(DiagnosticWire.NONCE);
            if (!DiagnosticWire.validNonce(nonce) || !DiagnosticWire.validDeadline(SystemClock.elapsedRealtime(),
                    request.getLongExtra(DiagnosticWire.UNTIL, 0))) return;
            PendingIntent reply = Build.VERSION.SDK_INT >= 33
                    ? request.getParcelableExtra(DiagnosticWire.REPLY, PendingIntent.class)
                    : (PendingIntent) request.getParcelableExtra(DiagnosticWire.REPLY);
            if (reply == null || !modulePackage.equals(reply.getCreatorPackage())
                    || reply.getCreatorUid() != moduleUid
                    || (Build.VERSION.SDK_INT >= 31 && (!reply.isBroadcast() || reply.isImmutable()))) return;
            trace.setLogging(request.getBooleanExtra(DiagnosticWire.LOGS, false));
            var state = trace.snapshot();
            Intent fields = new Intent().putExtra(DiagnosticWire.PHASES, state.phases())
                    .putExtra(DiagnosticWire.LATEST, state.latest()).putExtra(DiagnosticWire.PID, Process.myPid());
            reply.send(context, 0, fields);
        } catch (PendingIntent.CanceledException | RuntimeException | LinkageError unavailable) {
            // A destroyed/expired UI or unsupported framework is not a keyboard failure.
        }
    }
}
