package dev.framefit.gravity;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/** Positive proof for a separate, organized, full-display fragment. No WM getters or object cache. */
final class FullFragmentProof {
    private static final String WM = "com.android.server.wm.";
    private static final String LINK="FRAG_LINK", PANE="FRAG_PANE", OWNER="FRAG_OWNER", DISPLAY="FRAG_DISPLAY",
            BOUNDS="FRAG_BOUNDS", ROTATION="FRAG_ROTATION", VENDOR="FRAG_VENDOR";
    private static final int CHILD_LIMIT=16;
    private final Class<?> arClass, tfClass, taskClass, dcClass, areaClass, miuiClass, stubImplClass;
    private final Field parent, dc, children, wms, lock, reparenting, overlayHost, taskRef, arUser, info,
            taskUser, taskUid, taskOverlay, occludes, rotationState, rotationLeash,
            embedded, created, organizer, orgUid, adjacent, companion, finishWith, relative, stub,
            soscOffset, hidden, displayId, di, diId, diType, width, height, rotation, async, launching,
            full, requested, resolved, window, bounds, appBounds, maxBounds, mode, cfgRotation,
            extra, cfgScale, split, inset, waiting, exiting, liveRotation, liveValue, liveDisplay, cfgDisplayRotation;
    private final Field[] paneFlags, vendorConfigFlags;
    private volatile Vendor vendor; // binding only. The embedding implementation may live in a child loader.
    // The 2.7 module always enables this proof policy. Its logging switch only controls
    // diagnostics; disabling logging does not restore strict rejection of wrapper metadata.
    private volatile boolean relaxed;

    FullFragmentProof(ClassLoader cl) throws ReflectiveOperationException {
        stubImplClass=load(cl,WM+"TaskFragmentStubImpl");
        Class<?> wc=load(cl,WM+"WindowContainer"), cc=load(cl,WM+"ConfigurationContainer"), token=load(cl,WM+"WindowToken");
        arClass=load(cl,WM+"ActivityRecord"); tfClass=load(cl,WM+"TaskFragment"); taskClass=load(cl,WM+"Task");
        dcClass=load(cl,WM+"DisplayContent"); areaClass=load(cl,WM+"TaskDisplayArea");
        parent=f(wc,"mParent",wc); dc=f(wc,"mDisplayContent",dcClass); children=f(wc,"mChildren",ArrayList.class);
        wms=ref(wc,"mWmService"); lock=ref(wms.getType(),"mGlobalLock"); reparenting=f(wc,"mReparenting",boolean.class); overlayHost=ref(wc,"mOverlayHost");
        taskRef=f(arClass,"task",taskClass); arUser=i(arClass,"mUserId"); info=f(arClass,"info",ActivityInfo.class);
        taskUser=i(taskClass,"mUserId"); taskUid=i(taskClass,"effectiveUid"); taskOverlay=f(arClass,"mTaskOverlay",boolean.class);
        occludes=f(arClass,"mOccludesParent",boolean.class); rotationState=ref(token,"mFixedRotationTransformState"); rotationLeash=ref(token,"mFixedRotationTransformLeash");
        embedded=f(tfClass,"mIsEmbedded",boolean.class); created=f(tfClass,"mCreatedByOrganizer",boolean.class);
        organizer=ref(tfClass,"mTaskFragmentOrganizer"); orgUid=i(tfClass,"mTaskFragmentOrganizerUid"); adjacent=ref(tfClass,"mAdjacentTaskFragments");
        companion=f(tfClass,"mCompanionTaskFragment",tfClass); finishWith=ref(tfClass,"mCompanionToBeFinishedActivity");
        relative=f(tfClass,"mRelativeEmbeddedBounds",Rect.class); stub=f(tfClass,"mStub",load(cl,WM+"TaskFragmentStub"));
        soscOffset=f(tfClass,"mSoScOffset",Point.class); hidden=i(tfClass,"mForceHiddenFlags");
        paneFlags=flags(tfClass,"mForceTranslucent","mPinned","mMinimized","mRequestedMinimized","mSoScRoot","mIsRemovalRequested","mDelayOrganizedTaskFragmentSurfaceUpdate");
        displayId=i(dcClass,"mDisplayId"); di=ref(dcClass,"mDisplayInfo"); Class<?> d=di.getType();
        diId=i(d,"displayId"); diType=i(d,"type"); width=i(d,"logicalWidth"); height=i(d,"logicalHeight"); rotation=i(d,"rotation");
        async=ref(dcClass,"mAsyncRotationController"); launching=ref(dcClass,"mFixedRotationLaunchingApp");
        waiting=f(dcClass,"mWaitingForConfig",boolean.class); exiting=f(taskClass,"mForceFixedRotationExiting",boolean.class);
        liveRotation=ref(dcClass,"mDisplayRotation"); liveValue=i(liveRotation.getType(),"mRotation");
        liveDisplay=f(liveRotation.getType(),"mDisplayContent",dcClass);
        full=f(cc,"mFullConfiguration",Configuration.class); requested=f(cc,"mRequestedOverrideConfiguration",Configuration.class);
        resolved=f(cc,"mResolvedOverrideConfiguration",Configuration.class); window=ref(Configuration.class,"windowConfiguration");
        Class<?> win=window.getType(); bounds=f(win,"mBounds",Rect.class); appBounds=f(win,"mAppBounds",Rect.class);
        maxBounds=f(win,"mMaxBounds",Rect.class); mode=i(win,"mWindowingMode"); cfgRotation=i(win,"mRotation"); cfgDisplayRotation=i(win,"mDisplayRotation");
        extra=ref(win,"extraWindowConfig"); miuiClass=load(cl,"android.app.MiuiWindowConfiguration");
        if (!extra.getType().isAssignableFrom(miuiClass)) throw new NoSuchFieldException("vendor config type");
        cfgScale=f(miuiClass,"mEmbeddingScale",float.class); split=i(miuiClass,"mMiuiSplitMode"); inset=i(miuiClass,"mEmbeddingStatusBarHeight");
        vendorConfigFlags=flags(miuiClass,"mIsSpecificEmbedded","mFoScaled","mLetterBoxed");
    }

