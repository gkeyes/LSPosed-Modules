package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import io.github.libxposed.api.XposedInterface.HookHandle;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Optional 60201 native split adjuster. No editor creation, preference write or synthetic event. */
final class NativeSplitEditor {
    interface Original { Object run() throws Throwable; }
    interface Host {
        Sample sample(Object editor, View grip, Object binding) throws ReflectiveOperationException;
        void margins(Object editor, int top, int start, int end) throws ReflectiveOperationException;
        default boolean stillOwns(Object editor, View grip, Object binding, Object k, Object token) throws ReflectiveOperationException {
            Sample s=sample(editor,grip,binding); return s!=null && s.keyboard==k && s.token==token;
        }
    }

    // s/t/w and the other native baseline fields are refreshed on native UP, not on each MOVE.
    record Figure(int width, int half, int top, int height, int start, int end, int gap,
                  int minStart, int minEnd, int maxGap, int maxSpan, int originX, int originY) {
        NativeSplitTravel.Position position(int request) {
            long span = 2L * half + gap;
            if (top < 0 || height <= 0 || maxGap < gap || maxSpan < span) return null;
            int cap = (int) (Math.min((long) maxGap - gap, maxSpan - span) / 2);
            return NativeSplitTravel.outward(width, half, half, start, end, gap, minStart, minEnd,
                    Math.min(request, cap));
        }
    }
    // The two actual LayoutParams and the last laid-out rectangles can differ for a frame.
    record Sample(Object keyboard, Object token, boolean left, Figure figure, int lpStep, int drawnStep) {}
    private static final class Drag {
        final WeakReference<Object> editor, binding, keyboard, token;
        final WeakReference<View> grip;
        final long time; final int id, x, y; final boolean left; final Figure initial;
        int emitted, peak; boolean leased, failed;
        Drag(Object e, View v, Object b, MotionEvent m, Sample s) {
            editor = new WeakReference<>(e); grip = new WeakReference<>(v); binding = new WeakReference<>(b);
            keyboard = new WeakReference<>(s.keyboard); token = new WeakReference<>(s.token);
            time = m.getDownTime(); id = m.getPointerId(0); x = (int) m.getRawX(); y = (int) m.getRawY();
            initial = s.figure; left = s.left;
        }
        boolean matches(Object e, View v, Object b, MotionEvent m) {
            return editor.get() == e && grip.get() == v && binding.get() == b && time == m.getDownTime();
        }
        boolean current(Sample s) {
            return s != null && keyboard.get() == s.keyboard && token.get() == s.token && left == s.left
                    && initial.equals(s.figure) && s.lpStep == emitted && s.drawnStep >= 0 && s.drawnStep <= peak;
        }
    }
    private record Move(Drag drag, int dx, NativeSplitTravel.Position position) {}
    private final Host host;
    private Drag drag;
    private Move pending;
    private boolean entering;
    private volatile boolean ready;
    private HookHandle outer, inner;

    NativeSplitEditor(Host host) { this.host = host; }
    private Sample sample(Object e, View v, Object b) {
        try { return host.sample(e, v, b); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unusable) { return null; }
    }
    private boolean owns(Drag d, Object e, View v, Object b) {
        try { return host.stillOwns(e,v,b,d.keyboard.get(),d.token.get()); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return false; }
    }
    private static boolean finite(MotionEvent m) {
        return m.getPointerCount() == 1 && Float.isFinite(m.getRawX()) && Float.isFinite(m.getRawY());
    }

