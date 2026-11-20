package local.wetype.gridfont;

import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;
import android.view.View;
import java.lang.reflect.Constructor;
import java.util.List;
import io.github.libxposed.api.XposedModule;

public final class Entry extends XposedModule {
    private static final String TARGET = "com.tencent.wetype";
    static final String GROUP = "grid_font";
    static final String KEY = "percent";
    static final int DEFAULT = 125;
    private static final int TARGET_VERSION = 59201;

    static int clamp(int percent) { return Math.max(80, Math.min(180, percent)); }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        try {
            ClassLoader loader = param.getClassLoader();
            Class<?> holder = Class.forName("com.tencent.wetype.plugin.hld.alternativet9.f", false, loader);
            Class<?> callback = Class.forName("wc.l", false, loader);
            Class<?> listener = Class.forName("com.tencent.wetype.plugin.hld.alternative.b", false, loader);
            Constructor<?> ctor = holder.getDeclaredConstructor(View.class, float.class, float.class,
                    float.class, int.class, callback, int.class, listener);
            hook(ctor).intercept(chain -> {
                List<Object> args = chain.getArgs();
                if (!Integer.valueOf(3).equals(args.get(6))) return chain.proceed();
                int percent = 100;
                try {
                    View item = (View) args.get(0);
                    if (item.getContext().getPackageManager().getPackageInfo(TARGET, 0).versionCode == TARGET_VERSION) {
                        SharedPreferences prefs = getRemotePreferences(GROUP);
                        percent = clamp(prefs.getInt(KEY, DEFAULT));
                    }
                } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                    // Fail open: the input method still renders at its original size.
                }
                if (percent == 100) return chain.proceed();
                Object[] changed = args.toArray();
                changed[1] = ((Float) changed[1]) * (percent / 100f);
                return chain.proceed(changed);
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("GridFont", "Unsupported WeType build or framework", e);
        }
    }
}