    void setRelaxed(boolean on) { relaxed=on; }
    boolean relaxed() { return relaxed; }
    /** At kind() call sites relaxed mode uses isInstance; it does not change the separate
     * exact() checks on peers and their contents. */
    private boolean kind(Object o,Class<?> c) { return o!=null && (relaxed ? c.isInstance(o) : o.getClass()==c); }
    private boolean tolerate(StringBuilder diag,String code) {
        if (diag != null) d(diag,"pane="+code);
        return relaxed;
    }

    String reject(Object ar,Object task,Configuration parentConfig,Object display,int uid) throws ReflectiveOperationException {
        return reject(ar,task,parentConfig,display,uid,null);
    }

    String reject(Object ar,Object task,Configuration parentConfig,Object display,int uid,
                  StringBuilder diag) throws ReflectiveOperationException {
        if (!kind(ar,arClass) || !kind(task,taskClass) || !kind(display,dcClass)) return LINK;
        Object service=wms.get(ar), global=service==null ? null : lock.get(service);
        // Never take a monitor in the hook. Reject non-WM callers and avoid racing a reparent or fold.
        if (global==null || !Thread.holdsLock(global)) return LINK+":LOCK";
        if (taskRef.get(ar)!=task) { if (!tolerate(diag,"LINK_TASK")) return LINK+":TASK"; }
        Object tf=parent.get(ar), area=parent.get(task);
        if (!kind(tf,tfClass) || parent.get(tf)!=task || !areaClass.isInstance(area) || dc.get(area)!=display
                || dc.get(ar)!=display || dc.get(tf)!=display || dc.get(task)!=display
                || wms.get(tf)!=service || wms.get(task)!=service || wms.get(area)!=service || wms.get(display)!=service) return LINK;
        if (reparenting.getBoolean(ar) || reparenting.getBoolean(area)) {
            if (!tolerate(diag,"LINK_REPARENT")) return LINK;
        }
        ActivityInfo ai=(ActivityInfo)info.get(ar);
        int aiUid=ai==null || ai.applicationInfo==null ? -1 : ai.applicationInfo.uid;
        int arUserV=arUser.getInt(ar), taskUserV=taskUser.getInt(task), taskUidV=taskUid.getInt(task);
        if (diag != null) d(diag,"own="+uid+"/"+aiUid+"/"+arUserV+"/"+taskUserV+"/"+taskUidV);
        if (uid<10000 || uid>19999 || ai==null || ai.applicationInfo==null || aiUid!=uid
                || arUserV!=0 || taskUserV!=0) return OWNER;
        if (taskUidV!=uid && !relaxed) return OWNER;
        boolean arOverlay=taskOverlay.getBoolean(ar), arOccludes=occludes.getBoolean(ar), arHost=overlayHost.get(ar)!=null;
        boolean taskEmb=embedded.getBoolean(task), taskCreated=created.getBoolean(task), taskOrg=organizer.get(task)!=null,
                taskRelative=relative.get(task)!=null;
        if (arOverlay || !arOccludes || arHost || taskEmb || taskCreated || taskOrg || taskRelative) {
            if (diag != null) d(diag,"arFlags=taskOverlay:"+bit(arOverlay)+",occludes:"+bit(arOccludes)
                    +",overlayHost:"+bit(arHost)+",taskEmbedded:"+bit(taskEmb)+",taskCreated:"+bit(taskCreated)
                    +",taskOrganizer:"+bit(taskOrg)+",taskRelative:"+bit(taskRelative));
            if (!tolerate(diag,"AR_LAUNCH_FLAGS")) return PANE;
        }
        Object d=di.get(display);
        if (d==null || displayId.getInt(display)!=0 || diId.getInt(d)!=0 || diType.getInt(d)!=1) return DISPLAY;
        Object live=liveRotation.get(display);
        int settled=rotation.getInt(d);
        if (settled<0 || settled>3 || live==null || liveDisplay.get(live)!=display || liveValue.getInt(live)!=settled) return ROTATION;
        boolean rotWaiting=waiting.getBoolean(display), rotExiting=exiting.getBoolean(task), rotState=rotationState.get(ar)!=null,
                rotLeash=rotationLeash.get(ar)!=null, rotAsync=async.get(display)!=null, rotLaunching=launching.get(display)!=null;
        if (rotWaiting || rotExiting || rotState || rotLeash || rotAsync || rotLaunching) {
            if (diag != null) d(diag,"rotTransient=waiting:"+bit(rotWaiting)+",exiting:"+bit(rotExiting)
                    +",state:"+bit(rotState)+",leash:"+bit(rotLeash)+",async:"+bit(rotAsync)+",launching:"+bit(rotLaunching));
            if (!tolerate(diag,"ROTATE_LAUNCH")) return ROTATION;
        }
        int w=width.getInt(d), h=height.getInt(d);
        if (w<160 || h<=w || h>16384) return BOUNDS;
        Configuration displayCfg=(Configuration)full.get(display); Object dw=displayCfg==null ? null : window.get(displayCfg);
        Rect app=dw==null ? null : (Rect)appBounds.get(dw);
        // System bars may inset the portrait app frame vertically. A partial/inverted horizontal frame is not evidence.
        if (app==null || app.left!=0 || app.right!=w || app.top<0 || app.bottom<=app.top || app.bottom>h || app.bottom-app.top<=w) return BOUNDS;
        String r=config(displayCfg,false,w,h,app,settled,diag);
        if (r!=null) return r+":DISPLAY_CFG";
        r=config(parentConfig,false,w,h,app,settled,diag);
        if (r!=null) return r+":PARENT_ARG";
        r=container(task,w,h,app,settled,diag);
        if (r!=null) return r+":TASK";
        // WM child order is bottom -> top. Only inspect direct container metadata, never sibling activities/windows.
        // The selected opaque AR must be on top; full-size backing TFs alone are NOT a split signal.
        ArrayList<?> peers=list(task), stack=list(tf);
        if (stack==null || stack.isEmpty() || stack.size()>CHILD_LIMIT || stack.get(stack.size()-1)!=ar
                || peers==null || peers.isEmpty() || peers.size()>CHILD_LIMIT || peers.get(peers.size()-1)!=tf) {
            if (diag != null) d(diag,"stack="+(stack==null?"-":stack.size())+",peers="+(peers==null?"-":peers.size()));
            return PANE+":STACK";
        }
        Object org=organizer.get(tf); int owner=orgUid.getInt(tf);
        if (diag != null) d(diag,"org="+(org==null?"none":"obj")+"/"+owner+"/"+uid+";peers="+peers.size());
        if (!(owner==1000 || (owner>=10000 && owner<=19999))) return OWNER;
        if (org==null ? !relaxed : (owner!=uid && owner!=1000)) return OWNER;
        for (int n=0;n<peers.size();n++) {
            Object node=peers.get(n);
            if (!exact(node,tfClass)) {
                // A launch can briefly leave the previous activity as a direct child of the task
                // while the current one is already inside its full-size wrapper. Such a sibling is
                // an activity, not a pane wrapper, so it is recorded and skipped in the experiment.
                if (exact(node,arClass)) {
                    if (diag != null) d(diag,"p"+n+"=AR");
                    if (!tolerate(diag,"PEER_AR")) return PANE+":PEER_TYPE";
                    continue;
                }
                return PANE+":PEER_TYPE";
            }
            if (node==tf && n!=peers.size()-1) return PANE+":STACK_ORDER";
            if (parent.get(node)!=task || dc.get(node)!=display || wms.get(node)!=service) return LINK;
            boolean emb=embedded.getBoolean(node), cre=created.getBoolean(node);
            boolean same=organizer.get(node)==org; int nodeOwner=orgUid.getInt(node);
            if (diag != null) d(diag,"p"+n+"="+bit(emb)+bit(cre)+bit(same)+"/"+nodeOwner);
            // Full-size sibling wrappers can each carry their own organizer token while still being
            // the same app's wrapper; the owner uid is the identity that matters here. A coordinated
            // split is already rejected: every peer must itself cover the whole display below.
            boolean ownerOk=nodeOwner==owner && (nodeOwner==uid || nodeOwner==1000) && (relaxed || same);
            if (!emb || !cre) {
                if (!tolerate(diag,"PEER_FLAGS")) return OWNER;
            }
            if (!ownerOk) return OWNER;
            if (!frame((Rect)relative.get(node),w,h,true)) return BOUNDS;
            // A full-size wrapper containing another layout container is not a proven simple stack.
            ArrayList<?> contents=list(node);
            if (contents==null || contents.size()>CHILD_LIMIT) {
                if (diag != null) d(diag,"contents="+(contents==null?"-":contents.size()));
                return PANE+":CONTENTS";
            }
            for (int j=0;j<contents.size();j++) if (!exact(contents.get(j),arClass)) return PANE+":CONTENTS_TYPE";
            r=container(node,w,h,app,settled,diag);
            if (r!=null) return r+(node==tf?":CURRENT_TF":":BACK_TF");
        }
        return null;
    }

