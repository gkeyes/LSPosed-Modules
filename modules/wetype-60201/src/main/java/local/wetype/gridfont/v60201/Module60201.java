package local.wetype.gridfont.v60201;

import android.content.pm.ApplicationInfo;
import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** An independent module for the examined 4.0.2 binary. No legacy implementation or profiles. */
public final class Module60201 extends XposedModule {
    private static final boolean ENABLE_REGISTRATION = true;
    static final String H = "com.tencent.wetype.plugin.hld.";
    interface ArchiveCheck { boolean accepts(String path); }
    interface HostFactory { HostApi create(ClassLoader loader) throws ReflectiveOperationException; }
    private final ArchiveCheck archive;
    private final HostFactory bindings;
    private String process;
    private boolean installed;
    public Module60201() { this(Build60201::archive, HostKeys::new); }
    Module60201(ArchiveCheck archive, HostFactory bindings) {this.archive=archive;this.bindings=bindings;}

    @Override public void onModuleLoaded(ModuleLoadedParam p) {process=p.getProcessName();}
    @Override public void onPackageReady(PackageReadyParam p) {
        if (!ENABLE_REGISTRATION || installed || !Build60201.PROCESS.equals(process)
                || !Build60201.APP.equals(p.getPackageName())) return;
        ApplicationInfo a=p.getApplicationInfo();
        if (a==null || (a.packageName!=null && !Build60201.APP.equals(a.packageName)) || !archive.accepts(a.sourceDir)) return;
        try {
            ClassLoader loader=p.getClassLoader();
            Class<?> service=Class.forName(H+"WxHldService",false,loader);
            if (!InputMethodService.class.isAssignableFrom(service)) return;
            Class<?> keyboardBase=Class.forName(H+"keyboard.s",false,loader);
            Class<?> drawer=Class.forName(H+"keyboard.selfdraw.o",false,loader);
            HostApi host=bindings.create(loader);
            if (!keyboardBase.isAssignableFrom(drawer) || !drawer.isAssignableFrom(host.keyboardClass())) return;
            Method create=service.getDeclaredMethod("onCreateInputView");
            Method start=service.getDeclaredMethod("onStartInputView",EditorInfo.class,boolean.class);
            Method shown=service.getDeclaredMethod("onWindowShown");
            Method finish=service.getDeclaredMethod("onFinishInputView",boolean.class);
            Method hide=service.getDeclaredMethod("onWindowHidden");
            Method destroy=service.getDeclaredMethod("onDestroy");
            Method layout=drawer.getDeclaredMethod("onLayout",boolean.class,int.class,int.class,int.class,int.class);
            Field inputRoot=service.getDeclaredField("A");
            if (create.getReturnType()!=View.class || !ViewGroup.class.isAssignableFrom(inputRoot.getType())) return;
            inputRoot.setAccessible(true);
            Scene60201 scene=new Scene60201(host,keyboardBase);
            // Resolve hooks first, enable them together. Args containing editor/candidates are never inspected.
            for(Method event:new Method[]{create,start,shown,finish,hide,destroy}){
                hook(event).intercept(chain->{
                    Object result=chain.proceed();
                    if(!installed || Looper.myLooper()!=Looper.getMainLooper())return result;
                    try {
                        Object instance=chain.getThisObject();
                        if(event==finish || event==hide || event==destroy)scene.end(instance,event==destroy);
                        else {
                            Object root=event==create?result:inputRoot.get(instance);
                            scene.open(instance,root instanceof ViewGroup g?g:null);
                        }
                    } catch(ReflectiveOperationException | RuntimeException e){scene.note(Scene60201.State.SERVICE_SKIP);}
                    return result;
                });
            }
            hook(layout).intercept(chain->{
                Object result=chain.proceed();
                if(installed && Looper.myLooper()==Looper.getMainLooper()){
                    Object receiver=chain.getThisObject();
                    if(receiver!=null && receiver.getClass()==host.keyboardClass()){
                        try {scene.laidOut((View)receiver);} catch(RuntimeException ignored){scene.note(Scene60201.State.LAYOUT_SKIP);}
                    }
                }
                return result;
            });
            scene.wide=Wide60201.connect(this,loader,scene);
            installed=true; scene.note(Scene60201.State.REGISTERED);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            Log.i("WeType60201","REGISTRATION_UNAVAILABLE");
        }
    }
}
