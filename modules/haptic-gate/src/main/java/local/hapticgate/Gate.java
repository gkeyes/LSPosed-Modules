package local.hapticgate;
import android.content.*;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import io.github.libxposed.api.XposedModule;

public final class Gate extends XposedModule {
 static final String NORMAL="vibrate_when_ringing", SILENT="vibrate_in_silent", TAG="HapticGate";
 static Boolean enabled(Context c) {
  AudioManager a=c.getSystemService(AudioManager.class); if(a==null)return null;
  String v=Settings.System.getString(c.getContentResolver(),a.getRingerMode()==AudioManager.RINGER_MODE_NORMAL?NORMAL:SILENT);
  return "1".equals(v)?Boolean.TRUE:"0".equals(v)?Boolean.FALSE:null;
 }
 static void watch(Context c, Handler h, Runnable apply) {
  Runnable run=()->{try{apply.run();}catch(RuntimeException e){Log.w(TAG,"Sync skipped",e);}};
  Runnable queue=()->{h.removeCallbacks(run); h.postDelayed(run,250);};
  ContentResolver r=c.getContentResolver(); ContentObserver observer=new ContentObserver(h){public void onChange(boolean self){queue.run();}};
  try {for(String k:new String[]{NORMAL,SILENT}) r.registerContentObserver(Settings.System.getUriFor(k),false,observer);
   c.registerReceiver(new BroadcastReceiver(){public void onReceive(Context x,Intent i){queue.run();}},new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),null,h,Context.RECEIVER_NOT_EXPORTED);
  }catch(RuntimeException e){try{r.unregisterContentObserver(observer);}catch(RuntimeException ignored){}throw e;}
  queue.run();
 }
 private static final String TOUCH=Settings.System.HAPTIC_FEEDBACK_ENABLED, SAVED="local_hapticgate_saved_touch_v2";
 static void sync(Context c){ContentResolver r=c.getContentResolver();Boolean on=enabled(c);String now=Settings.System.getString(r,TOUCH);if(on==null||!("0".equals(now)||"1".equals(now))){Log.w(TAG,"system: unknown switch; skipped");return;}
  String old=Settings.Secure.getString(r,SAVED);boolean pending="0".equals(old)||"1".equals(old);
  if(on&&!pending){Log.i(TAG,"system: master on; no snapshot; touch="+now);return;}
  if(!on&&!pending){if(!Settings.Secure.putString(r,SAVED,now)||!now.equals(Settings.Secure.getString(r,SAVED))){Log.w(TAG,"system: snapshot failed; touch unchanged");return;}}
  String target=on?("1".equals(now)?now:old):"0";
  boolean written=target.equals(now)||Settings.System.putString(r,TOUCH,target);String actual=Settings.System.getString(r,TOUCH);
  Log.i(TAG,"system: master="+on+" touch="+now+" target="+target+" readback="+actual+" ok="+(written&&target.equals(actual)));
  if(on&&written&&target.equals(actual)&&!Settings.Secure.putString(r,SAVED,"none"))Log.w(TAG,"system: snapshot clear failed");
 }
 private static boolean launched;
 @Override public void onSystemServerStarting(SystemServerStartingParam p){synchronized(Gate.class){if(launched)return;launched=true;}
  Log.i(TAG,"system: module loaded in system_server");HandlerThread t=new HandlerThread("HapticGate-init");t.start();Handler h=new Handler(t.getLooper());h.post(new Runnable(){int attempts;
   public void run(){attempts++;try{
    Class<?> props=Class.forName("android.os.SystemProperties"); if(!"1".equals(props.getMethod("get",String.class).invoke(null,"sys.boot_completed")))throw new IllegalStateException("boot pending");
    Class<?> at=Class.forName("android.app.ActivityThread");Object thread=at.getMethod("currentActivityThread").invoke(null);if(thread==null)throw new IllegalStateException("ActivityThread pending");
    Context c=(Context)at.getMethod("getSystemContext").invoke(thread);if(c==null)throw new IllegalStateException("system context pending");
    watch(c,h,()->sync(c));Log.i(TAG,"system: observers registered after "+attempts+" attempt(s)");
   }catch(ReflectiveOperationException|RuntimeException|LinkageError e){if(attempts==1||attempts%10==0)Log.w(TAG,"system: init attempt "+attempts,e);if(attempts<120)h.postDelayed(this,5000);else{Log.e(TAG,"system: init timed out");t.quitSafely();}}
  }});
 }
 @Override public void onPackageReady(PackageReadyParam p){if("com.tencent.wetype".equals(p.getPackageName()))Keyboard.install(this,p);}
}
