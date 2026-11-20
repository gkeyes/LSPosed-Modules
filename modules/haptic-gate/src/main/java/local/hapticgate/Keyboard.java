package local.hapticgate;
import android.app.*;
import android.content.SharedPreferences;
import android.os.*;
import android.util.Log;
import io.github.libxposed.api.XposedModuleInterface;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicBoolean;
final class Keyboard {
 static final String PKG="com.tencent.wetype", KEY="isEnableKeyVibrate"; static final AtomicBoolean started=new AtomicBoolean();
 static void install(Gate gate,XposedModuleInterface.PackageReadyParam p){
  // One writer: the IME service process. Avoid competing snapshots across processes.
  if(!PKG.equals(p.getPackageName())||!(PKG+":hld").equals(Application.getProcessName()))return;
  try{gate.hook(Instrumentation.class.getDeclaredMethod("callApplicationOnCreate",Application.class)).intercept(c->{Object result=c.proceed();Application a=(Application)c.getArgs().get(0);if(PKG.equals(a.getPackageName())&&started.compareAndSet(false,true)){Handler h=new Handler(Looper.getMainLooper());h.post(()->start(a,h));}return result;});}catch(ReflectiveOperationException|RuntimeException|LinkageError e){Log.w("HapticGate","WeType startup hook unavailable",e);}
 }
 static void start(Application a, Handler h){try{ClassLoader l=a.getClassLoader();Class<?> m=l.loadClass(PKG+".plugin.hld.reactnative.model.KeystrokeEffectInfo"), j=l.loadClass("com.facebook.react.bridge.JavaOnlyMap"), r=l.loadClass("com.facebook.react.bridge.ReadableMap");Constructor<?> snap=m.getConstructor(), vals=m.getConstructor(boolean.class,int.class,boolean.class,int.class,boolean.class), map=j.getConstructor();Method get=m.getMethod(KEY), put=j.getMethod("putBoolean",String.class,boolean.class), apply=m.getMethod("setItemInfo",r);if(!r.isAssignableFrom(j)||get.getReturnType()!=boolean.class||apply.getReturnType()!=void.class||!Boolean.TRUE.equals(get.invoke(vals.newInstance(false,0,true,0,false)))||!Boolean.FALSE.equals(get.invoke(vals.newInstance(false,0,false,0,false))))throw new NoSuchMethodException("WeType vibration contract changed");
 SharedPreferences saved=a.getSharedPreferences("local.hapticgate.saved.v1",0);
 Gate.watch(a,h,()->{try{Boolean on=Gate.enabled(a);if(on==null)return;boolean current=(Boolean)get.invoke(snap.newInstance()); boolean target;
 if(!on){if(!saved.contains(KEY)&&!saved.edit().putBoolean(KEY,current).commit())return;target=false;}else{if(!saved.contains(KEY))return;target=current||saved.getBoolean(KEY,false);}
 if(target!=current){Object mask=map.newInstance();put.invoke(mask,KEY,target);apply.invoke(vals.newInstance(false,0,target,0,false),mask);if(!Boolean.valueOf(target).equals(get.invoke(snap.newInstance()))){Log.w("HapticGate","WeType readback mismatch");return;}}
 if(on)saved.edit().remove(KEY).commit();
 }catch(ReflectiveOperationException|RuntimeException|LinkageError e){Log.w("HapticGate","WeType sync skipped",e);}});}catch(ReflectiveOperationException|RuntimeException|LinkageError e){Log.w("HapticGate","WeType unsupported",e);}}
}
