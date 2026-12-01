package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import org.robolectric.Robolectric;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/** Synthetic native l/q/t lifecycle; no host APK, preference implementation, or IME installation. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34, qualifiers="w960dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeSplitEditorTest {
    private static final int DOWN=MotionEvent.ACTION_DOWN, MOVE=MotionEvent.ACTION_MOVE,
            UP=MotionEvent.ACTION_UP, CANCEL=MotionEvent.ACTION_CANCEL;
    private static final class Host implements NativeSplitEditor.Host {
        final Object e=new Object(), binding=new Object(), k=new Object(), token=new Object();
        final View grip=new View(RuntimeEnvironment.getApplication()); final NativeSplitEditor a=new NativeSplitEditor(this);
        NativeSplitEditor.Figure f=new NativeSplitEditor.Figure(600,200,20,90,40,60,100,5,10,152,570,10,80);
        boolean left=true, owned=true, fail, downAccepted=true;
        int start=40, end=60, writes, stockResizes, rawCalls, previews, lastDrawn;
        List<Integer> preview, saved;
        int previewStart=40,previewEnd=60,previewGap=100;
        void saveButton(){ saved=List.of(90,previewStart,previewEnd,190,previewGap); }
        @Override public NativeSplitEditor.Sample sample(Object editor, View v, Object b) {
            return owned && editor==e && v==grip && b==binding
                    ? new NativeSplitEditor.Sample(k,token,left,f,40-start,lastDrawn) : null;
        }
        @Override public void margins(Object e, int top, int start, int end) throws InvocationTargetException {
            assertSame(this.e,e); assertEquals(20,top); ++writes;
            this.start=start;
            if (fail) throw new InvocationTargetException(new IllegalStateException("second native setter failed"));
            this.end=end;
        }
        Object resize(Object e, Object b, int dx) throws Throwable {
            return a.resize(e, left?0:dx,0,left?dx:0,0,b,()->{++stockResizes;return null;});
        }
        Object event(int action,int dx,int dy) throws Throwable { return event(e,grip,binding,action,dx,dy); }
        Object event(Object editor,View v,Object b,int action,int dx,int dy) throws Throwable {
            MotionEvent ev=MotionEvent.obtain(100,100+rawCalls,action,300+dx,100+dy,0);
            // The stock outer method's method result is deliberately false on MOVE. An adapter
            // synthesizing true or replaying an event will fail these assertions.
            try { return a.event(editor,v,b,ev,()->{
                rawCalls++;
                if(action==MOVE) resize(editor,b,dx);
                if(action==UP){previews++; previewStart=start;previewEnd=end;previewGap=600-start-200-200-end;
                    preview=List.of(90,previewStart,previewEnd,190,previewGap);}
                return action==DOWN && downAccepted;
            }); } finally {ev.recycle();}
        }
    }
    @Test public void eitherInnerGripMovesBothNativeMarginsAndHostAlonePreviewsAndConfirms() throws Throwable {
        for(boolean fromLeft:new boolean[]{true,false}){
            Host h=new Host();h.left=fromLeft;assertEquals(true,h.event(DOWN,0,0));
            assertEquals(false,h.event(MOVE,fromLeft?-14:14,2));
            assertEquals(List.of(26,46),List.of(h.start,h.end));assertEquals(0,h.stockResizes);
            assertNull(h.preview);assertNull(h.saved);
            assertEquals(false,h.event(UP,fromLeft?-14:14,2));
            assertEquals(1,h.previews);assertEquals(List.of(90,26,46,190,128),h.preview);
            assertNull(h.saved);h.saveButton();assertEquals(h.preview,h.saved);assertEquals(3,h.rawCalls);
        }
    }
    @Test public void saturationAndReversalNeverToggleTheSameGestureBackToWidthResize() throws Throwable {
        Host h=new Host();h.event(DOWN,0,0);h.event(MOVE,-95,0);assertEquals(14,h.start); // native max gap 152
        h.lastDrawn=26;h.event(MOVE,-125,0);h.event(MOVE,-80,0);assertEquals(1,h.writes);
        h.event(MOVE,-10,0);assertEquals(30,h.start);h.event(MOVE,8,1);assertEquals(40,h.start);
        h.event(MOVE,18,30);assertEquals(60,h.end);assertEquals(0,h.stockResizes);
        h.event(UP,18,30);assertEquals(List.of(90,40,60,190,100),h.preview);
        h.lastDrawn=0;h.event(DOWN,0,0);h.event(MOVE,18,0);assertEquals(1,h.stockResizes);
    }
    @Test public void stockForNoRoomNoDownWrongReceiverForeignBindingAndVerticalOrInwardFirstMovement() throws Throwable {
        Host h=new Host();h.event(MOVE,-20,0);h.event(DOWN,0,0);h.event(MOVE,4,0);
        h.event(DOWN,0,0);h.event(MOVE,-2,14);h.event(MOVE,-22,0);
        h.event(DOWN,0,0);h.event(new Object(),h.grip,h.binding,MOVE,-20,0);
        h.event(DOWN,0,0);h.event(h.e,h.grip,new Object(),MOVE,-20,0);
        h.event(h.e,new View(RuntimeEnvironment.getApplication()),h.binding,DOWN,0,0);h.event(MOVE,-20,0);
        h.downAccepted=false;assertEquals(false,h.event(DOWN,0,0));h.event(MOVE,-20,0);h.downAccepted=true;
        h.f=new NativeSplitEditor.Figure(600,200,20,90,40,60,100,40,0,200,600,10,80);
        h.event(DOWN,0,0);h.event(MOVE,-7,0);
        assertEquals(9,h.stockResizes);assertEquals(0,h.writes);assertEquals(40,h.start);
    }
    @Test public void cancellationRestoresOwnedPendingMarginsWithoutPreviewOrSave() throws Throwable {
        Host h=new Host();h.event(DOWN,0,0);h.event(MOVE,-12,0);h.event(CANCEL,-12,0);
        assertEquals(40,h.start);assertEquals(60,h.end);assertEquals(0,h.previews);assertNull(h.saved);
        h.event(MOVE,-13,0);assertEquals(1,h.stockResizes);assertEquals(2,h.writes);
        h.event(DOWN,0,0);h.event(MOVE,-8,0);h.owned=false;h.event(CANCEL,0,0);
        assertEquals(32,h.start);assertEquals(3,h.writes); // old owner's cancellation cannot write the replacement
    }
    @Test public void pointerChangeRevokesAndNeedsNewDown() throws Throwable {
        Host h=new Host();h.event(DOWN,0,0);h.event(MOVE,-18,0);
        // Real two-pointer action: native outer l still receives it untouched and decides its return.
        MotionEvent.PointerProperties[] pp={new MotionEvent.PointerProperties(),new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] pc={new MotionEvent.PointerCoords(),new MotionEvent.PointerCoords()};
        for(int i=0;i<2;i++){pp[i].id=i;pp[i].toolType=MotionEvent.TOOL_TYPE_FINGER;pc[i].x=282+i;pc[i].y=100;}
        MotionEvent ev=MotionEvent.obtain(100,104,MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                2,pp,pc,0,0,1,1,0,0,0,0);
        try {assertEquals("native",h.a.event(h.e,h.grip,h.binding,ev,()->"native"));} finally {ev.recycle();}
        assertEquals(40,h.start);assertEquals(60,h.end);h.event(MOVE,-19,0);assertEquals(1,h.stockResizes);
    }
    interface Listener {}
    static final class Mgr implements Listener { static final Mgr a=new Mgr(); static Base k; static boolean l; static View d; }
    static class Base extends RelativeLayout { Base(Context c){super(c);} }
    static class Keyboard extends View { Keyboard(Context c){super(c);} }
    static final class S1 extends Keyboard { S1(Context c){super(c);} }
    static final class Model {
        static final Model a=new Model(); Keyboard selected; int mode;
        Keyboard p0(){return selected;} int n0(){return mode;}
    }
    static final class Id {static final int left_rv=0x7f090151, right_rv=0x7f090152;}
    static final class Binding {
        final RelativeLayout c;final FrameLayout q,u;
        Binding(Context x){
            c=new RelativeLayout(x);q=new FrameLayout(x);u=new FrameLayout(x);
            q.setId(Id.left_rv);u.setId(Id.right_rv);
            var l=new RelativeLayout.LayoutParams(16,60);l.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            var r=new RelativeLayout.LayoutParams(16,60);r.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            c.addView(q,l);c.addView(u,r);
        }
    }
    static final class Editor extends Base {
        final Listener a=Mgr.a;final Binding E,F;
        int g=600,h=570,o=152,s=40,t=60,w=100,p=500,q=90,r=20,n=30; boolean throwSecond;
        Editor(Context x){super(x); E=new Binding(x);F=new Binding(x);
            var lp=new RelativeLayout.LayoutParams(200,q);lp.topMargin=r;
            lp.setMarginStart(s);lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);addView(E.c,lp);
            var rp=new RelativeLayout.LayoutParams(200,q);rp.topMargin=r;
            rp.setMarginEnd(t);rp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);addView(F.c,rp);
        }
        private void t(boolean left,int top,int margin){
            var v=(left?E:F).c;var lp=(RelativeLayout.LayoutParams)v.getLayoutParams();lp.topMargin=top;
            if(left)lp.setMarginStart(margin);else lp.setMarginEnd(margin);v.setLayoutParams(lp);
            if(!left && throwSecond)throw new IllegalStateException("failure after the native LP changed");
        }
    }
    private static int exact(int size){return View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY);}
    @Test public void boundMirrorChecksActualPhysicalInnerGripAndManagerIdentityAndUndoesAnObservablePartialWrite() throws Throwable {
        var ctrl=Robolectric.buildActivity(Activity.class).setup();Activity activity=ctrl.get();
        int oldFlags=activity.getApplicationInfo().flags;
        try{
            activity.getApplicationInfo().flags|=ApplicationInfo.FLAG_SUPPORTS_RTL;
            FrameLayout scene=new FrameLayout(activity);activity.setContentView(scene);
            Editor e=new Editor(activity); Keyboard keyboard=new S1(activity);
            scene.addView(keyboard,new FrameLayout.LayoutParams(1,1));scene.addView(e,new FrameLayout.LayoutParams(600,200));
            Mgr.k=e;Mgr.l=true;Mgr.d=keyboard;Model.a.selected=keyboard;Model.a.mode=0;
            ctrl.windowFocusChanged(true);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(48, java.util.concurrent.TimeUnit.MILLISECONDS);
            View decor=activity.getWindow().getDecorView();decor.measure(exact(960),exact(720));decor.layout(0,0,960,720);
            var m=new NativeSplitEditor.Mirror(Editor.class,Binding.class,Mgr.class,Base.class,Listener.class,
                    Model.class,Keyboard.class,S1.class,Id.class);
            var L=m.sample(e,e.E.u,e.E);var R=m.sample(e,e.F.q,e.F);
            assertNotNull(L);assertNotNull(R);assertTrue(L.left());assertFalse(R.left());assertEquals(L.figure(),R.figure());
            assertNull(m.sample(e,e.E.q,e.E));assertNull(m.sample(e,e.F.u,e.F));assertNull(m.sample(e,e.F.q,e.E));
            Mgr.l=false;assertNull(m.sample(e,e.E.u,e.E));Mgr.l=true;Mgr.k=null;assertNull(m.sample(e,e.E.u,e.E));Mgr.k=e;
            Model.a.mode=1;assertNull(m.sample(e,e.E.u,e.E));Model.a.mode=0;
            Model.a.selected=new Keyboard(activity);assertNull(m.sample(e,e.E.u,e.E));Model.a.selected=keyboard;
            e.throwSecond=true;
            assertThrows(InvocationTargetException.class,()->m.margins(e,20,24,44));
            assertEquals(40,((RelativeLayout.LayoutParams)e.E.c.getLayoutParams()).getMarginStart());
            assertEquals(60,((RelativeLayout.LayoutParams)e.F.c.getLayoutParams()).getMarginEnd());
            e.E.u.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);assertEquals(View.LAYOUT_DIRECTION_RTL,e.E.u.getLayoutDirection());
            assertNull(m.sample(e,e.E.u,e.E));
        }finally{ activity.getApplicationInfo().flags=oldFlags; Mgr.k=null;Mgr.d=null;Mgr.l=false;Model.a.selected=null;ctrl.close(); }
    }
    @Test public void partialNativeFailureIsNotRetriedOrRoutedToStockResize() throws Throwable {
        Host h=new Host();h.event(DOWN,0,0);h.fail=true;
        assertEquals(false,h.event(MOVE,-19,0));assertEquals(false,h.event(MOVE,-22,0));
        assertEquals(1,h.writes);assertEquals(0,h.stockResizes);assertEquals(21,h.start);assertEquals(60,h.end);
        assertNull(h.saved);assertEquals(0,h.previews);
    }
}
