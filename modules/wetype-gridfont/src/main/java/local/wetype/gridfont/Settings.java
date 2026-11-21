package local.wetype.gridfont;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.Locale;

public final class Settings extends Activity implements XposedServiceHelper.OnServiceListener {
    // Keep constants here: the settings process does not have the compileOnly Xposed API.
    private static final String GROUP = "grid_font", KEY = "percent";
    private static final String TOP_NUMBER_PAD = "top_number_pad";
    private SeekBar slider;
    private Switch topNumberPad;
    private TextView number, preview, status;
    private SharedPreferences remote;
    private XposedService active;
    private static boolean registered;
    private static Settings current;
    private static XposedService latest;

    private static final XposedServiceHelper.OnServiceListener BRIDGE = new XposedServiceHelper.OnServiceListener() {
        @Override public void onServiceBind(XposedService service) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                latest = service;
                if (current != null) current.onServiceBind(service);
            });
        }
        @Override public void onServiceDied(XposedService service) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (latest == service) latest = null;
                if (current != null) current.onServiceDied(service);
            });
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("双栏九宫格设置");
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int p = Math.round(24 * getResources().getDisplayMetrics().density);
        column.setPadding(p, p, p, p);
        scroll.addView(column);
        setContentView(scroll);
        text(column).setText("微信输入法 4.0.1 · 双栏九宫格（横竖屏通用）\n\n候选词基础字号");
        number = text(column);
        number.setTextSize(28);
        slider = new SeekBar(this);
        slider.setMax(100);
        slider.setContentDescription("候选词字号，80% 到 180%");
        slider.setEnabled(false);
        column.addView(slider);
        preview = text(column);
        preview.setText("你好　你敢　你喊");
        preview.setPadding(0, p, 0, p);
        status = text(column);
        status.setText("等待 LSPosed API 102。请确认模块已启用，并勾选微信输入法。");
        render(125);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { render(progress + 80); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { save(bar.getProgress() + 80); }
        });
        // Accessibility and keyboard changing the slider do not necessarily issue a touch-stop callback.
        slider.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) save(slider.getProgress() + 80);
            return false;
        });
        TextView apply = new android.widget.Button(this);
        apply.setText("保存字号");
        apply.setOnClickListener(v -> save(slider.getProgress() + 80));
        column.addView(apply);
        topNumberPad = new Switch(this);
        topNumberPad.setText("顶部候选栏＋侧边数字键盘");
        topNumberPad.setEnabled(false);
        topNumberPad.setPadding(0, p, 0, p / 2);
        topNumberPad.setOnClickListener(v -> saveKeyboardLayout());
        column.addView(topNumberPad);
        text(column).setText("适用于双栏九宫格。用键盘工具栏的左右切换按钮交换九宫格和数字区。开关修改后需要重启微信输入法。");
        current = this;
        if (!registered) {
            registered = true;
            XposedServiceHelper.registerListener(BRIDGE);
        }
        if (latest != null) onServiceBind(latest);
    }

    private TextView text(LinearLayout column) {
        TextView result = new TextView(this);
        column.addView(result);
        return result;
    }
    private void render(int percent) {
        number.setText(String.format(Locale.ROOT, "%d%%", percent));
        preview.setTextSize(16 * percent / 100f);
    }
    private void save(int percent) {
        if (remote == null) return;
        try {
            boolean stored = remote.edit().putInt(KEY, percent).commit();
            status.setText(stored ? "已保存。下次创建候选格时应用；也可以停止微信输入法再打开。" : "保存失败，请检查 LSPosed 服务。");
        } catch (RuntimeException e) {
            status.setText("保存失败，请检查 LSPosed 服务。");
        }
    }
    private void saveKeyboardLayout() {
        if (remote == null) return;
        boolean enabled = topNumberPad.isChecked();
        try {
            if (remote.edit().putBoolean(TOP_NUMBER_PAD, enabled).commit()) {
                status.setText("布局已保存。请停止微信输入法，再重新唤出键盘。");
                return;
            }
        } catch (RuntimeException ignored) {
            // Restore the switch to its previous value when saving fails.
        }
        topNumberPad.setChecked(!enabled);
        status.setText("布局保存失败，请检查 LSPosed 服务。");
    }

    @Override public void onServiceBind(XposedService service) {
        active = service;
        try {
            remote = service.getRemotePreferences(GROUP);
            if (!remote.contains(KEY)) {
                SharedPreferences previous = getSharedPreferences(GROUP, MODE_PRIVATE);
                if (previous.contains(KEY)) remote.edit().putInt(KEY, Math.max(80, Math.min(180, previous.getInt(KEY, 125)))).commit();
            }
            int percent = Math.max(80, Math.min(180, remote.getInt(KEY, 125)));
            slider.setProgress(percent - 80);
            render(percent);
            slider.setEnabled(true);
            topNumberPad.setChecked(remote.getBoolean(TOP_NUMBER_PAD, false));
            topNumberPad.setEnabled(true);
            status.setText("100% 为原字号。格子宽度随候选词长短变化，字号以上方滑杆为准。预览仅展示基础字号，松手自动保存。");
        } catch (RuntimeException e) {
            remote = null;
            slider.setEnabled(false);
            topNumberPad.setEnabled(false);
            status.setText("无法读取远程设置，请确认 LSPosed 支持 API 102 并启用此模块。");
        }
    }
    @Override public void onServiceDied(XposedService service) {
        if (active != service) return;
        active = null;
        remote = null;
        slider.setEnabled(false);
        topNumberPad.setEnabled(false);
        status.setText("LSPosed 服务已断开。");
    }
    @Override protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
