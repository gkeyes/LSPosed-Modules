package dev.framefit.gravity;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Native Android Views inspired by Miuix; no web runtime, Compose or privileged API here. */
final class SettingsPanel extends ScrollView {
    interface Actions { void select(String value); void refresh(); void debugLog(boolean on); }
    static final int MIN = 60, MAX = 150, STEP = 5, BASE = 100;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int ID_BASE = 0x00f11000;
    private static final String[] VALUES = {"left", "default", "right"};
    private static final String[] LABELS = {"左", "默认", "右"};
    private static final int[] PRESETS = {MIN, BASE, MAX};
    private static final String LOG_LABEL = "诊断日志（排障用）";

    private final Skin skin;
    private final Actions actions;
    private final LinearLayout page;
    private final PreviewPane preview;
    private final RadioGroup choices;
    private final RadioButton[] radios = new RadioButton[3];
    private final Button[] presets = new Button[3];
    private final SeekBar slider;
    private final TextView output, status;
    private final Button reset, refresh;
    private Switch logSwitch;
    private TextView logLabel;
    private LinearLayout logRetry;
    private Boolean confirmedLog;
    private boolean settingLog;
    private String confirmed;
    private boolean writable, settingSlider;
    private int percent;

    SettingsPanel(Context context, boolean night, int initialPercent, Actions actions) {
        super(context);
        this.actions = actions;
        skin = new Skin(context, night);
        setTag("settings-root");
        setFitsSystemWindows(true);
        setFillViewport(true);
        setSaveFromParentEnabled(false); // Never restore a checked position via Android's view state.
        setBackgroundColor(skin.page);
        page = skin.column();
        page.setPadding(skin.dp(16), skin.dp(18), skin.dp(16), skin.dp(28));
        addView(page, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        page.addView(skin.text("小米宽折 · 应用显示", 14, skin.muted, true), MATCH, WRAP);
        TextView title = skin.text("画幅位置", 30, skin.ink, true);
        skin.heading(title);
        skin.space(page, title, 6);
        skin.space(page, skin.text("位置可保存到框架；内容大小只在本页预览。", 15, skin.muted, false), 3);

        AdaptivePair pair = new AdaptivePair(context, skin);
        skin.space(page, pair, 16);
        preview = new PreviewPane(context, skin);
        pair.addView(preview);
        LinearLayout controls = skin.card();
        pair.addView(controls);

        TextView positionTitle = skin.text("横向位置", 18, skin.ink, true);
        skin.heading(positionTitle);
        controls.addView(positionTitle, MATCH, WRAP);
        choices = new RadioGroup(context);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // The options describe physical left/right.
        choices.setSaveFromParentEnabled(false);
        choices.setPadding(skin.dp(3), skin.dp(3), skin.dp(3), skin.dp(3));
        choices.setBackground(skin.shape(skin.track, 15));
        skin.space(controls, choices, 8);
        for (int i = 0; i < VALUES.length; i++) {
            final String value = VALUES[i];
            RadioButton r = tagged(new RadioButton(context), "pos-" + value, i + 1);
            radios[i] = r;
            r.setText(LABELS[i]);
            if (i == 1) r.setContentDescription("默认，跟随系统");
            r.setTextSize(16);
            r.setGravity(Gravity.CENTER);
            r.setPadding(skin.dp(2), skin.dp(3), skin.dp(2), skin.dp(3));
            r.setButtonDrawable((Drawable) null);
            r.setBackground(skin.segment());
            r.setTextColor(skin.optionInk());
            r.setMinWidth(0);
            r.setMinHeight(skin.dp(48));
            r.setEnabled(false);
            choices.addView(r, new RadioGroup.LayoutParams(0, WRAP, 1));
            // CompoundButton toggles before onClick. Immediately put back the confirmed value;
            // only Bridge's acknowledged commit may subsequently publish a different selection.
            r.setOnClickListener(v -> { showChecked(); if (writable) actions.select(value); });
        }
        skin.space(controls, skin.text("默认由系统决定。预览中的位置仅作示意。", 14, skin.muted, false), 8);
        skin.divider(controls, 16);

        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        skin.space(controls, head, 14);
        TextView sizeTitle = skin.text("内容大小", 18, skin.ink, true);
        skin.heading(sizeTitle);
        head.addView(sizeTitle, WRAP, WRAP);
        TextView tag = skin.text("仅预览", 12, skin.muted, true);
        tag.setBackground(skin.shape(skin.track, 6));
        tag.setPadding(skin.dp(5), skin.dp(2), skin.dp(5), skin.dp(2));
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        tagLp.leftMargin = skin.dp(5);
        head.addView(tag, tagLp);
        output = tagged(skin.text("", 18, skin.accent, true), "size-output", 10);
        output.setGravity(Gravity.END);
        head.addView(output, new LinearLayout.LayoutParams(0, WRAP, 1));

        slider = tagged(new SeekBar(context), "size-slider", 11);
        slider.setMin(MIN);
        slider.setMax(MAX);
        slider.setKeyProgressIncrement(STEP);
        slider.setMinimumHeight(skin.dp(48));
        slider.setPadding(skin.dp(12), 0, skin.dp(12), 0);
        slider.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        slider.setProgressTintList(ColorStateList.valueOf(skin.accent));
        slider.setThumbTintList(ColorStateList.valueOf(skin.accent));
        slider.setContentDescription("样例内容大小，60% 至 150%，每档 5%");
        controls.addView(slider, MATCH, WRAP);
        Marks marks = new Marks(context, skin);
        controls.addView(marks, MATCH, WRAP);
        for (int i = 0; i < PRESETS.length; i++) {
            int v = PRESETS[i];
            Button b = tagged(skin.button(v + "%", false), "size-" + v, 12 + i);
            b.setContentDescription("预览 " + v + (v == BASE ? "%，默认大小" : "%"));
            b.setTextSize(14);
            b.setPadding(skin.dp(2), skin.dp(2), skin.dp(2), skin.dp(2));
            b.setBackground(skin.softRipple());
            b.setOnClickListener(view -> setPercent(v));
            presets[i] = b;
            marks.addView(b);
        }
        skin.space(controls, skin.text("预览示例：缩小能多看几行，放大更易读。画幅边界不变；所有倍率都不写入系统。", 14, skin.muted, false), 4);
        skin.divider(controls, 12);
        reset = tagged(skin.button("仅重置样例", true), "reset-defaults", 15);
        skin.space(controls, reset, 10);
        reset.setOnClickListener(view -> {
            setPercent(BASE);
            // Never show a default position merely because reset was pressed.
            if (writable) actions.select("default");
            else announceForAccessibility("样例已恢复 100%，位置未更改");
        });
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!settingSlider) setPercent(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        LinearLayout serviceCard = skin.card();
        skin.space(page, serviceCard, 12);
        TextView serviceTitle = skin.text("框架状态", 17, skin.ink, true);
        skin.heading(serviceTitle);
        serviceCard.addView(serviceTitle, MATCH, WRAP);
        status = tagged(skin.text("", 15, skin.muted, false), "status", 17);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        skin.space(serviceCard, status, 4);
        refresh = tagged(skin.button("刷新状态", false), "refresh", 18);
        refresh.setOnClickListener(view -> actions.refresh());
        skin.space(serviceCard, refresh, 8);
        skin.divider(serviceCard, 12);
        addLogControls(serviceCard);
        skin.space(serviceCard, skin.text("开启后，LSPosed 中的布局诊断可能包含应用包名。排障后请关闭；此开关不影响框架自身日志、模块启动信息或一次性警告。", 13, skin.muted, false), 2);

        TextView helpTitle = skin.text("什么时候需要重开？", 17, skin.ink, true);
        skin.heading(helpTitle);
        skin.space(page, helpTitle, 16);
        skin.space(page, skin.text("已加载，只改位置", 15, skin.ink, true), 6);
        skin.space(page, skin.text("新位置用于下一次符合条件的窄画幅布局。先切换画幅；需要时完全退出后重开目标 App，不必重启手机。", 14, skin.muted, false), 2);
        skin.space(page, skin.text("首次启用或更新模块", 15, skin.ink, true), 8);
        skin.space(page, skin.text("按 LSPosed 管理器提示让系统框架加载本版；如提示重启，再重启设备。只重开目标 App 不能加载模块。", 14, skin.muted, false), 2);
        setPercent(initialPercent);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // A readable center column on an unfolded device; never fix the height of the page.
        int width = MeasureSpec.getSize(widthSpec);
        page.getLayoutParams().width = width > skin.dp(940) ? skin.dp(940) : MATCH;
        super.onMeasure(widthSpec, heightSpec);
    }
    int pageColor() { return skin.page; }
    int previewPercent() { return percent; }
    private static int snapped(int value) {
        int clamped = Math.max(MIN, Math.min(MAX, value));
        return MIN + Math.round((clamped - MIN) / (float) STEP) * STEP;
    }
    private void setPercent(int value) {
        int next = snapped(value);
        settingSlider = true;
        try { if (slider.getProgress() != next) slider.setProgress(next); }
        finally { settingSlider = false; }
        if (percent == next) return;
        percent = next;
        output.setText(next + "%");
        if (Build.VERSION.SDK_INT >= 30) slider.setStateDescription(next == BASE ? "100%，默认大小" : next + "%");
        for (int i = 0; i < presets.length; i++) {
            boolean match = PRESETS[i] == next;
            presets[i].setSelected(match);
            presets[i].setTypeface(Typeface.DEFAULT, match ? Typeface.BOLD : Typeface.NORMAL);
            presets[i].setTextColor(match ? skin.accent : skin.muted);
        }
        preview.setPercent(next);
    }
    private void showChecked() {
        int chosen = View.NO_ID;
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(confirmed)) chosen = radios[i].getId();
        if (chosen == View.NO_ID) choices.clearCheck();
        else choices.check(chosen);
    }
    private void addLogControls(LinearLayout card) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        skin.space(card, row, 10);
        logLabel = skin.text(LOG_LABEL, 16, skin.ink, true);
        row.addView(logLabel, new LinearLayout.LayoutParams(0, WRAP, 1));
        logSwitch = new Switch(getContext());
        logSwitch.setTag("debug-log");
        logSwitch.setSaveEnabled(false);
        logSwitch.setContentDescription("LSPosed 布局诊断");
        row.addView(logSwitch, WRAP, WRAP);
        logSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (settingLog) return;
            // A widget toggle is an intent, not an ACK. Restore the published state immediately.
            boolean canWrite = writable && confirmedLog != null;
            settingLog = true;
            try { logSwitch.setChecked(Boolean.TRUE.equals(confirmedLog)); }
            finally { settingLog = false; }
            if (canWrite) actions.debugLog(checked);
        });
        logRetry = new LinearLayout(getContext());
        skin.space(card, logRetry, 4);
        addLogRetry(true);
        addLogRetry(false);
    }

    private void addLogRetry(boolean on) {
        Button button = skin.button(on ? "设为开启" : "设为关闭", false);
        button.setTag(on ? "debug-log-on" : "debug-log-off");
        button.setContentDescription(on ? "明确开启布局诊断" : "明确关闭布局诊断");
        button.setOnClickListener(v -> { if (writable && confirmedLog == null) actions.debugLog(on); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1);
        if (!on) lp.leftMargin = skin.dp(8);
        logRetry.addView(button, lp);
    }

    void renderLog(Boolean on, boolean enabled) {
        confirmedLog = on;
        settingLog = true;
        try {
            boolean known = on != null;
            String label = known ? LOG_LABEL : LOG_LABEL + " · 状态未知";
            if (!TextUtils.equals(logLabel.getText(), label)) logLabel.setText(label);
            logSwitch.setVisibility(known ? View.VISIBLE : View.GONE);
            logSwitch.setEnabled(enabled && known);
            logSwitch.setChecked(Boolean.TRUE.equals(on));
            logRetry.setVisibility(!known && enabled ? View.VISIBLE : View.GONE);
        } finally { settingLog = false; }
    }

    void render(String saved, boolean editable, boolean canRefresh, String message) {
        confirmed = saved;
        writable = editable;
        showChecked();
        for (RadioButton r : radios) r.setEnabled(editable);
        preview.setPosition(saved);
        String label = editable ? "恢复两项默认" : "仅重置样例";
        if (!TextUtils.equals(reset.getText(), label)) reset.setText(label);
        reset.setContentDescription(editable ? "恢复两项默认：保存位置为跟随系统，样例恢复 100%" : "仅将样例恢复至 100%，不更改位置");
        if (!TextUtils.equals(status.getText(), message)) status.setText(message);
        refresh.setVisibility(canRefresh ? View.VISIBLE : View.GONE);
    }
    static <T extends View> T tagged(T view, String name, int index) {
        view.setTag(name); view.setId(ID_BASE + index); view.setSaveEnabled(false); return view;
    }

    /** 60/100/150 anchors: 100 corresponds to 4/9 of the available thumb travel, not 1/2. */
    private static final class Marks extends ViewGroup {
        final Skin s;
        Marks(Context context, Skin skin) { super(context); s = skin; }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = 0;
            int maxChildWidth = Math.max(1, w / 3);
            for (int i=0; i<getChildCount(); i++) {
                View c=getChildAt(i);
                c.measure(MeasureSpec.makeMeasureSpec(maxChildWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                h=Math.max(h,c.getMeasuredHeight());
            }
            setMeasuredDimension(w,resolveSize(h,hs));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            for(int i=0;i<getChildCount();i++) {
                View c=getChildAt(i); int cw=c.getMeasuredWidth(), w=r-l;
                int x=i==0 ? 0 : i==2 ? w-cw : Math.round(s.dp(12)+(w-2*s.dp(12))*4f/9f-cw/2f);
                c.layout(x,0,x+cw,c.getMeasuredHeight());
            }
        }
    }
    /** Changes column count on bounds changes (including fold/unfold). Text zoom opts into one column. */
    private static final class AdaptivePair extends ViewGroup {
        final Skin s; boolean split; int gap;
        AdaptivePair(Context context,Skin skin){super(context);s=skin;}
        @Override protected void onMeasure(int ws,int hs){
            int w=MeasureSpec.getSize(ws); split = w>=s.dp(760) && getResources().getConfiguration().fontScale<=1.35f;
            gap=s.dp(split?16:12);
            int a=split?(w-gap)/2:w, b=split?w-gap-a:w;
            getChildAt(0).measure(MeasureSpec.makeMeasureSpec(a,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            getChildAt(1).measure(MeasureSpec.makeMeasureSpec(b,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            int ah=getChildAt(0).getMeasuredHeight(), bh=getChildAt(1).getMeasuredHeight();
            setMeasuredDimension(w,resolveSize(split?Math.max(ah,bh):ah+gap+bh,hs));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            View a=getChildAt(0),c=getChildAt(1); a.layout(0,0,a.getMeasuredWidth(),a.getMeasuredHeight());
            int x=split?a.getMeasuredWidth()+gap:0, y=split?0:a.getMeasuredHeight()+gap;
            c.layout(x,y,x+c.getMeasuredWidth(),y+c.getMeasuredHeight());
        }
    }
    static final class Skin {
        final Context ctx; final int page, card, ink, muted, accent, wash, track, rule, bezel,
                panel, hinge, sample, sampleHead, sampleInk, sampleMuted, sampleRule, ripple;
        Skin(Context c,boolean night){
            ctx=c; page=night?0xff121419:0xfff3f4f7;card=night?0xff202329:0xfffdfdfd;
            ink=night?0xfff0f1f5:0xff20232b;muted=night?0xffb3bbc9:0xff535b69;
            accent=night?0xffa3bfff:0xff2453b5;wash=night?0xff2b3959:0xffe9efff;
            track=night?0xff2c3038:0xffeff1f5;rule=night?0xff3b414c:0xffdfe2e8;
            bezel=night?0xff646d7a:0xff434b58;panel=night?0xff39414e:0xffdbe0e8;
            hinge=night?0xff596371:0xffaab4c2;sample=night?0xff242a33:0xfffbfcff;
            sampleHead=night?0xff2a3750:0xffedf2fd;sampleInk=night?0xffe9eff9:0xff263346;
            sampleMuted=night?0xffb2c0d1:0xff536278;sampleRule=night?0xff414957:0xffdce2eb;
            ripple=night?0x30ffffff:0x202453b5;
        }
        int dp(float n){return Math.round(n*ctx.getResources().getDisplayMetrics().density);}
        float sp(float n){return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,n,ctx.getResources().getDisplayMetrics());}
        GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
        TextView text(String text,int sp,int color,boolean bold){TextView v=new TextView(ctx);v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
        LinearLayout column(){LinearLayout v=new LinearLayout(ctx);v.setOrientation(LinearLayout.VERTICAL);return v;}
        LinearLayout card(){LinearLayout v=column();v.setBackground(shape(card,20));v.setPadding(dp(16),dp(16),dp(16),dp(16));return v;}
        void heading(View v){if(Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);}
        void space(LinearLayout parent,View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,WRAP);lp.topMargin=dp(top);parent.addView(v,lp);}
        void divider(LinearLayout parent,int top){View v=new View(ctx);v.setBackgroundColor(rule);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,Math.max(1,dp(1)));lp.topMargin=dp(top);parent.addView(v,lp);}
        Button button(String text,boolean accentFill){Button v=new Button(ctx);v.setText(text);v.setTextSize(15);v.setTextColor(accent);v.setAllCaps(false);v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setStateListAnimator(null);v.setMinHeight(dp(48));v.setMinimumHeight(dp(48));v.setMinWidth(dp(48));v.setMinimumWidth(dp(48));v.setPadding(dp(10),dp(5),dp(10),dp(5));v.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),shape(accentFill?wash:track,12),null));return v;}
        Drawable softRipple(){return new RippleDrawable(ColorStateList.valueOf(ripple),null,shape(0xffffffff,10));}
        Drawable segment(){
            StateListDrawable bg=new StateListDrawable(); GradientDrawable chosen=shape(card,12);chosen.setStroke(Math.max(1,dp(1.5f)),accent);
            GradientDrawable focused=shape(wash,12);focused.setStroke(dp(2),accent);
            bg.addState(new int[]{android.R.attr.state_focused},focused);
            bg.addState(new int[]{android.R.attr.state_checked},chosen);bg.addState(new int[0],shape(track,12));
            return new RippleDrawable(ColorStateList.valueOf(ripple),bg,null);
        }
        ColorStateList optionInk(){return new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}},new int[]{muted,accent,ink});}
    }
}
