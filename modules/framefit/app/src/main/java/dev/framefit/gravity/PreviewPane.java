package dev.framefit.gravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A fixed-size clipped native viewport. No bitmap scaling, fictitious counters or device APIs. */
final class PreviewPane extends LinearLayout {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[] NAMES = {"逛早市", "还书", "取照片", "和朋友吃午餐", "逛陶艺展", "沿河散步", "买咖啡豆", "给绿植浇水", "整理展览笔记", "挑选旅行照片", "泡一壶茶", "读一章小说", "列明日清单", "收好雨伞"};
    private static final String[] TIMES = {"08:30", "09:20", "10:00", "11:30", "13:00", "15:00", "16:40", "18:10", "20:00", "20:20", "20:45", "21:10", "21:40", "22:00"};
    private final SettingsPanel.Skin s;
    private final TextView positionText, countText, lastText, sampleTitle, sampleDay;
    private final LinearLayout content, header, list;
    private final Crop frame;
    private final View icon;
    private final RuleRow[] rows = new RuleRow[NAMES.length];
    private final TextView[] clocks = new TextView[NAMES.length], names = new TextView[NAMES.length];
    private int percent, counted = -1;
    private boolean positioned;
    private String position;

    PreviewPane(Context context, SettingsPanel.Skin skin) {
        super(context); s = skin;
        setOrientation(VERTICAL);
        setBackground(s.shape(s.card, 20));
        setPadding(s.dp(16), s.dp(16), s.dp(16), s.dp(16));
        setTag("preview-pane");
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        addView(bar, MATCH, WRAP);
        TextView title = s.text("内屏预览", 18, s.ink, true);
        s.heading(title); bar.addView(title, WRAP, WRAP);
        positionText = SettingsPanel.tagged(s.text("", 13, s.muted, false), "position-readout", 21);
        positionText.setPadding(s.dp(5), 0, 0, 0);
        positionText.setGravity(Gravity.END);
        bar.addView(positionText, new LinearLayout.LayoutParams(0, WRAP, 1));

        FrameLayout bezel = new FrameLayout(context);
        bezel.setPadding(s.dp(3), s.dp(3), s.dp(3), s.dp(3));
        bezel.setBackground(s.shape(s.bezel, 17));
        // The tiny visual example is decorative; actual state and the last visible item are
        // also available as normal, unscaled TextViews outside the frame.
        bezel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(MATCH, s.dp(204) + 2*s.dp(3));
        boxLp.topMargin = s.dp(12);
        addView(bezel, boxLp);
        Display display = SettingsPanel.tagged(new Display(context,s), "preview-screen", 22);
        display.setBackground(s.shape(s.panel, 14));
        display.setClipToOutline(true);
        bezel.addView(display, MATCH, MATCH);
        View hinge = new View(context); hinge.setBackgroundColor(s.hinge);
        display.addView(hinge, new FrameLayout.LayoutParams(Math.max(1,s.dp(1)), MATCH, Gravity.CENTER_HORIZONTAL));
        frame = SettingsPanel.tagged(new Crop(context), "preview-frame", 23);
        frame.setBackgroundColor(s.sample);
        display.frame = frame;
        display.addView(frame, new FrameLayout.LayoutParams(s.dp(192), MATCH, Gravity.CENTER_HORIZONTAL));
        content = SettingsPanel.tagged(s.column(), "preview-content", 24);
        content.setBackgroundColor(s.sample);
        frame.addView(content);
        header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setBackgroundColor(s.sampleHead);
        content.addView(header, MATCH, 1);
        icon = SettingsPanel.tagged(new CalendarGlyph(context,s.accent), "sample-icon", 25);
        header.addView(icon, 1, 1);
        sampleTitle = s.text("周末日程", 14, s.sampleInk, true);
        oneLine(sampleTitle);
        header.addView(sampleTitle, new LinearLayout.LayoutParams(0, WRAP, 1));
        sampleDay = s.text("周六", 12, s.sampleMuted, false);
        oneLine(sampleDay);
        header.addView(sampleDay, WRAP, WRAP);
        list = SettingsPanel.tagged(s.column(), "preview-list", 26);
        content.addView(list, MATCH, WRAP);
        for (int i=0; i<rows.length; i++) {
            RuleRow row = SettingsPanel.tagged(new RuleRow(context,s.sampleRule), "preview-row-"+(i+1), 40+i);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            list.addView(row, MATCH, 1);
            TextView time = s.text(TIMES[i], 12, s.sampleMuted, true);
            time.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            time.setFontFeatureSettings("tnum");
            oneLine(time); row.addView(time, WRAP, WRAP);
            TextView name = SettingsPanel.tagged(s.text(NAMES[i], 14, s.sampleInk, false), "preview-name-"+(i+1), 60+i);
            oneLine(name); row.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1));
            rows[i]=row; clocks[i]=time; names[i]=name;
        }
        LinearLayout caption = new LinearLayout(context);
        caption.setGravity(Gravity.CENTER_VERTICAL);
        s.space(this,caption,9);
        countText = SettingsPanel.tagged(s.text("",13,s.muted,false),"visible-count",27);
        lastText = SettingsPanel.tagged(s.text("",13,s.muted,false),"last-visible",28);
        lastText.setPadding(s.dp(5),0,0,0);lastText.setGravity(Gravity.END);
        caption.addView(countText,new LinearLayout.LayoutParams(0,WRAP,1));
        caption.addView(lastText,new LinearLayout.LayoutParams(0,WRAP,1));
        setPosition(null);
    }
    private static void oneLine(TextView v){v.setSingleLine(true);v.setEllipsize(TextUtils.TruncateAt.END);}
    void setPosition(String p) {
        if(positioned && TextUtils.equals(position,p)) return;
        position=p; positioned=true;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)frame.getLayoutParams();
        lp.gravity="left".equals(p)?Gravity.LEFT:"right".equals(p)?Gravity.RIGHT:Gravity.CENTER_HORIZONTAL;
        frame.setLayoutParams(lp);
        positionText.setText("left".equals(p)?"已保存：左":"right".equals(p)?"已保存：右":"default".equals(p)?"默认 · 跟随系统":"位置未知 · 示意");
    }
    private static void pxText(TextView v,float px){v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px);}
    private static int em(float unit,float multiplier){return Math.round(unit*multiplier);}
    void setPercent(int value) {
        if(percent==value)return;
        percent=value;
        // Respect the user's base font setting. Scale intrinsic child layout and glyphs,
        // not the outer viewport; round shared row boundaries rather than each row height.
        final float u=s.sp(14)*value/100f, headerH=3.2f*u, rowH=2.16f*u;
        int last=Math.round(headerH);
        header.getLayoutParams().height=last;
        header.setPadding(em(u,.76f),0,em(u,.76f),0);
        ViewGroup.LayoutParams gl=icon.getLayoutParams();gl.width=gl.height=Math.max(1,em(u,1.22f));
        LinearLayout.LayoutParams tl=(LinearLayout.LayoutParams)sampleTitle.getLayoutParams();tl.leftMargin=em(u,.43f);tl.rightMargin=em(u,.2f);
        pxText(sampleTitle,u);pxText(sampleDay,.8f*u);
        for(int i=0;i<rows.length;i++){
            int next=Math.round(headerH+(i+1)*rowH);
            rows[i].getLayoutParams().height=Math.max(1,next-last);last=next;
            rows[i].setPadding(em(u,.78f),0,em(u,.78f),0);
            ((LinearLayout.LayoutParams)names[i].getLayoutParams()).leftMargin=em(u,.64f);
            pxText(clocks[i],.82f*u);pxText(names[i],u);
            rows[i].requestLayout();
        }
        icon.requestLayout(); header.requestLayout(); list.requestLayout(); content.requestLayout(); requestLayout();
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        super.onLayout(changed,l,t,r,b);
        int top=content.getTop()+list.getTop(), n=0;
        for(RuleRow row:rows){if(row.getHeight()>0 && top+row.getTop()>=0 && top+row.getBottom()<=frame.getHeight())n++;}
        if(n!=counted){counted=n;countText.setText("完整显示 "+n+" 项日程");lastText.setText(n==0?"暂无完整日程":"截至「"+NAMES[n-1]+"」");}
    }
    /** max 192dp and at most 69% of the sample's physical display width; independent of zoom. */
    private static final class Display extends FrameLayout {
        final SettingsPanel.Skin s; Crop frame;
        Display(Context c,SettingsPanel.Skin skin){super(c);s=skin;}
        @Override protected void onMeasure(int ws,int hs){
            if(frame!=null)frame.getLayoutParams().width=Math.min(s.dp(192),Math.round(MeasureSpec.getSize(ws)*.69f));
            super.onMeasure(ws,hs);
        }
    }
    /** Children lay out at their real heights beyond the lower edge; the frame clips them. */
    private static final class Crop extends ViewGroup {
        Crop(Context c){super(c);setClipChildren(true);}
        @Override protected void onMeasure(int ws,int hs){
            int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
            getChildAt(0).measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            setMeasuredDimension(w,h);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){View v=getChildAt(0);v.layout(0,0,r-l,v.getMeasuredHeight());}
    }
    private static final class RuleRow extends LinearLayout {
        final Paint paint = new Paint();
        RuleRow(Context c,int color){super(c);paint.setColor(color);}
        @Override protected void dispatchDraw(Canvas canvas){super.dispatchDraw(canvas);canvas.drawRect(0,getHeight()-1,getWidth(),getHeight(),paint);}
    }
    private static final class CalendarGlyph extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        CalendarGlyph(Context c,int color){super(c);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);p.setStrokeCap(Paint.Cap.ROUND);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);int n=c.save();c.scale(getWidth()/20f,getHeight()/20f);c.drawRoundRect(2.5f,4.5f,17.5f,17.5f,2.6f,2.6f,p);c.drawLine(6.5f,2.8f,6.5f,6,p);c.drawLine(13.5f,2.8f,13.5f,6,p);c.drawLine(3,8.8f,17,8.8f,p);c.drawLine(6,12.8f,9,12.8f,p);c.restoreToCount(n);}
    }
}
