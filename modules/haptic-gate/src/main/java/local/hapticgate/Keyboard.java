package local.hapticgate;

import android.app.Application;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;
import android.view.inputmethod.InputMethod;
import io.github.libxposed.api.XposedModuleInterface;
import java.io.IOException;
import java.util.Arrays;

final class Keyboard implements Vibration.Snapshot {
    private static final String PKG = "com.tencent.wetype", TAG = Gate.TAG;
    private static final String CACHE = "vibration.route.v1", BUILD = "vibration.build.v1";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Keyboard active;
    private static boolean waiting;
    private final Application app;
    private final SharedPreferences prefs;
    private final Runnable retry = this::sync;
    private int failures;
    private Vibration setting;
    private boolean pendingCommit;
    private Boolean pendingValue;

    static void install(Gate gate, XposedModuleInterface.PackageReadyParam p) {
        if (!PKG.equals(p.getPackageName())) return;
        // Application startup covers process restarts. The service hook also works if the
        // application callback ran before the module, or the service process was renamed.
        try {
            gate.hook(Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class))
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Application a = (Application) chain.getArg(0);
                        MAIN.post(() -> start(a, false));
                        return result;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "WeType application callback unavailable", e);
        }
        try {
            gate.hook(InputMethodService.class.getDeclaredMethod("onCreate")).intercept(chain -> {
                Object result = chain.proceed();
                Application a = ((InputMethodService) chain.getThisObject()).getApplication();
                MAIN.post(() -> start(a, true));
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "WeType IME callback unavailable", e);
        }
    }

    private static boolean imeProcess(Application a) {
        Intent query = new Intent(InputMethod.SERVICE_INTERFACE).setPackage(PKG);
        var matches = a.getPackageManager().queryIntentServices(query, PackageManager.ResolveInfoFlags.of(0));
        return matches.size() == 1 && matches.get(0).serviceInfo != null
                && Application.getProcessName().equals(matches.get(0).serviceInfo.processName);
    }

    private static void start(Application a, boolean fromService) {
        try {
            if (!PKG.equals(a.getPackageName()) || (!fromService && !imeProcess(a))) return;
            if (active != null) {
                if (fromService && active.setting != null) active.changed();
                return;
            }
            UserManager users = a.getSystemService(UserManager.class);
            if (!users.isUserUnlocked()) {
                if (waiting) return;
                BroadcastReceiver unlock = new BroadcastReceiver() {
                    public void onReceive(Context context, Intent intent) {
                        a.unregisterReceiver(this);
                        waiting = false;
                        start(a, fromService);
                    }
                };
                a.registerReceiver(unlock, new IntentFilter(Intent.ACTION_USER_UNLOCKED), Context.RECEIVER_NOT_EXPORTED);
                waiting = true;
                if (users.isUserUnlocked()) MAIN.post(() -> start(a, fromService));
                return;
            }
            Keyboard keyboard = new Keyboard(a);
            keyboard.resolve();
            active = keyboard;
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError e) {
            Log.w(TAG, "WeType init skipped", e);
        }
    }

    private Keyboard(Application app) {
        this.app = app;
        prefs = app.getSharedPreferences("local.hapticgate.saved.v1", 0);
    }

    private void resolve() throws PackageManager.NameNotFoundException {
        var info = app.getPackageManager().getPackageInfo(PKG, PackageManager.PackageInfoFlags.of(0));
        var ai = app.getApplicationInfo();
        String[] paths = ai.splitSourceDirs == null ? new String[1]
                : Arrays.copyOf(ai.splitSourceDirs, ai.splitSourceDirs.length + 1);
        paths[paths.length - 1] = ai.sourceDir;
        String build = info.getLongVersionCode() + ":" + info.lastUpdateTime + ":" + Arrays.hashCode(paths);
        String cached = build.equals(prefs.getString(BUILD, null)) ? prefs.getString(CACHE, null) : null;
        if (cached != null) {
            try {
                useDirect(cached);
                return;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                prefs.edit().remove(CACHE).apply();
                Log.w(TAG, "WeType cache invalid; rediscovering", e);
            }
        }
        new Thread(() -> {
            try {
                String path = SettingFinder.discover(paths);
                MAIN.post(() -> {
                    try {
                        useDirect(path);
                        prefs.edit().putString(BUILD, build).putString(CACHE, path).apply();
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                        useModel(e);
                    }
                });
            } catch (IOException | RuntimeException | LinkageError e) {
                MAIN.post(() -> useModel(e));
            }
        }, "HapticGate-discovery").start();
    }

    private void useDirect(String path) throws ReflectiveOperationException {
        setting = SettingFinder.bind(app.getClassLoader(), path);
        setting.read(); // Check readiness without changing the user's preference.
        watch("storage");
    }

    private void useModel(Throwable reason) {
        Log.w(TAG, "WeType storage route unavailable; trying settings model", reason);
        try {
            setting = new ModelSetting(app.getClassLoader());
            watch("model");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            active = null;
            Log.w(TAG, "WeType unsupported; no settings changed", e);
        }
    }

    private void watch(String route) {
        Gate.watch(app, MAIN, this::changed);
        Log.i(TAG, "WeType ready: " + route);
    }

    private void changed() {
        MAIN.removeCallbacks(retry);
        failures = 0;
        sync();
    }

    private void sync() {
        try {
            // SharedPreferences updates memory even when a disk commit fails.
            if (pendingCommit && !save(pendingValue)) throw new IOException("Keyboard snapshot still pending");
            Boolean on = Gate.enabled(app);
            if (on == null) throw new IOException("Unknown master switch");
            Vibration.sync(on, this, setting);
            Log.i(TAG, "WeType sync OK; master=" + on);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | IOException e) {
            Log.w(TAG, "WeType sync incomplete", e);
            if (++failures <= 3) MAIN.postDelayed(retry, 500L << failures);
        }
    }

    public Boolean load() {
        return prefs.contains(Vibration.KEY) ? prefs.getBoolean(Vibration.KEY, false) : null;
    }

    public boolean save(Boolean value) {
        var edit = prefs.edit();
        if (value == null) edit.remove(Vibration.KEY); else edit.putBoolean(Vibration.KEY, value);
        pendingValue = value;
        pendingCommit = !edit.commit();
        return !pendingCommit;
    }
}
