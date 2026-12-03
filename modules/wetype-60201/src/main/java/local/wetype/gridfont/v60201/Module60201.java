package local.wetype.gridfont.v60201;

import android.app.Application;
import android.app.Instrumentation;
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
import java.util.concurrent.atomic.AtomicReference;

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
    private final DiagnosticTrace phases;
    private final DiagnosticBridge diagnostics;
    private volatile ApplicationInfo diagnosticsIdentity;
    private final AtomicReference<HookHandle> bootstrap = new AtomicReference<>();
    interface NativeFactory { NativeNumberAccess connect(Module60201 module, ClassLoader loader); }
    private final NativeFactory nativeFactory;

    public Module60201() { this(Build60201::archive, HostKeys::new, NativeNumberProbe::connect, true); }
    // Retained fixture-only constructors: the historical comparator doesn't open cross-app IPC.
    Module60201(ArchiveCheck archive, HostFactory bindings) { this(archive, bindings, null); }
    Module60201(ArchiveCheck archive, HostFactory bindings, NativeFactory nativeFactory) { this(archive, bindings, nativeFactory, false); }
    private Module60201(ArchiveCheck archive, HostFactory bindings, NativeFactory nativeFactory, boolean connectDiagnostics) {
        this.archive = archive; this.bindings = bindings; this.nativeFactory = nativeFactory;
        phases = new DiagnosticTrace(this::writePhase, !connectDiagnostics);
        diagnostics = connectDiagnostics ? new DiagnosticBridge(phases) : null;
    }

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        process = p.getProcessName();
        if (!Build60201.PROCESS.equals(process)) return;
        trace(Scene60201.State.MODULE_LOADED);
        installDiagnosticBootstrap();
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
                if (scene.nativeProbe != null) installWideSpace(loader, host.keyboardClass());
                else scene.note(Scene60201.State.WIDE_BINDING_UNAVAILABLE);
                if (scene.nativeProbe == null) scene.note(Scene60201.State.NATIVE_BINDING_UNAVAILABLE);
                if (NativeSplitEditor.connect(this, loader) != null) scene.note(Scene60201.State.NATIVE_ADJUST_READY);
            }
            installed=true; scene.note(Scene60201.State.REGISTERED);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            trace(Scene60201.State.REGISTRATION_UNAVAILABLE);
        }
    }

    /** The wide S1 template owns the punctuation strip and language switch. Give only
     * its num cell to space before the host builds either drawing or touch bounds. */
    private void installWideSpace(ClassLoader loader, Class<?> s1) {
        try {
            Class<?> drawer = Class.forName(H + "keyboard.selfdraw.o", false, loader);
            Method read = drawer.getDeclaredMethod("t1");
            Class<?> data = read.getReturnType();
            Method copy = data.getMethod("deepCopy");
            Method config = data.getMethod("getConfig");
            Method gravity = config.getReturnType().getMethod("getGravity");
            Method keys = data.getMethod("getKeys");
            Method setKeys = data.getMethod("setKeys", java.util.List.class);
            Class<?> key = Class.forName(H + "keyboard.selfdraw.bean.KeyData", false, loader);
            Method id = key.getMethod("getId");
            Method width = key.getMethod("getWidth");
            Method setWidth = key.getMethod("setWidth", Float.class);
            hook(read).intercept(chain -> {
                Object original = chain.proceed();
                if (original == null || chain.getThisObject().getClass() != s1) return original;
                try {
                    if (!Integer.valueOf(2).equals(gravity.invoke(config.invoke(original)))) return original;
                    Object clone = copy.invoke(original);
                    if (clone == original || clone == null) return original;
                    java.util.List<?> rows = (java.util.List<?>) keys.invoke(clone);
                    if (rows.size() != 4 || !(rows.get(3) instanceof java.util.List<?> last)
                            || last.size() != 5) return original;
                    String[] expected = {"symbol", "num", "space", "chSwitch", "enter"};
                    for (int i = 0; i < expected.length; i++) {
                        if (!expected[i].equals(id.invoke(last.get(i)))) return original;
                    }
                    java.util.List<?> sourceRows = (java.util.List<?>) keys.invoke(original);
                    if (((java.util.List<?>) sourceRows.get(3)).get(2) == last.get(2)) return original;
                    Float space = (Float) width.invoke(last.get(2)), num = (Float) width.invoke(last.get(1));
                    if (space == null || num == null || !(space > 0 && num > 0)) return original;
                    setWidth.invoke(last.get(2), space + num);
                    java.util.List<Object> row = new java.util.ArrayList<>(last);
                    row.remove(1);
                    java.util.List<Object> updated = new java.util.ArrayList<>(rows);
                    updated.set(3, row);
                    setKeys.invoke(clone, updated);
                    return clone;
                } catch (ReflectiveOperationException | RuntimeException unavailable) {
                    return original;
                }
            });
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // Host keeps its original space and language switch.
        }
    }

    private void trace(Scene60201.State phase) { phases.record(phase); }

    // LSPosed's exported module logs are separate from Android main. Only bounded names go to either.
    private void writePhase(Scene60201.State phase) {
        Log.i("WeType60201", phase.name());
        log(Log.INFO, "WeType60201", phase.name());
    }

    private void installDiagnosticBootstrap() {
        if (diagnostics == null) return;
        try {
            diagnosticsIdentity = getModuleApplicationInfo();
            if (diagnosticsIdentity == null) return;
            // Scoped to :hld; observe normal Application creation once, without changing its outcome.
            // This runs even when the archive/registration gate later rejects the keyboard hooks.
            Method create = Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class);
            bootstrap.set(hook(create).intercept(chain -> {
                Object result = chain.proceed();
                if (chain.getArg(0) instanceof Application app) attachDiagnostics(app);
                return result;
            }));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Existing service/layout entry can still attach once it has the actual Application.
        }
    }

    private void attachDiagnostics(Application app) {
        if (diagnostics == null) return;
        try {
            if (!diagnostics.attach(app, diagnosticsIdentity)) return;
            HookHandle once = bootstrap.getAndSet(null);
            if (once != null) once.unhook();
        } catch (RuntimeException | LinkageError unavailable) { /* diagnostic only */ }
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
                            if (diagnostics != null && instance instanceof InputMethodService ime) attachDiagnostics(ime.getApplication());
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
