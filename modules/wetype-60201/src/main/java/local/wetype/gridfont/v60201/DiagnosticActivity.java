package local.wetype.gridfont.v60201;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** The only editor here is a disposable Android text field. Its contents are never consulted. */
public final class DiagnosticActivity extends Activity {
    private static final long INTERVAL_MS = 1000L;
    private static final String PREFS = "diagnostic_settings";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::pollOnce;
    private SharedPreferences prefs;
    private DiagnosticRun run;
    private EditText editor;
    private TextView status;
    private Switch logs;
    private boolean visible, syncingSwitch;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setTitle("微信输入法模块诊断");
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((v, insets) -> {
                // One union, not IME + navigation bar: they occupy overlapping space.
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        } else scroll.setFitsSystemWindows(true);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(20));
        page.setFocusableInTouchMode(true);
        scroll.addView(page);

        text(page, "微信输入法模块诊断", 23);
        text(page, "点「测试」后，再点空白框调出微信输入法。请切到中文拼音九键；键盘有原生侧候选栏时才会尝试双栏。无需输入文字，页面不会切换默认输入法。", 16);
        Button test = new Button(this);
        test.setText("测试（20 秒）"); test.setTag("diag.test"); page.addView(test);
        test.setOnClickListener(v -> startProbe());

        editor = new EditText(this);
        editor.setTag("diag.editor"); editor.setSingleLine(true);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        editor.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editor.setHint("点此展开键盘，无需输入");
        editor.setSaveEnabled(false); editor.setSaveFromParentEnabled(false);
        editor.setFreezesText(false);
        editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 29)
            editor.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        page.addView(editor);

        status = text(page, "尚未测试。", 16); status.setTag("diag.status");
        text(page, "日志设置", 19);
        logs = new Switch(this); logs.setTag("diag.logs"); logs.setSaveEnabled(false);
        logs.setText("记录固定阶段日志"); logs.setMinHeight(dp(48)); page.addView(logs);
        logs.setChecked(prefs.getBoolean(DiagnosticWire.LOGS, false));
        logs.setOnCheckedChangeListener((button, checked) -> {
            if (syncingSwitch) return;
            prefs.edit().putBoolean(DiagnosticWire.LOGS, checked).apply();
            sendConfig(checked);
        });
        text(page, "默认关闭。已运行的输入法进程收到开关后立即生效；进程重启后，请回到本页重新发送设置。日志只含阶段名，不记录测试框、输入内容或候选词。", 14);
        page.requestFocus(); setContentView(scroll); scroll.requestApplyInsets();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView text(LinearLayout page, String value, int sp) {
        TextView v = new TextView(this); v.setText(value); v.setTextSize(sp);
        v.setPadding(0, dp(6), 0, dp(8)); page.addView(v); return v;
    }

    @Override protected void onStart() {
        super.onStart(); visible = true;
        boolean enabled = prefs.getBoolean(DiagnosticWire.LOGS, false);
        syncingSwitch = true;
        try { logs.setChecked(enabled); } finally { syncingSwitch = false; }
        // A saved, explicit logging choice may be reapplied. Opening this page never starts a probe.
        if (prefs.contains(DiagnosticWire.LOGS)) sendConfig(enabled);
    }

    private void sendConfig(boolean checked) {
        try { DiagnosticRun.configure(this, checked); }
        catch (RuntimeException denied) { status.setText("开关已保存，未能将设置发送给输入法。可稍后返回本页重试。"); }
    }

    private void startProbe() {
        if (!visible) return;
        main.removeCallbacks(poll);
        try {
            run = DiagnosticRun.start(this);
            pollOnce();
        } catch (RuntimeException unavailable) {
            clearRun(); status.setText("未能开始测试，无法判断是否已注入。请稍后重试。");
        }
    }

    private void pollOnce() {
        DiagnosticRun r = run;
        if (!visible || r == null) return;
        long left = r.until - SystemClock.elapsedRealtime();
        if (left <= 0 || !r.active()) {
            status.setText(describe(r, 0)); clearRun(); return;
        }
        try { r.request(this, prefs.getBoolean(DiagnosticWire.LOGS, false)); }
        catch (RuntimeException denied) {
            clearRun(); status.setText("请求未能发出，无法判断是否已注入。"); return;
        }
        status.setText(describe(r, left));
        main.postDelayed(poll, Math.min(INTERVAL_MS, left));
    }

    private static String describe(DiagnosticRun r, long left) {
        String prefix = left > 0 ? "测试中 · 剩余 " + ((left + 999) / 1000) + " 秒\n" : "测试已结束\n";
        if (r.pid() == 0) return prefix + (left > 0 ? "等待微信输入法回执。可点上方空白框展开键盘。"
                : "未收到回执，不能据此判断模块未注入。请确认微信输入法已打开，再点测试。");
        StringBuilder s = new StringBuilder(prefix).append("已收到微信输入法进程回执（PID ").append(r.pid()).append("）。");
        if (r.latest() < 0) return s.append("尚未报告任何阶段；不能确认挂载或按键效果。").toString();
        Scene60201.State[] states = Scene60201.State.values();
        s.append("\n最近记录：").append(label(states[r.latest()])).append("\n本进程曾报告：");
        boolean first = true;
        for (Scene60201.State state : states) if ((r.phases() & (1L << state.ordinal())) != 0) {
            if (!first) s.append("、"); first = false; s.append(label(state));
        }
        return s.append("\n阶段是该进程的历史记录，不等于当前键盘已挂载或按键有效。").toString();
    }

    private static String label(Scene60201.State state) {
        String meaning = switch (state) {
            case MODULE_LOADED -> "模块加载";
            case PACKAGE_READY -> "宿主就绪";
            case REGISTERED -> "入口注册";
            case INPUT_ROOT, DRAWING_ROOT -> "识别输入法根视图";
            case FOUND_T9 -> "识别九键";
            case MOUNTED -> "曾挂载数字区";
            case FINISHED -> "输入视图结束";
            case WAIT_WIDE, NATIVE_REGION_WAIT -> "等待可用侧栏";
            case NATIVE_STAGED -> "数字区待布局验证";
            case NATIVE_ADJUST_READY -> "原生调节路径就绪";
            case ARCHIVE_REJECTED -> "宿主分发不匹配";
            case REGISTRATION_UNAVAILABLE, NATIVE_BINDING_UNAVAILABLE, WIDE_BINDING_UNAVAILABLE -> "绑定不可用";
            case SERVICE_SKIP, LAYOUT_SKIP -> "跳过入口";
            case NO_TARGET, MULTIPLE -> "未确定唯一目标九键";
            case FLOATING -> "浮窗或无法确认窗口模式";
            case GEOMETRY -> "键区几何不满足条件";
            case HOST_SKIP -> "未接管此宿主场景";
            case HOST_VERSION_REJECTED -> "安装的宿主版本不匹配";
            case WIDE_OWNER_UNAVAILABLE -> "未确认侧栏属于当前键盘";
            case NATIVE_PROBE_REJECTED, NATIVE_STAGE_REJECTED, NATIVE_POST_LAYOUT_REJECTED -> "原生数字区未通过校验";
            case S4_INFLATION_REJECTED -> "未构造出原生 123 数字键盘";
            case S4_LAYOUT_REJECTED -> "原生数字键盘的尺寸或属性异常";
            case S4_KEY_MAP_REJECTED -> "实际数字键未齐";
            case S4_PLACEMENT_REJECTED -> "键帽或触摸热区放不下或有重叠";
            default -> null;
        };
        return meaning == null ? state.name() : meaning + "（" + state.name() + "）";
    }

    private void clearRun() {
        main.removeCallbacks(poll);
        if (run != null) { run.cancel(); run = null; }
    }

    @Override protected void onStop() {
        visible = false;
        if (run != null) status.setText("已离开测试页，上一次测试已停止。");
        clearRun(); editor.setText(null); // Discard without reading or persisting.
        super.onStop();
    }

    @Override protected void onDestroy() { visible = false; clearRun(); super.onDestroy(); }
}
