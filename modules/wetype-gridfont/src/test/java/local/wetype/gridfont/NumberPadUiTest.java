package local.wetype.gridfont;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** Synthetic UI only. Same fixture runs against the unmodified 2.7.1 NumberPad in CI.
 * Real Android view hierarchy/measure/layout/dispatch; only host reflection endpoints are stand-ins.
 * Does not emulate LSPosed, load the host APK or claim to test WeType's native engine. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, manifest=Config.NONE, qualifiers="w480dp-h800dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
// These tests require RenderNode's real property matrix, not Robolectric's legacy graphics shadow.
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class NumberPadUiTest {
    private static final int HEIGHT=208;
    private ActivityController<Activity> activity;
    private FrameLayout root, slot;
    private Button toolbar;
    private S1 s1;
    private NumberPad module;
    private int w=480;

    public static class Host {
        public static Host instance;
        public View current, overlay;
        public Panel panel;
        public boolean nativeSplit, floating, left, empty=true;
        public int actions, deleteTarget;
        public String key;
        public View base(){return current;} public View overlay(){return overlay;}
        public boolean split(int type){return nativeSplit;} public boolean left(){return left;}
        public static Host flow(){return instance;} public Boolean value(){return floating;}
        public Panel panel(){return panel;} public boolean empty(){return empty;}
        public void key(TextKey k){actions++; key=k.text;} public void fn(int code, Object k){actions++; deleteTarget=((Delete)k).target;}
    }
    public static class TextKey { final String text; public TextKey(String s){text=s;} }
    public enum Status { LAST }
    public static class Delete { final int target; public Delete(int t,int n,Status s){target=t;} }
    public static class Kind { public int code(){return 1;} }
    public static class Key {
        final Rect r; public int s=0xff333333,t=0xff000000;
        Key(Rect r){this.r=r;} public Rect t(){return r;} public int i(){return 0xffeeeeee;}
        public int j(){return 8;} public int k(){return 0;} public int X(){return 0;}
        public int Y(){return 0;} public float Z(){return 0;} public int T(){return 14;}
    }
    public static class S1 extends FrameLayout {
        public FrameLayout container;
        public boolean goodRows=true;
        public int hits; public float lastX;
        public S1(Context c){super(c); setLayoutDirection(LAYOUT_DIRECTION_LTR);}
        public FrameLayout container(){return container;} public Kind type(){return new Kind();}
        public int gravity(){return Host.instance.left ? 1 : 2;}
        public Key find(String id, boolean spare){
            if (!goodRows) return null;
            int col=getWidth()/6, x=getWidth()/3, row=0;
            switch(id){case "S1_key_3":x+=col+6;break; case "S1_key_5": row=1;break;
                case "S1_key_8":row=2;break; case "num":row=3;break;
                case "S1_key_2":break; default:return null;}
            return new Key(new Rect(x,4+row*50,x+col,48+row*50));
        }
        @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_UP){hits++;lastX=e.getX();}return true;}
    }
    public static class Panel extends FrameLayout {
        final View content;
        public Panel(Context c){super(c);content=new View(c);addView(content);}
        public View content(){return content;}
    }
    @Before public void init() throws Exception {
        activity=Robolectric.buildActivity(Activity.class).setup().visible(); Activity a=activity.get();
        PackageInfo pi=new PackageInfo(); pi.packageName="com.tencent.wetype";pi.versionCode=59201;pi.versionName="4.0.1";
        pi.applicationInfo=new ApplicationInfo();pi.applicationInfo.packageName=pi.packageName;
        shadowOf(a.getPackageManager()).installPackage(pi);
        root=new FrameLayout(a);slot=new FrameLayout(a);toolbar=new Button(a);toolbar.setText("toolbar");
        root.addView(toolbar,new FrameLayout.LayoutParams(100,40));
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-1,HEIGHT);sp.topMargin=40;root.addView(slot,sp);
        s1=new S1(a);slot.addView(s1,new FrameLayout.LayoutParams(-1,-1));a.setContentView(root);
        Host.instance=new Host();Host.instance.current=s1;
        module=fixture(); frame();
        assertTrue("fixture must have an actual attached, visible S1",s1.isAttachedToWindow()&&s1.isShown());
    }
    @After public void close(){ if(activity!=null)activity.pause().stop().destroy();shadowOf(Looper.getMainLooper()).idle();Host.instance=null; }
    // Supply Java reflection endpoints rather than shipping a host APK or creating module test hooks.
    // The real NumberPad constructor resolves obfuscated names; only that resolution and libxposed registration
    // are outside this fixture. The show callback entry and every admission/mount/dispatch decision are production code.
    private NumberPad fixture() throws Exception {
        Class<?> unsafe=Class.forName("sun.misc.Unsafe");Field uf=unsafe.getDeclaredField("theUnsafe");uf.setAccessible(true);
        NumberPad p=(NumberPad)unsafe.getMethod("allocateInstance",Class.class).invoke(uf.get(null),NumberPad.class);
        Field host=Host.class.getField("instance");
        Object[][] members={{"ready",true},{"profile",HostProfile.V59201},{"chineseT9",S1.class},
          {"keyboardType",S1.class.getMethod("type")},{"keyboardTypeValue",Kind.class.getMethod("code")},
          {"sideMode",host},{"splitType",Host.class.getMethod("split",int.class)},{"preferLeft",Host.class.getMethod("left")},
          {"keyboardModel",host},{"overlayKeyboard",Host.class.getMethod("overlay")},{"currentKeyboard",Host.class.getMethod("base")},
          {"getKeyboardGravity",S1.class.getMethod("gravity")},{"getPanelContainer",S1.class.getMethod("container")},
          {"panelController",host},{"getPanel",Host.class.getMethod("panel")},{"getContent",Panel.class.getMethod("content")},
          {"style",new NumberPadStyle(S1.class,"find")},{"dispatcher",host},{"inputModel",host},
          {"pendingEmpty",Host.class.getMethod("empty")},{"textKey",TextKey.class.getConstructor(String.class)},
          {"keyPress",Host.class.getMethod("key",TextKey.class)},{"functionKey",Host.class.getMethod("fn",int.class,Object.class)},
          {"deleteKey",Delete.class.getConstructor(int.class,int.class,Status.class)},{"lastDeleteStatus",Status.class.getField("LAST")}};
        for(Object[] kv:members)field(p,(String)kv[0],kv[1]);
        // The baseline did not need a floating-window guard or a per-view observer table.
        for(Object[] kv:new Object[][]{{"floatFlow",Host.class.getMethod("flow")},{"flowValue",Host.class.getMethod("value")},{"watches",new WeakHashMap<>()}})
            try {field(p,(String)kv[0],kv[1]);} catch(NoSuchFieldException baseline) { /* Same fixture for both commits. */ }
        return p;
    }
    private static void field(Object obj,String key,Object val)throws Exception{Field f=obj.getClass().getDeclaredField(key);f.setAccessible(true);f.set(obj,val);}
    private void event(View keyboard)throws Exception{
        Method m=NumberPad.class.getDeclaredMethod("reconcileNativePanel",View.class);m.setAccessible(true);m.invoke(module,keyboard);
    }
    private void frame(){
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(HEIGHT+40,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,HEIGHT+40);root.getViewTreeObserver().dispatchOnPreDraw();
    }
    private void settle(){shadowOf(Looper.getMainLooper()).idle();for(int i=0;i<3;i++){root.forceLayout();slot.forceLayout();frame();}}
    private static List<Button> keys(View v) {
        List<Button> found=new ArrayList<>();
        if(v instanceof Button b && !"toolbar".contentEquals(b.getText()))found.add(b);
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)found.addAll(keys(g.getChildAt(i)));
        return found;
    }
    private Button button(String label){for(Button k:keys(slot))if(label.contentEquals(k.getText()))return k;throw new AssertionError("missing button "+label);}
    private void tap(float x,float y) {
        long t=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(t,t+(action==MotionEvent.ACTION_DOWN?0:10),action,x,y,0);
            try{assertTrue("parent dispatch",slot.dispatchTouchEvent(e));}finally{e.recycle();}
        }
        shadowOf(Looper.getMainLooper()).idle();
    }
    private void tapButton(String label){Button b=button(label);View p=(View)b.getParent();tap(p.getLeft()+b.getLeft()+b.getWidth()/2f,p.getTop()+b.getTop()+b.getHeight()/2f);}
    private void assertPair(boolean padRight) {
        List<Button> ks=keys(slot);assertEquals("NORMAL_WITHOUT_PANEL_MUST_RENDER_TWELVE_KEYS",12,ks.size());
        assertEquals(2,slot.getChildCount());assertSame(slot,s1.getParent());assertNull(s1.container());
        View pane=(View)ks.get(0).getParent();assertSame(slot,pane.getParent());assertTrue(s1.getScaleX()<1f);
        float[] corners={0,0,s1.getWidth(),s1.getHeight()};s1.getMatrix().mapPoints(corners);
        float t9Edge=padRight?corners[2]:corners[0];
        assertEquals("draw seam (scale="+s1.getScaleX()+", pivot="+s1.getPivotX()+", shift="+s1.getTranslationX()+", matrix="+s1.getMatrix()+")",
                padRight?pane.getLeft():pane.getRight(),t9Edge,1f);
        assertEquals(padRight?0:w,padRight?corners[0]:corners[2],1f);
        for(int i=0;i<12;i++){
            Button k=ks.get(i);int row=i/3;assertTrue(k.getWidth()>=32);assertEquals(44,k.getHeight());
            assertEquals(4+row*50,k.getTop());assertTrue(k.getLeft()>=0&&k.getRight()<=pane.getWidth());
            if(i%3!=0)assertTrue(ks.get(i-1).getRight()<=k.getLeft());
            assertEquals(s1.find("S1_key_2",false).t().width()*s1.getScaleX(),k.getWidth(),1.1f);
        }
    }
    @Test public void normalWithoutNativePanelShowsTwelveTouchableKeys() throws Exception {
        assertFalse(Host.instance.nativeSplit);assertNull(s1.container());assertEquals(0,keys(slot).size());
        event(s1);settle();assertPair(false);
        assertFalse("normal keeps the host's top candidate routing",NumberPad.isActive());assertSame(root,toolbar.getParent());
        tapButton("5");assertEquals(1,Host.instance.actions);assertEquals("5",Host.instance.key);assertEquals(0,s1.hits);
        tapButton(".");assertEquals(".",Host.instance.key);tapButton("⌫");assertEquals(2,Host.instance.deleteTarget);
        Host.instance.empty=false;tapButton("⌫");assertEquals(1,Host.instance.deleteTarget);assertEquals(4,Host.instance.actions);
        float[] local={s1.getWidth()*.45f,24};s1.getMatrix().mapPoints(local);tap(local[0],local[1]);
        assertEquals(1,s1.hits);assertEquals(s1.getWidth()*.45f,s1.lastX,1f);assertEquals(4,Host.instance.actions);
    }
    @Test public void lateModelSideSwitchRepeatedShowAndDetach() throws Exception {
        Host.instance.current=null;event(s1);settle();assertEquals(0,keys(slot).size());
        Host.instance.current=s1;settle();assertPair(false);Object p=button("1").getParent();
        event(s1);event(s1);settle();assertSame(p,button("1").getParent());
        assertTrue(button(".").performLongClick());settle();assertPair(true);assertEquals(0,Host.instance.actions);
        tapButton("0");assertEquals("0",Host.instance.key);
        slot.removeView(s1);settle();assertEquals(0,keys(slot).size());assertEquals(1f,s1.getScaleX(),0f);assertEquals(0f,s1.getTranslationX(),0f);
        slot.addView(s1,new FrameLayout.LayoutParams(-1,-1));settle();assertPair(true);
    }
    @Test public void floatingNarrowInvalidGeometryForeignTransformAndOverlayStayNative() throws Exception {
        org.robolectric.shadows.ShadowLog.clear();
        Host.instance.floating=true;event(s1);settle();settle();assertEquals(0,keys(slot).size());
        assertEquals(1L,org.robolectric.shadows.ShadowLog.getLogsForTag("WeTypeSplit").stream()
                .filter(item->"S1 layout: FLOATING".equals(item.msg)).count());
        Host.instance.floating=false;w=200;settle();assertEquals(0,keys(slot).size());
        w=480;s1.goodRows=false;settle();assertEquals(0,keys(slot).size());
        s1.goodRows=true;s1.setTranslationX(11f);settle();assertEquals(0,keys(slot).size());assertEquals(11f,s1.getTranslationX(),0f);
        s1.setTranslationX(0);settle();assertPair(false);
        View other=new View(s1.getContext());root.addView(other,new FrameLayout.LayoutParams(40,40));Host.instance.overlay=other;
        settle();assertEquals(0,keys(slot).size());assertEquals(1f,s1.getScaleX(),0f);assertEquals(0,s1.getTranslationX(),0f);
        other.setVisibility(View.GONE);settle();assertPair(false);
        Host.instance.current=other;Host.instance.overlay=null;settle();event(other);settle();assertEquals(0,keys(slot).size());
    }
    @Test public void cachedTemplatesSurviveNormalLargeNormalTransitions() throws Exception {
        // Keep the template/property per instance constant like the host's lazy container getter.
        // Only the host can replace the regular XML with the wide XML.
        S1 ordinary=s1;Host.instance.left=true;event(ordinary);settle();assertPair(true);
        Host.instance.nativeSplit=true;settle();
        assertEquals(0,keys(slot).size());assertEquals(1f,ordinary.getScaleX(),0f);assertEquals(0f,ordinary.getTranslationX(),0f);
        S1 wide=new S1(ordinary.getContext());wide.container=new FrameLayout(wide.getContext());wide.addView(wide.container);
        Panel p=new Panel(wide.getContext());Host.instance.panel=p;
        slot.removeView(ordinary);slot.addView(wide,new FrameLayout.LayoutParams(-1,-1));Host.instance.current=wide;
        event(wide);event(ordinary);settle();assertEquals(0,keys(slot).size());assertEquals(View.VISIBLE,p.content.getVisibility());
        wide.container.addView(p,new FrameLayout.LayoutParams(w/3,HEIGHT,Gravity.RIGHT));settle();
        assertEquals(12,keys(p).size());assertEquals(View.INVISIBLE,p.content.getVisibility());assertTrue(NumberPad.isActive());
        Host.instance.nativeSplit=false;settle();assertEquals(0,keys(slot).size());assertEquals(View.VISIBLE,p.content.getVisibility());
        assertFalse(NumberPad.isActive());assertEquals(1f,wide.getScaleX(),0f);
        // The same wide S1 can again take ownership of its own panel, then give it back.
        Host.instance.nativeSplit=true;settle();assertEquals(12,keys(p).size());
        Host.instance.nativeSplit=false;settle();assertEquals(View.VISIBLE,p.content.getVisibility());
        slot.removeView(wide);slot.addView(ordinary,new FrameLayout.LayoutParams(-1,-1));Host.instance.current=ordinary;
        settle();assertPair(true);assertEquals(0,keys(p).size());assertFalse(NumberPad.isActive());
    }
    @Test public void everyNumericButtonDispatchesOnceOnBothSides() throws Exception {
        event(s1);
        String[] labels={"1","2","3","4","5","6","7","8","9",".","0","⌫"};
        for(boolean right:new boolean[]{false,true}){
            Host.instance.left=right;settle();assertPair(right);
            for(String label:labels){int before=Host.instance.actions;tapButton(label);assertEquals(before+1,Host.instance.actions);
                if("⌫".equals(label))assertEquals(2,Host.instance.deleteTarget);else assertEquals(label,Host.instance.key);}
        }
        assertEquals(24,Host.instance.actions);assertEquals(0,s1.hits);
    }
    @Test public void largeWaitsForItsOwnNativePanelAndRestoresOnReparent() throws Exception {
        Host.instance.nativeSplit=true;Host.instance.left=true;
        s1.container=new FrameLayout(s1.getContext());s1.addView(s1.container,new FrameLayout.LayoutParams(-1,-1));
        Panel p=new Panel(s1.getContext());Host.instance.panel=p;event(s1);settle();assertEquals(0,keys(slot).size());
        s1.container.addView(p,new FrameLayout.LayoutParams(w/3,HEIGHT,Gravity.RIGHT));settle();
        assertEquals(12,keys(p).size());assertSame(s1.container,p.getParent());assertEquals(View.INVISIBLE,p.content.getVisibility());
        assertEquals(1f,s1.getScaleX(),0f);assertTrue(NumberPad.isActive());
        Host.instance.left=false;p.setLayoutParams(new FrameLayout.LayoutParams(w/3,HEIGHT,Gravity.LEFT));settle();
        assertEquals(12,keys(p).size());assertTrue(NumberPad.isActive());
        s1.container.removeView(p);root.addView(p,new FrameLayout.LayoutParams(w/3,HEIGHT));settle();
        assertEquals(0,keys(p).size());assertEquals(View.VISIBLE,p.content.getVisibility());assertFalse(NumberPad.isActive());
    }
}
