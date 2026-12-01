package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** One IME tree generation. No global view hook, input connection or per-key telemetry. */
final class Scene60201 {
    enum State { REGISTERED, SERVICE_SKIP, LAYOUT_SKIP, INPUT_ROOT, DRAWING_ROOT, FOUND_T9,
        NO_TARGET, MULTIPLE, FLOATING, GEOMETRY, WAIT_WIDE, MOUNTED, FINISHED, HOST_SKIP,
        NATIVE_BINDING_UNAVAILABLE, NATIVE_ADJUST_READY, NATIVE_REGION_WAIT, NATIVE_PROBE_REJECTED,
        NATIVE_STAGE_REJECTED, NATIVE_STAGED, NATIVE_POST_LAYOUT_REJECTED,
        MODULE_LOADED, PACKAGE_READY, ARCHIVE_REJECTED, REGISTRATION_UNAVAILABLE, WIDE_BINDING_UNAVAILABLE,
        HOST_VERSION_REJECTED, WIDE_OWNER_UNAVAILABLE, S4_INFLATION_REJECTED, S4_LAYOUT_REJECTED,
        S4_KEY_MAP_REJECTED, S4_PLACEMENT_REJECTED }
    private final HostApi host;
    private final Class<?> base;
    private final WeakHashMap<Object,Boolean> deadServices=new WeakHashMap<>();
    private WeakReference<Object> owner=new WeakReference<>(null);
    private boolean serviceKnown;
    private Canvas current;
    Wide60201 wide;
    NativeNumberAccess nativeProbe;
    private final boolean nativeOnly;
    private final Consumer<State> trace;
    Scene60201(HostApi h, Class<?> base, boolean nativeOnly, Consumer<State> trace) {
        this.host = h; this.base = base; this.nativeOnly = nativeOnly; this.trace = trace;
    }
    void note(State state) { trace.accept(state); }
    void open(Object service,ViewGroup root){
        if(deadServices.containsKey(service))return;
        if(root==null){if(owner.get()==service)clear();return;}
        if(current!=null && current.root==root && owner.get()==service){current.arm();return;}
        if (!Build60201.installed(root.getContext())) { note(State.HOST_VERSION_REJECTED); return; }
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
                    if (Build60201.installed(v.getContext())) { bind(g); note(State.DRAWING_ROOT); }
                    else note(State.HOST_VERSION_REJECTED);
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
    boolean hasWideBoard(){return current != null && current.hasBoard();}
    boolean nativeBindingActive(){Canvas c = current; return c != null && c.hasBoard()
            && c.ownsNow(c.keyboard) && c.boardLive();}
    private final class Canvas implements View.OnAttachStateChangeListener,ViewTreeObserver.OnGlobalLayoutListener,ViewTreeObserver.OnPreDrawListener {
        final ViewGroup root;
        ViewTreeObserver tree;
        View keyboard;
        SlotBoard slotBoard;
        NativeNumberLease nativeLease;
        NativeNumberHostRegion.Figure lastNativeAttempt;
        private static final int NATIVE_RETRY_MS = 180, NATIVE_ATTEMPTS = 3;
        int nativeAttempts, regionWaits;
        long nextNativeAttempt, nextRegionWait;
        final Rect visibleBounds=new Rect();
        SlotBoard.Keys actions;
        long lastFullCheck;
        boolean dirty=true,retired;
        Canvas(ViewGroup g){root=g;}
        void begin(){root.addOnAttachStateChangeListener(this);arm();}
        void arm(){if(retired || current!=this)return;dirty=true;if(!root.isAttachedToWindow())return;
            ViewTreeObserver next=root.getViewTreeObserver();if(next==tree || !next.isAlive())return;
            unlisten();tree=next;tree.addOnPreDrawListener(this);tree.addOnGlobalLayoutListener(this);root.invalidate();}
        void unlisten(){if(tree!=null && tree.isAlive()){tree.removeOnPreDrawListener(this);tree.removeOnGlobalLayoutListener(this);}tree=null;}
        boolean hasBoard() { return nativeOnly ? nativeLease != null : slotBoard != null; }
        boolean boardLive() { return nativeOnly ? nativeLease != null && nativeLease.live() : slotBoard != null && slotBoard.live(); }
        void reset(){
            SlotBoard old = slotBoard;
            NativeNumberLease lease = nativeLease;
            slotBoard = null; nativeLease = null; lastNativeAttempt = null; keyboard = null; actions = null;
            nativeAttempts = 0; nextNativeAttempt = 0; regionWaits = 0; nextRegionWait = 0;
            if (old != null) old.remove();
            if (lease != null) lease.close();
        }
        NativeNumberHostRegion.Figure nativeRegion(View k, FrameLayout slot, View own, boolean hidden) {
            if (nativeProbe == null || !ownsNow(k)) return null;
            return NativeNumberHostRegion.capture(root, k, slot, own, hidden,
                    nativeProbe.protectedStock(k, host.keyboardClass()));
        }
        void stageNative(View k, FrameLayout slot, long now) {
            if (keyboard != k) note(State.FOUND_T9);
            keyboard = k;
            if (nativeProbe == null) { note(State.NATIVE_BINDING_UNAVAILABLE); return; }
            if (nativeLease != null) {
                if (nativeLease.belongs(slot, NativeNumberHostRegion.original(slot))) {
                    if (nativeLease.publish()) {
                        note(State.MOUNTED);
                        nativeAttempts = 0; nextNativeAttempt = 0;
                    }
                    if (!nativeLease.closed()) return;
                }
                note(State.NATIVE_POST_LAYOUT_REJECTED);
                nativeLease.close(); nativeLease = null;
                retryNative(now);
                return; // Wait for async removal before measuring the same native slot again.
            }
            var figure = nativeRegion(k, slot, null, false);
            if (figure == null) {
                note(State.NATIVE_REGION_WAIT);
                // Animation/reparenting may not change the final rectangle or trigger a new layout.
                if (regionWaits < NATIVE_ATTEMPTS && now >= nextRegionWait) {
                    regionWaits++;
                    nextRegionWait = now + NATIVE_RETRY_MS;
                    root.postInvalidateDelayed(NATIVE_RETRY_MS);
                }
                return;
            }
            regionWaits = 0; nextRegionWait = 0;
            if (!figure.equals(lastNativeAttempt)) {
                lastNativeAttempt = figure;
                nativeAttempts = 0; nextNativeAttempt = 0;
            }
            if (nativeAttempts >= NATIVE_ATTEMPTS || now < nextNativeAttempt) return;
            float density = k.getResources().getDisplayMetrics().density;
            if (!Float.isFinite(density) || density <= 0f) return;
            int minHit = (int) Math.ceil(32f * density);
            nativeAttempts++;
            var prepared = nativeProbe.measure(slot, figure.stockWidth(), figure.stockHeight(),
                    figure.side(), figure.protectedRegions(), minHit);
            if (prepared == null) {
                note(State.NATIVE_PROBE_REJECTED);
                State reason = nativeProbe.rejectedMeasureReason();
                if (reason != null) note(reason);
                retryNative(now);
                return;
            }
            nativeLease = NativeNumberLease.stage(slot, prepared,
                    (own, hidden) -> nativeRegion(k, slot, own, hidden),
                    (clip, live) -> nativeProbe.stillFits(prepared, clip, live.side(), live.protectedRegions(), minHit),
                    (clip, x, y) -> nativeProbe.startsOnNativeKey(prepared, clip, x, y));
            if (nativeLease == null) {
                note(State.NATIVE_STAGE_REJECTED);
                retryNative(now);
            } else note(State.NATIVE_STAGED);
        }
        void retryNative(long now) {
            if (nativeAttempts < NATIVE_ATTEMPTS) {
                nextNativeAttempt = now + NATIVE_RETRY_MS;
                root.postInvalidateDelayed(NATIVE_RETRY_MS);
            }
        }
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
        boolean ownsNow(View k){return !retired && current==this && k!=null && keyboard==k && eligible(k)
                && inside(k,root) && choose()==k && !host.floating() && wide!=null && wide.owns(k,root);}
        @Override public boolean onPreDraw(){
            if(retired || current!=this)return true;
            try {
                long now=android.os.SystemClock.uptimeMillis();
                View k=choose();
                if(k!=keyboard)reset();
                if(k==null){note(State.NO_TARGET);return true;}
                // Follow the actual host template. The ordinary template (even landscape, tablet-sized,
                // or on the same window/S1 as a moment ago) never reaches row lookup or any UI change.
                FrameLayout slot=SlotBoard.templateSlot(k);
                if(slot==null){reset();note(State.WAIT_WIDE);return true;}
                if(host.floating()){reset();note(State.FLOATING);return true;}
                if (wide == null || !wide.owns(k, root)) {
                    reset();
                    note(wide == null ? State.WIDE_BINDING_UNAVAILABLE : State.WIDE_OWNER_UNAVAILABLE);
                    return true;
                }
                if (nativeOnly) {
                    stageNative(k, slot, now);
                    return true; // never fall back to synthetic keys on a real production entry
                }
                // Only the expensive row lookup may be throttled, never the template or current owner.
                if(!dirty && slotBoard!=null && slotBoard.forTemplate(k,slot) && now-lastFullCheck<160)return true;
                dirty=false;lastFullCheck=now;keyboard=k;note(State.FOUND_T9);
                Rect[] rows=host.rows(k);
                if(rows==null){reset();note(State.GEOMETRY);return true;}
                if(actions==null)actions=new SlotBoard.Keys(){
                    public boolean current(){return ownsNow(k);}
                    public void tap(String label){if(current())host.press(k,label);}
                    public void swap(){if(current()){wide.swap(k);dirty=true;root.invalidate();}}
                };
                slotBoard=SlotBoard.show(slotBoard,k,slot,rows,actions);
                note(slotBoard!=null&&slotBoard.live()?State.MOUNTED:State.WAIT_WIDE);
            } catch(RuntimeException e){reset();note(State.HOST_SKIP);}
            return true;
        }
    }
}
