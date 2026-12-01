package local.wetype.gridfont.v60201;

import android.content.pm.ApplicationInfo;
import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

/** An independent module for the examined 4.0.2 binary. No legacy implementation or profiles. */
public final class Module60201 extends XposedModule {
    private static final boolean ENABLE_REGISTRATION = true;
    static final String H = "com.tencent.wetype.plugin.hld.";
    interface ArchiveCheck { boolean accepts(String path); }
    interface HostFactory { HostApi create(ClassLoader loader) throws ReflectiveOperationException; }
    private final ArchiveCheck archive;
    private final HostFactory bindings;
    private String process;
    private volatile boolean installed;
    private final AtomicLong phases = new AtomicLong();
    interface NativeFactory { NativeNumberAccess connect(Module60201 module, ClassLoader loader); }
    private final NativeFactory nativeFactory;
    public Module60201() { this(Build60201::archive, HostKeys::new, NativeNumberProbe::connect); }
    // Retains the historical fixture baseline on this isolated prototype branch only.
    Module60201(ArchiveCheck archive, HostFactory bindings) { this(archive, bindings, null); }
    Module60201(ArchiveCheck archive, HostFactory bindings, NativeFactory nativeFactory) {
        this.archive = archive; this.bindings = bindings; this.nativeFactory = nativeFactory;
    }

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        process = p.getProcessName();
        if (Build60201.PROCESS.equals(process)) trace(Scene60201.State.MODULE_LOADED);
    }

    @Override public void onPackageReady(PackageReadyParam p) {
        if (!ENABLE_REGISTRATION || installed || !Build60201.PROCESS.equals(process)
                || !Build60201.APP.equals(p.getPackageName())) return;
        trace(Scene60201.State.PACKAGE_READY);
        try {
            ApplicationInfo a = p.getApplicationInfo();
            if (a == null || (a.packageName != null && !Build60201.APP.equals(a.packageName)) || !archive.accepts(a.sourceDir)) {
                trace(Scene60201.State.ARCHIVE_REJECTED);
                return;
            }
            ClassLoader loader=p.getClassLoader();
            Class<?> base=Class.forName(H+"keyboard.s",false,loader);
            HostApi host=bindings.create(loader);
            if (!View.class.isAssignableFrom(base) || !base.isAssignableFrom(host.keyboardClass())) {
                trace(Scene60201.State.REGISTRATION_UNAVAILABLE);
                return;
            }
            boolean nativeOnly = nativeFactory != null;
            Scene60201 scene = new Scene60201(host, base, nativeOnly, this::trace);
            boolean fromService=registerService(loader,scene), fromLayout=registerLayout(loader,scene,host);
            if (!fromService && !fromLayout) { trace(Scene60201.State.REGISTRATION_UNAVAILABLE); return; }
            scene.wide=Wide60201.connect(this,loader,scene); // if the native presentation cannot be preserved, leave the template alone
            if (nativeOnly) {
                if (scene.wide != null) scene.nativeProbe = nativeFactory.connect(this, loader);
                else scene.note(Scene60201.State.WIDE_BINDING_UNAVAILABLE);
                if (scene.nativeProbe == null) scene.note(Scene60201.State.NATIVE_BINDING_UNAVAILABLE);
                if (NativeSplitEditor.connect(this, loader) != null) scene.note(Scene60201.State.NATIVE_ADJUST_READY);
            }
            installed=true; scene.note(Scene60201.State.REGISTERED);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            trace(Scene60201.State.REGISTRATION_UNAVAILABLE);
        }
    }

    // LSPosed's exported module logs are separate from the short-lived Android main log.
    // Both outputs use only compile-time phase names, never paths, input, or exception messages.
    private void trace(Scene60201.State phase) {
        long bit = 1L << phase.ordinal();
        if ((phases.getAndUpdate(old -> old | bit) & bit) != 0) return;
        Log.i("WeType60201", phase.name());
        try { log(Log.INFO, "WeType60201", phase.name()); }
        catch (RuntimeException | LinkageError unavailable) { /* no effect on module initialization */ }
    }

    /** One transaction: on any failure disarm and undo the partial service set, not the layout path. */
    private boolean registerService(ClassLoader loader, Scene60201 scene){
        boolean[] ready={false};
        ArrayList<HookHandle> installedHere=new ArrayList<>(6);
        try{
            Class<?> service=Class.forName(H+"WxHldService",false,loader);
            if(!InputMethodService.class.isAssignableFrom(service))return false;
            Method create=service.getDeclaredMethod("onCreateInputView");
            Method start=service.getDeclaredMethod("onStartInputView",EditorInfo.class,boolean.class);
            Method shown=service.getDeclaredMethod("onWindowShown");
            Method finish=service.getDeclaredMethod("onFinishInputView",boolean.class);
            Method hide=service.getDeclaredMethod("onWindowHidden");
            Method destroy=service.getDeclaredMethod("onDestroy");
            Field inputRoot=service.getDeclaredField("A");
            if(create.getReturnType()!=View.class || !ViewGroup.class.isAssignableFrom(inputRoot.getType()))return false;
            inputRoot.setAccessible(true);
            for(Method event:new Method[]{create,start,shown,finish,hide,destroy}){
                installedHere.add(hook(event).intercept(chain->{
                    Object result=chain.proceed();
                    if(!installed || !ready[0] || Looper.myLooper()!=Looper.getMainLooper())return result;
                    try {
                        Object instance=chain.getThisObject();
                        if(event==finish || event==hide || event==destroy)scene.end(instance,event==destroy);
                        else {
                            Object root=event==create?result:inputRoot.get(instance);
                            scene.open(instance,root instanceof ViewGroup g?g:null);
                        }
                    } catch(ReflectiveOperationException | RuntimeException e){scene.note(Scene60201.State.SERVICE_SKIP);}
                    return result;
                }));
            }
            ready[0]=true;return true;
        }catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            for(HookHandle h:installedHere)try{h.unhook();}catch(RuntimeException | LinkageError ignored){}
            scene.note(Scene60201.State.SERVICE_SKIP);return false;
        }
    }
    private boolean registerLayout(ClassLoader loader,Scene60201 scene,HostApi host){
        try{
            Class<?> drawer=Class.forName(H+"keyboard.selfdraw.o",false,loader);
            if(!drawer.isAssignableFrom(host.keyboardClass()))return false;
            Method layout=drawer.getDeclaredMethod("onLayout",boolean.class,int.class,int.class,int.class,int.class);
            hook(layout).intercept(chain->{
                Object result=chain.proceed();
                if(installed && Looper.myLooper()==Looper.getMainLooper()){
                    Object receiver=chain.getThisObject();
                    if(receiver!=null && receiver.getClass()==host.keyboardClass()){
                        try{scene.laidOut((View)receiver);}catch(RuntimeException e){scene.note(Scene60201.State.LAYOUT_SKIP);}
                    }
                }
                return result;
            });
            return true;
        }catch(ReflectiveOperationException | RuntimeException | LinkageError e){scene.note(Scene60201.State.LAYOUT_SKIP);return false;}
    }
}
