package local.wetype.gridfont;

import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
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
            int candidateLabelId = candidateLabelId(loader);
            hook(ctor).intercept(chain -> {
                List<Object> args = chain.getArgs();
                if (!Integer.valueOf(3).equals(args.get(6))) return chain.proceed();
                View item = (View) args.get(0);
                int percent = 100;
                boolean fitCandidates = false;
                try {
                    PackageInfo info = item.getContext().getPackageManager().getPackageInfo(TARGET, 0);
                    if (info.versionCode == TARGET_VERSION) {
                        SharedPreferences prefs = getRemotePreferences(GROUP);
                        percent = clamp(prefs.getInt(KEY, DEFAULT));
                        fitCandidates = candidateLabelId != View.NO_ID
                                && ("4.0.1".equals(info.versionName) || "4.0.1.59201".equals(info.versionName));
                    }
                } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                    // Fail open: the input method still renders at its original size.
                }
                float preferredPx = ((Float) args.get(1)) * (percent / 100f);
                Object result;
                if (percent == 100) {
                    result = chain.proceed();
                } else {
                    Object[] changed = args.toArray();
                    changed[1] = preferredPx;
                    result = chain.proceed(changed);
                }
                if (fitCandidates && Float.isFinite(preferredPx) && preferredPx > 0f) {
                    View view = item.findViewById(candidateLabelId);
                    if (view instanceof TextView label && label.getParent() instanceof ViewGroup content
                            && content.getParent() == item) {
                        new CandidateFit(item, label, content, preferredPx);
                    }
                }
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("GridFont", "Unsupported WeType build or framework", e);
        }
    }

    private static int candidateLabelId(ClassLoader loader) {
        try {
            Class<?> ids = Class.forName("com.tencent.protocol.plugin.hld.s", false, loader);
            return ids.getDeclaredField("s6_grid_key_text").getInt(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return View.NO_ID;
        }
    }
}
