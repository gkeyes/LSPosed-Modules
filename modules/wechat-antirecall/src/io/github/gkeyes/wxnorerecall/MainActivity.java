package io.github.gkeyes.wxnorerecall;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Module UI: activation state, resolved hook descriptors, toggles and the intercept log. */
public final class MainActivity extends Activity {

    private static final int PAD = 28;

    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());

    private TextView mStatus;
    private LinearLayout mEvents;
    private LinearLayout mToggles;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(PAD, PAD, PAD, PAD);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("微信防撤回");
        title.setTextSize(24);
        title.setPadding(0, 0, 0, PAD / 2);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("LSPosed · LibXposed API 102 · 自适应升级");
        subtitle.setTextColor(Color.GRAY);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, 0, 0, PAD);
        root.addView(subtitle);

        mStatus = new TextView(this);
        mStatus.setTextSize(14);
        mStatus.setPadding(0, 0, 0, PAD);
        root.addView(mStatus);

        TextView togglesTitle = new TextView(this);
        togglesTitle.setText("开关（立即生效，无需重启微信）");
        togglesTitle.setTextSize(16);
        togglesTitle.setPadding(0, 0, 0, PAD / 2);
        root.addView(togglesTitle);

        mToggles = new LinearLayout(this);
        mToggles.setOrientation(LinearLayout.VERTICAL);
        root.addView(mToggles);

        TextView eventsTitle = new TextView(this);
        eventsTitle.setText("拦截记录");
        eventsTitle.setTextSize(16);
        eventsTitle.setPadding(0, PAD, 0, PAD / 2);
        root.addView(eventsTitle);

        mEvents = new LinearLayout(this);
        mEvents.setOrientation(LinearLayout.VERTICAL);
        root.addView(mEvents);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, PAD, 0, 0);
        Button refresh = new Button(this);
        refresh.setText("刷新");
        refresh.setOnClickListener(v -> render());
        buttons.addView(refresh);
        Button clear = new Button(this);
        clear.setText("清空记录");
        clear.setOnClickListener(v -> {
            getContentResolver().call(android.net.Uri.parse("content://" + Const.AUTHORITY),
                    "clear_events", null, null);
            render();
        });
        buttons.addView(clear);
        root.addView(buttons);

        setContentView(scroll);
        buildToggles();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void buildToggles() {
        mToggles.removeAllViews();
        addToggle(Const.K_BLOCK_PEER, "拦截对方撤回", true);
        addToggle(Const.K_BLOCK_SELF, "拦截自己撤回（自己的消息也保留）", true);
        addToggle(Const.K_TOAST, "拦截时 Toast 提示", true);
        addToggle(Const.K_REWRITE_TIP, "把系统提示改写成「尝试撤回」", true);
        addToggle(Const.K_DB_NET, "数据库兜底拦截（防 hook 失效）", true);
        addToggle(Const.K_LOG_EVENTS, "记录拦截事件到本页", true);
    }

    private void addToggle(final String key, String label, boolean def) {
        SharedPreferences p = getSharedPreferences(Const.PREFS, MODE_PRIVATE);
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(15);
        sw.setChecked(p.getBoolean(key, def));
        sw.setPadding(0, 12, 0, 12);
        sw.setOnCheckedChangeListener((buttonView, isChecked) ->
                getSharedPreferences(Const.PREFS, MODE_PRIVATE).edit().putBoolean(key, isChecked).apply());
        mToggles.addView(sw);
    }

    private void render() {
        JSONObject st = StatusProvider.status(this);
        StringBuilder sb = new StringBuilder();
        String state = st.optString("state", "");
        boolean ok = "ok".equals(state);
        boolean partial = "partial".equals(state);
        String head = ok ? "● 已生效" : partial ? "● 部分生效（仅数据库兜底）" : "● 未收到上报";
        sb.append(head).append("\n\n");
        sb.append("微信版本：").append(st.optString("wechat", "未知")).append('\n');
        sb.append("框架：").append(st.optString("framework", "?")).append("  API ")
                .append(st.optInt("api", -1)).append('\n');
        sb.append("上报方式：").append(st.optString("how", "-")).append('\n');
        long ts = st.optLong("ts", 0);
        if (ts > 0) sb.append("上报时间：").append(fmt.format(new Date(ts))).append('\n');
        sb.append("\nHook 层：\n");
        sb.append("  系统提示解析 ").append(st.optBoolean("xmlOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("xml"))).append('\n');
        sb.append("  sysmsg 分发 ").append(st.optBoolean("guardOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("guard"))).append('\n');
        sb.append("  对方撤回 ").append(st.optBoolean("peerOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("peer"))).append('\n');
        sb.append("  自己撤回 ").append(st.optBoolean("selfOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("self"))).append('\n');
        sb.append("  消息存储 ").append(st.optBoolean("storageOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("storage"))).append('\n');
        sb.append("  消息类型 ").append(st.optBoolean("msgGuardOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("msgGuard"))).append('\n');
        sb.append("  撤回监听 ").append(st.optBoolean("listenerOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("listener"))).append('\n');
        sb.append("  数据库兜底 ").append(st.optBoolean("dbOk") ? "✔ " : "✘ ")
                .append(shorten(st.optString("db")));
        mStatus.setText(sb.toString());
        mStatus.setTextColor(ok ? Color.rgb(22, 120, 60)
                : partial ? Color.rgb(180, 120, 0) : Color.rgb(160, 40, 40));

        JSONArray arr = StatusProvider.events(this);
        mEvents.removeAllViews();
        if (arr.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无。拦截到一次撤回后会出现在这里。");
            empty.setTextColor(Color.GRAY);
            mEvents.addView(empty);
            return;
        }
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            TextView tv = new TextView(this);
            tv.setTextSize(13);
            tv.setPadding(0, 6, 0, 6);
            String kind = o.optString("kind", "?");
            String talker = o.optString("talker", "");
            String tip = o.optString("tip", "");
            if (TextUtils.isEmpty(tip)) tip = "（无提示文本）";
            tv.setText(fmt.format(new Date(o.optLong("ts", 0))) + "  [" + kind + "]  "
                    + (talker.isEmpty() ? "" : talker + "  ") + tip);
            mEvents.addView(tv);
            View line = new View(this);
            line.setBackgroundColor(Color.argb(30, 0, 0, 0));
            line.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            mEvents.addView(line);
        }
    }

    private static String shorten(String desc) {
        if (desc == null || desc.isEmpty()) return "";
        if (desc.length() <= 64) return desc;
        return desc.substring(0, 61) + "…";
    }
}