    /** Always preserves the original l(View,MotionEvent,binding) call/return, including false or a throw. */
    Object event(Object e, View v, Object b, MotionEvent m, Original original) throws Throwable {
        if (Looper.myLooper() != Looper.getMainLooper() || e == null || v == null || b == null || m == null)
            return original.run();
        if (entering) { // Suppress our one-call privilege for any nested native event, even on this receiver.
            pending = null; drag = null; return original.run();
        }
        entering = true;
        try {
            int action = m.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                drag = null;
                Object result = original.run();
                if (Boolean.TRUE.equals(result) && finite(m)) {
                    Sample s = sample(e, v, b);
                    if (s != null && s.lpStep == 0 && s.drawnStep == 0) {
                        var probe = s.figure.position(1);
                        if (probe != null && probe.traveled() > 0) drag = new Drag(e, v, b, m, s);
                    }
                }
                return result;
            }
            Drag d = drag;
            if (d == null) return original.run();
            if (!d.matches(e, v, b, m)) { drag = null; return original.run(); }
            if (action == MotionEvent.ACTION_UP) { drag = null; return original.run(); } // host computes Preview
            if (action != MotionEvent.ACTION_MOVE || !finite(m) || m.getPointerId(0) != d.id) {
                drag = null;
                // l does not undo its transient LPs on CANCEL. Restore only our own unchanged preview,
                // while both bindings are still owned. Never synthesize UP or call Preview/Confirm.
                if (!d.failed && d.emitted != 0 && d.current(sample(e, v, b)))
                    setMargins(d, e, d.initial.start, d.initial.end);
                return original.run();
            }
            long dx = (long) (int) m.getRawX() - d.x, dy = (long) (int) m.getRawY() - d.y;
            long out = d.left ? -dx : dx;
            if (dx < Integer.MIN_VALUE || dx > Integer.MAX_VALUE || (!d.leased && (out <= 0 || out <= 2 * Math.abs(dy)))) {
                drag = null; return original.run();
            }
            if (d.failed ? !owns(d,e,v,b) : !d.current(sample(e, v, b))) { drag = null; return original.run(); }
            // Once leased do NOT alternate between translation and native resize. Reversing all the
            // way across DOWN clamps at zero; a new inward/vertical gesture remains entirely stock.
            var p = d.initial.position((int)Math.max(0L,Math.min(out,Integer.MAX_VALUE)));
            if (p == null) { drag = null; return original.run(); }
            pending = new Move(d, (int) dx, p);
            try { return original.run(); }
            finally { if (pending != null) drag = null; } // no matching nested q: stock actually ran
        } catch (Throwable failure) {
            drag = null; throw failure; // never redispatch a partially executed event
        } finally { pending = null; entering = false; }
    }

    /** An unscoped q, an outer grip, or even another split editor always calls its own resize. */
    Object resize(Object e, int dl, int dt, int dr, int db, Object b, Original original) throws Throwable {
        if (Looper.myLooper() != Looper.getMainLooper()) return original.run();
        Move m = pending;
        if (m == null || m.drag != drag || e != drag.editor.get() || b != drag.binding.get()
                || dt != 0 || db != 0 || dl != (drag.left ? 0 : m.dx) || dr != (drag.left ? m.dx : 0))
            return original.run();
        pending = null; // single use, also during either native setter's callbacks
        Drag d = drag;
        if (d.failed) return null; // a previous native write may have partially acted; never replay that gesture
        if (!d.current(sample(e, d.grip.get(), b))) { drag = null; return original.run(); }
        d.leased = true;
        if (m.position.traveled() != d.emitted && !setMargins(d, e, m.position.start(), m.position.end())) return null;
        d.emitted = m.position.traveled(); d.peak = Math.max(d.peak, d.emitted);
        return null; // q returns void; authentic l continues to its own o() and its own boolean return
    }
    private boolean setMargins(Drag d, Object e, int start, int end) {
        try { host.margins(e, d.initial.top, start, end); return true; }
        catch (ReflectiveOperationException | RuntimeException | LinkageError changedDuringWrite) {
            d.failed = true; return false; // no module-originated exception or second stock q after t may have acted
        }
    }

    /** Caller must have passed the module's pinned archive + package/process gate. Not wired on its own. */
    static NativeSplitEditor connect(Module60201 module, ClassLoader cl) {
        NativeSplitEditor a = null;
        try {
            String h = Module60201.H;
            Class<?> e = Class.forName(h + "adjust.e", false, cl), b = Class.forName("za.f", false, cl);
            Class<?> base = Class.forName(h + "adjust.f", false, cl), manager = Class.forName(h + "adjust.b", false, cl);
            Class<?> listener = Class.forName(h + "adjust.i", false, cl), model = Class.forName(h + "model.N", false, cl);
            Class<?> keyboard = Class.forName(h + "keyboard.s", false, cl), s1 = Class.forName(h + "keyboard.selfdraw.S1ChineseT9Keyboard", false, cl);
            if (e.getSuperclass() != base || base.getSuperclass() != RelativeLayout.class || !listener.isAssignableFrom(manager)
                    || !keyboard.isAssignableFrom(s1)) return null;
            Mirror mirror = new Mirror(e, b, manager, base, listener, model, keyboard, s1, Class.forName(h + "s", false, cl));
            Method l = method(e, "l", boolean.class, View.class, MotionEvent.class, b);
            Method n = method(e, "n", boolean.class, View.class, MotionEvent.class, b);
            Method q = method(e, "q", void.class, int.class, int.class, int.class, int.class, b);
            Method r = e.getDeclaredMethod("r", e, int.class, int.class, int.class, int.class, b, int.class, Object.class);
            if (r.getReturnType() != void.class || !Modifier.isStatic(r.getModifiers())
                    || !module.deoptimize(n) || !module.deoptimize(l) || !module.deoptimize(r)) return null;
            a = new NativeSplitEditor(mirror); final NativeSplitEditor adapter = a;
            adapter.inner = module.hook(q).intercept(c -> !adapter.ready ? c.proceed() : adapter.resize(c.getThisObject(),
                    (Integer)c.getArg(0), (Integer)c.getArg(1), (Integer)c.getArg(2), (Integer)c.getArg(3), c.getArg(4), c::proceed));
            adapter.outer = module.hook(l).intercept(c -> !adapter.ready ? c.proceed() : adapter.event(c.getThisObject(),
                    (View)c.getArg(0), c.getArg(2), (MotionEvent)c.getArg(1), c::proceed));
            adapter.ready = true; return adapter;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (a != null) a.close(); return null;
        }
    }
    void close() {
        ready = false;
        for (HookHandle handle : new HookHandle[]{outer, inner}) if (handle != null)
            try { handle.unhook(); } catch (RuntimeException | LinkageError ignored) { /* disarmed */ }
    }
    private static Field field(Class<?> c, String key, Class<?> type, boolean stat) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(key);
        if (f.getType() != type || Modifier.isStatic(f.getModifiers()) != stat) throw new NoSuchFieldException(key);
        f.setAccessible(true); return f;
    }
    private static Method method(Class<?> c, String key, Class<?> result, Class<?>... args) throws ReflectiveOperationException {
        Method m = c.getDeclaredMethod(key, args);
        if (m.getReturnType() != result || Modifier.isStatic(m.getModifiers())) throw new NoSuchMethodException(key);
        m.setAccessible(true); return m;
    }

    /** Exact snapshots: b.j/k owns e; E/F are the native bindings, u/q their physical right/left grips. */
    static final class Mirror implements Host {
        final Class<?> editor, s1;
        final Field installedEditor, split, singleton, listener, anchor, model, left, right, box, leftGrip, rightGrip;
        final Field g, h, o, s, t, w, p, q, r, n;
        final Method selected, mode, translate; final int leftId, rightId;
        Mirror(Class<?> e, Class<?> bind, Class<?> manager, Class<?> base, Class<?> listenerType,
               Class<?> modelType, Class<?> keyboards, Class<?> s1, Class<?> ids) throws ReflectiveOperationException {
            this.editor=e; this.s1=s1;
            installedEditor=field(manager,"k",base,true); split=field(manager,"l",boolean.class,true);
            singleton=field(manager,"a",manager,true); listener=field(e,"a",listenerType,false); anchor=field(manager,"d",View.class,true);
            model=field(modelType,"a",modelType,true); selected=method(modelType,"p0",keyboards); mode=method(modelType,"n0",int.class);
            left=field(e,"E",bind,false); right=field(e,"F",bind,false); box=field(bind,"c",RelativeLayout.class,false);
            leftGrip=field(bind,"q",FrameLayout.class,false); rightGrip=field(bind,"u",FrameLayout.class,false);
            leftId=field(ids,"left_rv",int.class,true).getInt(null); rightId=field(ids,"right_rv",int.class,true).getInt(null);
            if (leftId <= 0 || rightId <= 0 || leftId == rightId) throw new NoSuchFieldException("grip IDs");
            g=number(e,"g"); h=number(e,"h"); o=number(e,"o"); s=number(e,"s"); t=number(e,"t"); w=number(e,"w");
            p=number(e,"p"); q=number(e,"q"); r=number(e,"r"); n=number(e,"n");
            translate=method(e,"t",void.class,boolean.class,int.class,int.class);
        }
        private static Field number(Class<?> e, String key) throws ReflectiveOperationException { return field(e,key,int.class,false); }
        @Override public void margins(Object e, int top, int start, int end) throws ReflectiveOperationException {
            // t changes only top and the relevant outer margin, on the existing LP. Keep a narrow
            // undo guard in case setLayoutParams raises after modifying one/both native objects.
            RelativeLayout l=(RelativeLayout)box.get(left.get(e)), rr=(RelativeLayout)box.get(right.get(e));
            var a=(RelativeLayout.LayoutParams)l.getLayoutParams(); var b=(RelativeLayout.LayoutParams)rr.getLayoutParams();
            int wasStart=a.getMarginStart(), wasEnd=b.getMarginEnd(); Object expectedKeyboard=selected.invoke(model.get(null));
            if (a.topMargin!=top || b.topMargin!=top || !sameTarget(e,expectedKeyboard)) throw new IllegalStateException("changed native editor");
            try {
                translate.invoke(e,true,top,start);
                if (!sameTarget(e,expectedKeyboard) || l.getLayoutParams()!=a || rr.getLayoutParams()!=b
                        || a.getMarginStart()!=start || b.getMarginEnd()!=wasEnd) throw new IllegalStateException("changed native panels");
                translate.invoke(e,false,top,end);
                if (rr.getLayoutParams()!=b || b.getMarginEnd()!=end) throw new IllegalStateException("changed native margin");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                // No retry of t/q, no Preview, no writes on a changed receiver or foreign LP. Only
                // undo observable pending values written by this invocation, before native UP.
                if (sameTarget(e,expectedKeyboard) && a!=b && a.topMargin==top && b.topMargin==top
                        && l.getLayoutParams()==a && rr.getLayoutParams()==b && inside(l,(View)e) && inside(rr,(View)e)) {
                    if (wasStart!=start && a.getMarginStart()==start) { a.setMarginStart(wasStart); l.requestLayout(); }
                    if (wasEnd!=end && b.getMarginEnd()==end) { b.setMarginEnd(wasEnd); rr.requestLayout(); }
                }
                throw failure; // state machine contains this without another original invocation
            }
        }
        private boolean sameTarget(Object editor, Object k) throws ReflectiveOperationException {
            Object m=model.get(null); View a=(View)anchor.get(null);
            return editor!=null && editor.getClass()==this.editor && installedEditor.get(null)==editor && split.getBoolean(null)
                    && listener.get(editor)==singleton.get(null) && m!=null && k!=null && k.getClass()==s1
                    && Integer.valueOf(0).equals(mode.invoke(m)) && selected.invoke(m)==k && ((View)editor).isAttachedToWindow()
                    && a!=null && a.isAttachedToWindow() && ((View)k).isAttachedToWindow() && a.getRootView()==((View)k).getRootView();
        }
        @Override public boolean stillOwns(Object e, View grip,Object binding,Object k,Object token) throws ReflectiveOperationException {
            if (!sameTarget(e,k) || token==null || ((View)e).getWindowToken()!=token || grip==null || binding==null) return false;
            return binding==left.get(e) && grip==rightGrip.get(binding) && grip.getId()==rightId
                    || binding==right.get(e) && grip==leftGrip.get(binding) && grip.getId()==leftId;
        }
        @Override public Sample sample(Object e, View grip, Object binding) throws ReflectiveOperationException {
            if (e == null || e.getClass() != editor || grip == null || binding == null || installedEditor.get(null) != e
                    || !split.getBoolean(null) || listener.get(e) != singleton.get(null)) return null;
            View view = (View)e, hostAnchor = (View)anchor.get(null); Object manager = model.get(null);
            if (manager == null || !Integer.valueOf(0).equals(mode.invoke(manager))) return null;
            View k = (View)selected.invoke(manager);
            if (k == null || k.getClass() != s1 || hostAnchor == null || !k.isAttachedToWindow() || !hostAnchor.isAttachedToWindow()
                    || hostAnchor.getRootView() != k.getRootView() || !view.isAttachedToWindow() || view.getWindowToken() == null
                    || view.getDisplay() == null || k.getDisplay() == null || view.getDisplay().getDisplayId() != k.getDisplay().getDisplayId()) return null;
            Object a=left.get(e), b=right.get(e);
            if (a==null || b==null || a==b) return null;
            boolean isLeft=binding==a;
            if ((!isLeft && binding!=b) || grip!=(isLeft?rightGrip:leftGrip).get(binding) || grip.getId()!=(isLeft?rightId:leftId)) return null;
            RelativeLayout l=(RelativeLayout)box.get(a), rr=(RelativeLayout)box.get(b);
            if (l==null || rr==null || l==rr || !inside(grip, isLeft?l:rr) || !inside(l,view) || !inside(rr,view)
                    || !plain(grip) || !plain(l) || !plain(rr) || !plain(view)) return null;
            if (!(l.getLayoutParams() instanceof RelativeLayout.LayoutParams lp) || !(rr.getLayoutParams() instanceof RelativeLayout.LayoutParams rp)
                    || !anchorRule(lp, RelativeLayout.ALIGN_PARENT_LEFT) || !anchorRule(rp, RelativeLayout.ALIGN_PARENT_RIGHT)) return null;
            int width=g.getInt(e), origin[]=xy(view), lx[]=xy(l), rx[]=xy(rr), gx[]=xy(grip);
            int half=lp.width, height=lp.height, top=r.getInt(e), start=s.getInt(e), end=t.getInt(e), gap=w.getInt(e);
            if (width!=view.getWidth() || width<=0 || half<=0 || half!=rp.width || half!=l.getWidth() || half!=rr.getWidth()
                    || height<=0 || height!=rp.height || height!=l.getHeight() || height!=rr.getHeight() || height!=q.getInt(e)
                    || lp.topMargin!=top || rp.topMargin!=top || lx[1]!=rx[1] || top<0 || gap<=0 || gap<n.getInt(e)
                    || (long)start+half+gap+half+end!=width || 2L*half+gap!=p.getInt(e)) return null;
            long gl=gx[0], gr=gl+grip.getWidth(), panel=(isLeft?lx:rx)[0];
            if (grip.getWidth()<=0 || grip.getHeight()<=0 || gl<panel || gr>panel+half
                    || (isLeft ? gl+gr<=2L*panel+half : gl+gr>=2L*panel+half)) return null;
            long measured=(long)start-(lx[0]- (long)origin[0]);
            if (measured<0 || (long)end-(origin[0]+(long)width-rx[0]-half)!=measured) return null;
            long applied=(long)start-lp.getMarginStart();
            if (applied<0 || applied>Integer.MAX_VALUE || (long)end-rp.getMarginEnd()!=applied || measured>Integer.MAX_VALUE) return null;
            Rect leftRoom=room(l,view), rightRoom=room(rr,view); View ime=k.getRootView(); Rect viewport=new Rect();
            if (leftRoom==null || rightRoom==null || !ime.getLocalVisibleRect(viewport)) return null;
            int[] im=xy(ime); viewport.offset(im[0],im[1]);
            Rect visibleWindow=new Rect(); view.getWindowVisibleDisplayFrame(visibleWindow);
            if (!viewport.intersect(visibleWindow) || viewport.top>lx[1] || (long)lx[1]+height>viewport.bottom) return null;
            long lo=Math.max((long)origin[0],Math.max(leftRoom.left,viewport.left));
            long hi=Math.min(origin[0]+(long)width,Math.min(rightRoom.right,viewport.right));
            if (lo>lx[0] || hi<rx[0]+(long)half || !leftRoom.contains(lx[0],lx[1],lx[0]+half,lx[1]+height)
                    || !rightRoom.contains(rx[0],rx[1],rx[0]+half,rx[1]+height)) return null;
            Figure f=new Figure(width,half,top,height,start,end,gap,(int)(lo-origin[0]),(int)(origin[0]+(long)width-hi),
                    o.getInt(e),h.getInt(e),origin[0],origin[1]);
            return new Sample(k,view.getWindowToken(),isLeft,f,(int)applied,(int)measured);
        }
        private static boolean anchorRule(RelativeLayout.LayoutParams lp, int align) {
            int[] rules = lp.getRules();
            for (int i=0;i<rules.length;i++) if (rules[i]!=(i==align?RelativeLayout.TRUE:0)) return false;
            return true;
        }
        private static int[] xy(View v) { int[] a=new int[2]; v.getLocationOnScreen(a); return a; }
        private static boolean inside(View v, View ancestor) {
            for (; v!=null; v=v.getParent() instanceof View parent ? parent:null) if (v==ancestor) return true;
            return false;
        }
        private static boolean plain(View v) {
            return v.isShown() && v.isEnabled() && v.getWindowVisibility()==View.VISIBLE && v.getAlpha()>0f
                    && v.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR && v.getMatrix().isIdentity()
                    && v.getScrollX()==0 && v.getScrollY()==0 && v.getAnimation()==null;
        }
        /** Only translationally unambiguous, currently visible content in the native popup. */
        private static Rect room(View panel, View editor) {
            if (!(panel.getParent() instanceof RelativeLayout)) return null;
            Rect room=null; boolean found=false;
            for (View v=(View)panel.getParent(); v!=null; v=v.getParent() instanceof View parent?parent:null) {
                if (!plain(v)) return null;
                Rect r=new Rect(); if (!v.getLocalVisibleRect(r)) return null;
                Rect clip=v.getClipBounds(); if (clip!=null && !r.intersect(clip)) return null;
                if (v instanceof ViewGroup group) {
                    if (group.getLayoutTransition()!=null || group.getLayoutAnimation()!=null) return null;
                    if (group.getClipToPadding() && !r.intersect(v.getPaddingLeft(),v.getPaddingTop(),
                            v.getWidth()-v.getPaddingRight(),v.getHeight()-v.getPaddingBottom())) return null;
                }
                int[] at=xy(v); r.offset(at[0],at[1]);
                if (room==null) room=r; else if (!room.intersect(r)) return null;
                if (v==editor) found=true;
            }
            return found ? room : null;
        }
    }
}
