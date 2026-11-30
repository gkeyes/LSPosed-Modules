package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.WeakHashMap;

/** One IME tree generation. No global view hook, input connection or per-key telemetry. */
final class Scene60201 {
    enum State { REGISTERED, SERVICE_SKIP, LAYOUT_SKIP, INPUT_ROOT, DRAWING_ROOT, FOUND_T9,
        NO_TARGET, MULTIPLE, FLOATING, GEOMETRY, WAIT_WIDE, MOUNTED, FINISHED, HOST_SKIP }
    private final HostApi host;
    private final Class<?> base;
    private final WeakHashMap<Object,Boolean> deadServices=new WeakHashMap<>();
    private WeakReference<Object> owner=new WeakReference<>(null);
    private boolean serviceKnown, left;
    private Canvas current;
    private int phases;
    Wide60201 wide;
    Scene60201(HostApi h,Class<?> base){this.host=h;this.base=base;}
    void note(State state){int bit=1<<state.ordinal();if((phases&bit)==0){phases|=bit;Log.i("WeType60201",state.name());}}
    void open(Object service,ViewGroup root){
        if(deadServices.containsKey(service))return;
        if(root==null){if(owner.get()==service)clear();return;}
        if(current!=null && current.root==root && owner.get()==service){current.arm();return;}
        if(!Build60201.installed(root.getContext()))return;
        Object old=owner.get();if(old!=null && old!=service)deadServices.put(old,true);
        owner=new WeakReference<>(service);serviceKnown=true;
        bind(root);note(State.INPUT_ROOT);
    }
    void end(Object service,boolean destroy){
        if(owner.get()==service || !serviceKnown){serviceKnown=true;clear();note(State.FINISHED);}
        if(destroy)deadServices.put(service,true);
    }
    void laidOut(View keyboard){
        if(keyboard.getClass()!=host.keyboardClass() || !keyboard.isAttachedToWindow())return;
        if(current!=null && inside(keyboard,current.root)){current.dirty=true;return;}
        if(serviceKnown)return;
        // Independent fallback: receiver is this build's actual self-drawn S1 after Android laid
        // it out. Accept only the IME's own ImeRootView ancestor, never an arbitrary window root.
        View v=keyboard;
        while(v!=null){
            if(v instanceof ViewGroup g && (Module60201.H+"view.ImeRootView").equals(v.getClass().getName())){
                if(current==null || !current.root.isAttachedToWindow()){
                    if(Build60201.installed(v.getContext())){bind(g);note(State.DRAWING_ROOT);}
                }
                break;
            }
            ViewParent p=v.getParent();v=p instanceof View parent?parent:null;
        }
    }
    private void bind(ViewGroup root){if(current!=null && current.root==root){current.arm();return;}clear();current=new Canvas(root);current.begin();}
    private void clear(){Canvas old=current;current=null;if(old!=null)old.close();}
    static boolean inside(View v,View root){for(View x=v;x!=null;){if(x==root)return true;ViewParent p=x.getParent();x=p instanceof View pv?pv:null;}return false;}
    // This predicate is used only by UI routing that has no text, candidate list or editor arguments.
    boolean hasWideBoard(){return current!=null && current.slotBoard!=null;}
    boolean nativeBindingActive(){Canvas c=current;return c!=null && c.slotBoard!=null && c.activeForTop()
            && c.choose()==c.keyboard && !host.floating() && wide!=null && wide.owns(c.keyboard,c.root);}
    private final class Canvas implements View.OnAttachStateChangeListener,ViewTreeObserver.OnGlobalLayoutListener,ViewTreeObserver.OnPreDrawListener {
        final ViewGroup root;
        ViewTreeObserver tree;
        View keyboard;
        SplitBoard board;
        SlotBoard slotBoard;
        final Rect visibleBounds=new Rect();
        SplitBoard.Keys actions;
        long lastFullCheck;
        boolean dirty=true,retired;
        Canvas(ViewGroup g){root=g;}
        void begin(){root.addOnAttachStateChangeListener(this);arm();}
        void arm(){if(retired || current!=this)return;dirty=true;if(!root.isAttachedToWindow())return;
            ViewTreeObserver next=root.getViewTreeObserver();if(next==tree || !next.isAlive())return;
            unlisten();tree=next;tree.addOnPreDrawListener(this);tree.addOnGlobalLayoutListener(this);root.invalidate();}
        void unlisten(){if(tree!=null && tree.isAlive()){tree.removeOnPreDrawListener(this);tree.removeOnGlobalLayoutListener(this);}tree=null;}
        void reset(){SplitBoard old=board;SlotBoard oldSlot=slotBoard;board=null;slotBoard=null;keyboard=null;actions=null;
            if(old!=null)old.remove();if(oldSlot!=null)oldSlot.remove();}
        void close(){retired=true;root.removeOnAttachStateChangeListener(this);unlisten();reset();}
        @Override public void onViewAttachedToWindow(View v){arm();}
        @Override public void onViewDetachedFromWindow(View v){unlisten();reset();dirty=true;}
        @Override public void onGlobalLayout(){dirty=true;}
        boolean eligible(View v){return v!=null&&v.isAttachedToWindow()&&v.isShown()&&v.getAlpha()>0f&&v.getWindowVisibility()==View.VISIBLE;}
        View choose(){
            if(!eligible(root))return null;
            // rl encloses the keyboard and its layers; fj (native top suggestions) is its sibling.
            View area=root.findViewById(0x7f0902a4);if(area==null)area=root;
            if(!eligible(area))return null;
            ArrayDeque<View> nodes=new ArrayDeque<>();nodes.add(area);int inspected=0,instances=0;View result=null;
            while(!nodes.isEmpty()){
                View v=nodes.removeFirst();if(!eligible(v))continue;
                if(base.isInstance(v)){
                    instances++;
                    if(v.getWidth()==0 || v.getHeight()==0 || !v.getGlobalVisibleRect(visibleBounds) || visibleBounds.isEmpty())continue;
                    if(result!=null){note(State.MULTIPLE);return null;}
                    result=v; continue; // never walk the host's keys, text labels, or candidate items
                }
                if(v.getId()==0x7f0900e7 || v.getId()==0x7f0903c3)continue;
                if(v instanceof ViewGroup g){int n=g.getChildCount();if(n>1200-inspected)return null;inspected+=n;
                    for(int i=0;i<n;i++){View child=g.getChildAt(i);if(child!=null&&child.getVisibility()==View.VISIBLE)nodes.addLast(child);}}
            }
            if(instances>1 && host.selected()!=result){note(State.MULTIPLE);return null;}
            return result!=null && result.getClass()==host.keyboardClass()?result:null;
        }
        boolean activeForTop(){return !retired&&current==this&&keyboard!=null&&eligible(keyboard)&&inside(keyboard,root)
                && ((board!=null&&board.live())||(slotBoard!=null&&slotBoard.live()));}
        boolean canSend(View k){return activeForTop() && keyboard==k && choose()==k && !host.floating()
                && (slotBoard==null || (wide!=null && wide.owns(k,root)));}
        @Override public boolean onPreDraw(){
            if(retired || current!=this)return true;
            try {
                long now=android.os.SystemClock.uptimeMillis();
                // Once mounted, the board's own pre-draw lease and each tap validate identity/geometry.
                // Do not reflect four host key models on every ripple or cursor animation frame.
                if(!dirty && (board!=null || slotBoard!=null) && now-lastFullCheck<160)return true;
                View k=choose();dirty=false;lastFullCheck=now;
                if(k!=keyboard)reset();
                if(k==null){note(State.NO_TARGET);return true;}
                if(host.floating()){reset();note(State.FLOATING);return true;}
                keyboard=k;note(State.FOUND_T9);
                Rect[] rows=host.rows(k);
                if(rows==null){reset();note(State.GEOMETRY);return true;}
                View selected=k;
                if(actions==null)actions=new SplitBoard.Keys(){
                    public void tap(String label){if(canSend(selected))host.press(selected,label);}
                    public void swap(){if(canSend(selected)){if(slotBoard!=null){wide.swap(selected);}else{left=!left;}dirty=true;root.invalidate();}}
                };
                View slot=k.findViewById(0x7f0903c3);
                if(slot!=null){
                    if(board!=null){board.remove();board=null;}
                    if(wide==null || !wide.owns(k,root) || !(slot instanceof android.widget.FrameLayout f) || f.getParent()!=k){reset();note(State.WAIT_WIDE);return true;}
                    slotBoard=SlotBoard.show(slotBoard,k,f,rows,actions);
                    note(slotBoard!=null&&slotBoard.live()?State.MOUNTED:State.WAIT_WIDE);
                }else{
                    if(slotBoard!=null){slotBoard.remove();slotBoard=null;}
                    board=SplitBoard.show(board,k,rows,left,actions);
                    note(board!=null&&board.live()?State.MOUNTED:State.GEOMETRY);
                }
            } catch(RuntimeException e){reset();note(State.HOST_SKIP);}
            return true;
        }
    }
}
