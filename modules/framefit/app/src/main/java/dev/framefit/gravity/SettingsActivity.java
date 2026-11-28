package dev.framefit.gravity;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserManager;
import android.view.View;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Module-app UI only. It never loads the compileOnly injected-process API. */
public final class SettingsActivity extends Activity {
    private static final String GROUP = "framefit";
    private static final String KEY = "position";
    private static final String LOG_KEY = "debug_log";

    private enum Position {
        LEFT("left", "左"), DEFAULT("default", "默认"), RIGHT("right", "右");

        final String value;
        final String label;

        Position(String value, String label) {
            this.value = value;
            this.label = label;
        }

        static Position decode(Object value) {
            if (value == null) return DEFAULT;
            for (Position p : values()) if (p.value.equals(value)) return p;
            return null;
        }
    }

    private SettingsPanel panel;
    private boolean systemUser;

    @Override protected void onCreate(Bundle savedInstanceState) {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setTheme(night ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(savedInstanceState);

        // Only retain a preview value across configuration changes in this process. Do not
        // put it in a preference, remote transaction, or saved-instance-state bundle.
        Object carry = getLastNonConfigurationInstance();
        int percent = carry instanceof Integer ? (Integer) carry : 100;
        panel = new SettingsPanel(this, night, percent, new SettingsPanel.Actions() {
            @Override public void select(String value) {
                Position p = Position.decode(value);
                if (systemUser && p != null) Bridge.INSTANCE.save(p);
            }
            @Override public void refresh() { if (systemUser) Bridge.INSTANCE.load(); }
            @Override public void debugLog(boolean on) { if (systemUser) Bridge.INSTANCE.saveLog(on); }
        });
        getWindow().setStatusBarColor(panel.pageColor());
        getWindow().setNavigationBarColor(panel.pageColor());
        if (!night) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        setContentView(panel);

        UserManager users = getSystemService(UserManager.class);
        systemUser = users != null && users.isSystemUser();
        render(null, false, false, systemUser ? Bridge.OFFLINE
                : "请在设备的系统用户（用户 0）下打开本页。其他用户的模块设置与系统框架不共享，无法在此保存。", null);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return panel == null ? null : Integer.valueOf(panel.previewPercent());
    }

    @Override protected void onStart() {
        super.onStart();
        if (systemUser) Bridge.INSTANCE.attach(this);
    }

    @Override protected void onStop() {
        if (systemUser) Bridge.INSTANCE.detach(this);
        super.onStop();
    }

    private void render(Position selected, boolean editable, boolean canRefresh, String message, Boolean logOn) {
        panel.render(selected == null ? null : selected.value, editable, canRefresh, message);
        panel.renderLog(logOn, editable);
    }

    /** ServiceHelper 102 has ONE process-wide listener and caches binders received before registration. */
    private static final class Bridge implements XposedServiceHelper.OnServiceListener {
        static final Bridge INSTANCE = new Bridge();
        static final String OFFLINE = "未连接 LSPosed 服务，无法读取或保存。请在管理器确认模块已启用、框架支持 API 102，再重新打开本页。";
        private static final String POSITION_UNKNOWN = "位置保存未获确认，当前值未知。请重新选择所需位置。";
        private static final String LOG_UNKNOWN = "布局诊断保存未获确认，当前值未知。请明确选择开启或关闭。";
        private final Handler main = new Handler(Looper.getMainLooper());
        private final ExecutorService io = Executors.newSingleThreadExecutor();
        // All mutable state below lives on the main thread; the worker never captures an Activity.
        private final Set<SettingsActivity> visible = new HashSet<>();
        private boolean registered;
        private XposedService service;
        private SharedPreferences prefs;
        private Position confirmed;
        private Boolean logOn;
        private boolean busy;
        private boolean positionUncertain;
        private boolean logUncertain;
        private long generation;
        private String message = OFFLINE;
        private String targetHint = "";

        void attach(SettingsActivity activity) {
            boolean first = visible.isEmpty();
            visible.add(activity);
            if (!registered) {
                registered = true;
                XposedServiceHelper.registerListener(this);
            }
            if (first && service != null && !busy) load();
            else publish();
        }

        void detach(SettingsActivity activity) {
            visible.remove(activity);
        }

        @Override public void onServiceBind(XposedService connected) {
            main.post(() -> {
                // A repeated notification for the same service is not a fresh preference cache.
                if (service != connected) switchService(connected);
                if (!visible.isEmpty() && !busy) load();
            });
        }

        @Override public void onServiceDied(XposedService dead) {
            main.post(() -> {
                if (service == dead) switchService(null);  // An older binder may die after a rebind.
            });
        }

        private void switchService(XposedService next) {
            generation++; // Ignore late reads/writes from the previous service.
            service = next;
            prefs = null;
            confirmed = null;
            logOn = null;
            busy = false;
            positionUncertain = false;
            logUncertain = false;
            message = next == null ? OFFLINE : "正在连接框架…";
            targetHint = "";
            publish();
        }

        void load() {
            if (service == null || busy) return;
            final XposedService peer = service;
            final boolean distrustPosition = positionUncertain;
            final boolean distrustLog = logUncertain;
            final long ticket = ++generation;
            prefs = null;
            confirmed = null;
            logOn = null;
            busy = true;
            message = "正在读取框架设置…";
            targetHint = "";
            publish();
            io.execute(() -> {
                try {
                    int api = peer.getApiVersion();
                    if (api < XposedService.API_102) {
                        readResult(ticket, null, null, null, "框架服务 API 为 " + api + "，此模块需要 102 或以上版本，无法保存。", "");
                        return;
                    }
                    long caps = peer.getFrameworkProperties();
                    if ((caps & XposedService.PROP_CAP_REMOTE) == 0 || (caps & XposedService.PROP_CAP_SYSTEM) == 0) {
                        readResult(ticket, null, null, null, "当前框架不支持远程偏好或系统进程模块，无法使用此设置。", "");
                        return;
                    }
                    SharedPreferences remote = peer.getRemotePreferences(GROUP);
                    // In service 102.0.0, Editor.commit updates its local map BEFORE the Binder call.
                    // getRemotePreferences also caches instances. A failed commit poisons cached reads.
                    java.util.Map<String, ?> values = remote.getAll();
                    Position read = distrustPosition ? null : Position.decode(values.get(KEY));
                    Boolean log = null; // unknown is distinct from an explicit (or default) false
                    if (!distrustLog) {
                        Object raw = values.get(LOG_KEY);
                        if (!values.containsKey(LOG_KEY)) log = Boolean.FALSE;
                        else if (raw instanceof Boolean) log = (Boolean) raw;
                    }
                    String info = distrustPosition ? "已读取可核实的设置。" : read == null
                            ? "已有位置无法识别，按默认处理。请选择位置以重新保存。"
                            : "当前设置：" + read.label + "。";
                    if (!distrustLog && log == null) info += "\n布局诊断选项无法识别，请重新选择开启或关闭。";
                    readResult(ticket, remote, read, log, info, targetStatus(peer));
                } catch (RuntimeException e) {
                    readResult(ticket, null, null, null, "无法读取框架设置。请检查模块是否已启用，再刷新状态。", "");
                }
            });
        }

        private void readResult(long ticket, SharedPreferences remote, Position read, Boolean log, String info, String hint) {
            main.post(() -> {
                if (ticket != generation) return;
                prefs = remote;
                confirmed = read;
                logOn = log;
                busy = false;
                message = info;
                targetHint = hint;
                publish();
            });
        }

        // A connected preference service is NOT proof the system target loaded the module or a hook ran.
        private static String targetStatus(XposedService peer) {
            try {
                for (HookedTarget t : peer.getRunningTargets()) {
                    String name = t.getProcessName();
                    if (t.getUid() == Process.SYSTEM_UID && ("system_server".equals(name) || "system".equals(name))) {
                        return t.getState() == HookedTarget.State.UP_TO_DATE
                                ? "框架已报告系统进程加载了本版模块；实际位置取决于系统重新布局。"
                                : "系统进程中的模块不是最新就绪状态。请在管理器检查。";
                    }
                }
                return "框架尚未报告系统进程加载本模块。可先保存；请在 LSPosed 检查模块开关和「系统框架」作用域。";
            } catch (RuntimeException e) {
                return "暂时无法核实系统进程是否加载模块。能保存设置不等于画幅已改变。";
            }
        }

        void save(Position wanted) {
            if (busy || prefs == null || visible.isEmpty()) return;
            final SharedPreferences remote = prefs;
            final long ticket = ++generation;
            busy = true;
            message = "正在保存「" + wanted.label + "」…";
            publish();
            io.execute(() -> {
                boolean acknowledged;
                try {
                    acknowledged = remote.edit().putString(KEY, wanted.value).commit();
                } catch (RuntimeException e) {
                    acknowledged = false;
                }
                final boolean ok = acknowledged;
                main.post(() -> {
                    if (ticket != generation) return;
                    busy = false;
                    positionUncertain = !ok;
                    confirmed = ok ? wanted : null;
                    message = ok ? "框架已确认保存：「" + wanted.label + "」。" : "未能确认保存。";
                    publish();
                });
            });
        }

        void saveLog(boolean on) {
            if (busy || prefs == null || visible.isEmpty()) return;
            final SharedPreferences remote = prefs;
            final long ticket = ++generation;
            busy = true;
            message = "正在保存诊断日志开关…";
            publish();
            io.execute(() -> {
                boolean acknowledged;
                try { acknowledged = remote.edit().putBoolean(LOG_KEY, on).commit(); }
                catch (RuntimeException e) { acknowledged = false; }
                final boolean ok = acknowledged;
                main.post(() -> {
                    if (ticket != generation) return;
                    busy = false;
                    logUncertain = !ok;
                    logOn = ok ? Boolean.valueOf(on) : null;
                    message = ok ? "框架已确认保存：LSPosed 布局诊断" + (on ? "开启。" : "关闭。") : "未能确认保存。";
                    publish();
                });
            });
        }

        private void publish() {
            String info = message;
            if (prefs != null && positionUncertain) info += "\n" + POSITION_UNKNOWN;
            if (prefs != null && logUncertain) info += "\n" + LOG_UNKNOWN;
            if (!targetHint.isEmpty()) info += "\n\n" + targetHint;
            for (SettingsActivity a : visible) {
                a.render(confirmed, prefs != null && !busy, service != null && !busy, info, logOn);
            }
        }
    }
}