    /** Called immediately after a positive proof under the same already-held WM lock. Save dimensions, never its Rect. */
    long extent(Configuration cfg) throws IllegalAccessException {
        Rect r=(Rect)bounds.get(window.get(cfg));
        return r==null || r.left!=0 || r.top!=0 || r.right<=0 || r.bottom<=r.right ? 0L
                : ((long)r.right << 32) | (r.bottom & 0xffffffffL);
    }

    private ArrayList<?> list(Object x) throws IllegalAccessException {
        Object a=children.get(x); return exact(a,ArrayList.class) ? (ArrayList<?>)a : null;
    }
    private String container(Object x,int w,int h,Rect app,int settled,StringBuilder diag) throws ReflectiveOperationException {
        boolean adj=adjacent.get(x)!=null, cmp=companion.get(x)!=null, fin=finishWith.get(x)!=null;
        if (adj || cmp || fin) {
            if (diag != null) d(diag,"split=adj:"+bit(adj)+",cmp:"+bit(cmp)+",fin:"+bit(fin));
            // A true side-by-side embedding already fails the full-size bounds check below; these
            // bookkeeping flags alone (and their transient launch values) must not veto the move.
            if (!tolerate(diag,"SPLIT_FLAGS")) return PANE;
        }
        boolean wrapReparent=reparenting.getBoolean(x), wrapHost=overlayHost.get(x)!=null;
        int hiddenFlags=hidden.getInt(x);
        boolean pane=any(paneFlags,x);
        if (wrapReparent || wrapHost || hiddenFlags!=0 || pane) {
            if (diag != null) d(diag,"wrapFlags=reparent:"+bit(wrapReparent)+",overlayHost:"+bit(wrapHost)
                    +",hidden:"+hiddenFlags+",paneFlags:"+bit(pane));
            if (!tolerate(diag,"WRAP_LAUNCH_FLAGS")) return PANE;
        }
        Point p=(Point)soscOffset.get(x);
        if (p==null || p.x!=0 || p.y!=0) {
            if (diag != null) d(diag,"sosc="+(p==null?"-":p.x+","+p.y));
            return VENDOR;
        }
        Object v=stub.get(x);
        if (v==null) {
            if (diag != null) d(diag,"stub=null");
            return VENDOR;
        }
        boolean stubExact=(WM+"TaskFragmentStubImpl").equals(v.getClass().getName());
        if (!stubExact && !(relaxed && stubImplClass.isInstance(v))) {
            if (diag != null) d(diag,"stub="+v.getClass().getName());
            return VENDOR;
        }
        Vendor fields=vendor;
        if (fields==null) {
            // Actual ROM service may use a descendant classloader for the interface implementation.
            // Bind the proven ROM base class once; a ROM subclass inherits those fields.
            try { fields=new Vendor(stubImplClass,tfClass); vendor=fields; }
            catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return VENDOR; }
        }
        if (!fields.neutral(v,x,diag) && !relaxed) return VENDOR+":TRANSFORM";
        String r=config((Configuration)full.get(x),false,w,h,app,settled,diag);
        if (r!=null) return r+":FULL";
        r=config((Configuration)requested.get(x),true,w,h,app,settled,diag);
        if (r!=null) return r+":REQUESTED";
        r=config((Configuration)resolved.get(x),true,w,h,app,settled,diag);
        return r==null?null:r+":RESOLVED";
    }
    private String config(Configuration c,boolean override,int w,int h,Rect app,int settled,StringBuilder diag) throws IllegalAccessException {
        if (c==null) return BOUNDS;
        Object win=window.get(c);
        if (win==null || !(c.orientation==Configuration.ORIENTATION_PORTRAIT || (override && c.orientation==0))) return BOUNDS;
        int m=mode.getInt(win), rot=cfgRotation.getInt(win);
        int displayRot=cfgDisplayRotation.getInt(win);
        if ((rot!=settled && !(override && rot==-1)) || (displayRot!=settled && !(override && displayRot==-1))) return ROTATION;
        if (m!=1 && !(override && m==0)) return PANE;
        Rect ab=(Rect)appBounds.get(win);
        // Edge-to-edge tasks can use the entire display instead of the display's bar-inset app area.
        // These are the only two explicit app frames accepted; neither permits a side pane.
        if (!frame((Rect)bounds.get(win),w,h,override) || !frame((Rect)maxBounds.get(win),w,h,override)
                || !(ab==null ? override : frame(ab,w,h,false)
                    || app.left==ab.left && app.top==ab.top && app.right==ab.right && app.bottom==ab.bottom)) return BOUNDS;
        Object e=extra.get(win);
        if (!exact(e,miuiClass)) return VENDOR;
        int s=split.getInt(e);
        float sc=cfgScale.getFloat(e);
        int statusInset=inset.getInt(e), mask=flagMask(vendorConfigFlags,e);
        if (!(sc==1f && (s==-1 || s==0) && statusInset==0 && mask==0)) {
            if (diag != null) d(diag,"wcfg="+sc+"/"+s+"/"+statusInset+"/"+bits(vendorConfigFlags,mask));
            if (!relaxed) return VENDOR;
        }
        return null;
    }
    private static boolean frame(Rect r,int w,int h,boolean inherit) {
        return r!=null && r.left==0 && r.top==0 && ((r.right==w && r.bottom==h) || (inherit && r.right==0 && r.bottom==0));
    }

    private static final class Vendor {
        final Class<?> type;
        final Field back, scale, last, pending, before, transition;
        final Field[] flags;
        Vendor(Class<?> type,Class<?> tf) throws ReflectiveOperationException {
            this.type=type; back=f(type,"mTf",tf); scale=f(type,"mScale",float.class); last=f(type,"mLastScale",float.class);
            pending=f(type,"mPendingStartScale",float.class); before=f(type,"mScaleBeforeSpecialVideo",float.class);
            transition=i(type,"mPendingScaleTransitionId"); flags=flags(type,"mMiuiEmbedded","mSpecialVideo","mIsAdjInSpecialVideo","mIsExpand","mIsTfInfoChanging");
        }
        boolean neutral(Object v,Object x,StringBuilder diag) throws IllegalAccessException {
            boolean exactType=exact(v,type);
            // Validate the bound fields even without output. A same-name class from another
            // loader is not a receiver for back.get(v); its reflection failure must propagate.
            boolean sameBack=back.get(v)==x;
            float sc=scale.getFloat(v), prev=last.getFloat(v), pnd=pending.getFloat(v), bef=before.getFloat(v);
            int tr=transition.getInt(v), mask=flagMask(flags,v);
            boolean ok=exactType && sameBack && sc==1f && prev==1f && pnd==1f && bef==1f && tr==-2 && mask==0;
            if (!ok && diag != null) d(diag,"vnd=back="+bit(sameBack)+",sc="+sc+",last="+prev
                    +",pnd="+pnd+",bef="+bef+",tr="+tr+",fl="+bits(flags,mask));
            return ok;
        }
    }
    private static int bit(boolean v) { return v?1:0; }
    private static void d(StringBuilder b,String s) {
        if (b.length()>0) b.append(' ');
        b.append(s);
    }
    // Both vendor flag lists are fixed at binding (three or five fields). Read each
    // flag once for validation; formatting field names is only needed for diagnostics.
    private static int flagMask(Field[] fs,Object o) throws IllegalAccessException {
        int mask=0;
        for (int n=0;n<fs.length;n++) if (fs[n].getBoolean(o)) mask |= 1<<n;
        return mask;
    }
    private static String bits(Field[] fs,int mask) {
        if (mask==0) return "none";
        StringBuilder s=new StringBuilder();
        for (int n=0;n<fs.length;n++) if ((mask & (1<<n))!=0) {
            if (s.length()>0) s.append('+');
            s.append(fs[n].getName().substring(1));
        }
        return s.toString();
    }
    private static boolean exact(Object o,Class<?> c) { return o!=null && o.getClass()==c; }
    private static boolean any(Field[] flags,Object obj) throws IllegalAccessException {
        for (Field b:flags) if (b.getBoolean(obj)) return true;
        return false;
    }
    private static Class<?> load(ClassLoader cl,String name) throws ClassNotFoundException { return Class.forName(name,false,cl); }
    private static Field[] flags(Class<?> c,String... names) throws ReflectiveOperationException {
        Field[] out=new Field[names.length];
        for (int n=0;n<out.length;n++) out[n]=f(c,names[n],boolean.class);
        return out;
    }
    private static Field i(Class<?> c,String n) throws ReflectiveOperationException { return f(c,n,int.class); }
    private static Field ref(Class<?> c,String n) throws ReflectiveOperationException { return f(c,n,null); }
    private static Field f(Class<?> c,String n,Class<?> type) throws ReflectiveOperationException {
        Field field=c.getDeclaredField(n);
        if (Modifier.isStatic(field.getModifiers()) || (type==null ? field.getType().isPrimitive() : field.getType()!=type)) throw new NoSuchFieldException(n);
        field.setAccessible(true); return field;
    }
}
