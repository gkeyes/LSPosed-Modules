package io.github.gkeyes.themeimport;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.EnumMap;

/** MIUIX-style grouped preferences, shown from the module manager, not the launcher. */
public final class SettingsActivity extends Activity {
    private SettingsApp app;
    private final EnumMap<CatalogConfig.Option, Switch> toggles = new EnumMap<>(CatalogConfig.Option.class);
    private final Runnable refresh = this::refresh;
    private TextView status;
    private int foreground, secondary, cardColor, dividerColor, accent, track;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        app = (SettingsApp) getApplication();
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int background = dark ? 0xff161619 : 0xfff5f5f8;
        foreground = dark ? 0xfff1f1f4 : 0xff18181c;
        secondary = dark ? 0xffaeafb8 : 0xff64646f;
        cardColor = dark ? 0xff232326 : 0xffffffff;
        dividerColor = dark ? 0xff35353b : 0xffeeeef2;
        accent = dark ? 0xff3881ff : 0xff0c62ed;
        track = dark ? 0xff555560 : 0xffd5d5dd;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        LinearLayout content = column();
        content.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        label(content, "LSPosed · 模块设置", 13, secondary, true, 0, 22);
        label(content, "主题壁纸适配", 34, foreground, true, 0, 9).setAccessibilityHeading(true);
        label(content, "各项可单独切换。关闭后使用对应应用的原有目录。", 14, secondary, false, 0, 14);
        label(content, "18 Fold · 主题壁纸与桌面小组件", 12, accent, true, 0, 5);

        String previous = null;
        LinearLayout card = null;
        for (CatalogConfig.Option option : CatalogConfig.Option.values()) {
            if (!option.group.equals(previous)) {
                label(content, option.group, 13, secondary, true, 18, 8).setAccessibilityHeading(true);
                card = column();
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(cardColor);
                shape.setCornerRadius(dp(22));
                card.setBackground(shape);
                card.setClipToOutline(true);
                content.addView(card, new LinearLayout.LayoutParams(-1, -2));
                previous = option.group;
            } else {
                View separator = new View(this);
                separator.setBackgroundColor(dividerColor);
                LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(-1, dp(1));
                rule.setMarginStart(dp(16));
                rule.setMarginEnd(dp(16));
                card.addView(separator, rule);
            }
            addRow(card, option);
        }
        status = label(content, "", 13, secondary, false, 18, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout parent = new LinearLayout(this);
        parent.setOrientation(LinearLayout.VERTICAL);
        return parent;
    }

    private TextView label(LinearLayout parent, String text, int size, int color, boolean bold, int top, int bottom) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(top);
        layout.bottomMargin = dp(bottom);
        parent.addView(view, layout);
        return view;
    }

    private void addRow(LinearLayout parent, CatalogConfig.Option option) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(72));
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        TypedValue background = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true)
                && background.resourceId != 0) row.setBackgroundResource(background.resourceId);
        LinearLayout text = column();
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        label(text, option.title, 16, foreground, true, 0, 0);
        label(text, option.summary, 12, secondary, false, 3, 0);
        Switch toggle = new Switch(this);
        toggle.setContentDescription(option.title + "。" + option.summary);
        toggle.setMinimumHeight(dp(48));
        toggle.setTrackTintList(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},
                {android.R.attr.state_checked}, {}}, new int[]{dividerColor, accent, track}));
        toggle.setThumbTintList(ColorStateList.valueOf(0xffffffff));
        toggle.setEnabled(false);
        LinearLayout.LayoutParams control = new LinearLayout.LayoutParams(-2, -2);
        control.setMarginStart(dp(14));
        row.addView(toggle, control);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setOnClickListener(v -> { if (toggle.isEnabled()) toggle.performClick(); });
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        toggles.put(option, toggle);
    }

    @Override protected void onStart() {
        super.onStart();
        app.refresh = refresh;
        refresh();
    }

    @Override protected void onStop() {
        if (app.refresh == refresh) app.refresh = null;
        super.onStop();
    }

    private void refresh() {
        if (app.service != null) {
            try {
                SharedPreferences prefs = app.service.getRemotePreferences(CatalogConfig.GROUP);
                for (CatalogConfig.Option option : CatalogConfig.Option.values()) bind(toggles.get(option), prefs, option);
                status.setText("桌面小组件开关修改后请重启「智能助理」；其他开关修改后请重启「主题壁纸」。");
                return;
            } catch (RuntimeException ignored) { /* Framework not ready. */ }
        }
        unavailable("未连接到 LSPosed，请确认模块已启用。");
    }

    private void unavailable(String message) {
        for (Switch toggle : toggles.values()) toggle.setEnabled(false);
        status.setText(message);
    }

    private void bind(Switch toggle, SharedPreferences prefs, CatalogConfig.Option option) {
        toggle.setOnCheckedChangeListener(null);
        toggle.setChecked(prefs.getBoolean(option.key, option.defaultEnabled));
        toggle.setEnabled(true);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            try {
                if (prefs.edit().putBoolean(option.key, checked).commit()) return;
            } catch (RuntimeException ignored) { /* Rebind when the service reconnects. */ }
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(!checked);
            unavailable("保存失败，请重新打开设置页后再试。");
        });
    }
}
