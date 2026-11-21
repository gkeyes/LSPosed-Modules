package local.wetype.gridfont;

import android.content.Context;
import android.content.pm.PackageInfo;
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
    private volatile boolean topNumberPad;

    static int clamp(int percent) { return Math.max(80, Math.min(180, percent)); }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        ClassLoader loader = param.getClassLoader();
        try {
            Class<?> holder = Class.forName("com.tencent.wetype.plugin.hld.alternativet9.f", false, loader);
            Class<?> callback = Class.forName("wc.l", false, loader);
            Class<?> listener = Class.forName("com.tencent.wetype.plugin.hld.alternative.b", false, loader);
            Constructor<?> ctor = holder.getDeclaredConstructor(View.class, float.class, float.class,
                    float.class, int.class, callback, int.class, listener);
            hook(ctor).intercept(chain -> {
                List<Object> args = chain.getArgs();
                if (!Integer.valueOf(3).equals(args.get(6))) return chain.proceed();
                View item = (View) args.get(0);
                if (!supportsWidths(item.getContext())) return chain.proceed();
                int percent = preferredPercent();
                if (percent == 100) return chain.proceed();
                Object[] changed = args.toArray();
                changed[1] = ((Float) changed[1]) * (percent / 100f);
                return chain.proceed(changed);
            });
            CandidateWidths.install(this, loader, holder, listener);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("GridFont", "Unsupported WeType build or framework", e);
        }
        try {
            topNumberPad = getRemotePreferences(GROUP).getBoolean("top_number_pad", false);
            if (!topNumberPad) return;
            TopCandidates.install(this, loader, () -> topNumberPadEnabled() && NumberPad.isActive());
            NumberPad.install(this, loader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            topNumberPad = false;
            Log.w("GridFont", "Unable to enable the split keyboard layout", e);
        }
    }

    boolean topNumberPadEnabled() {
        return topNumberPad;
    }

    int preferredPercent() {
        try {
            return clamp(getRemotePreferences(GROUP).getInt(KEY, DEFAULT));
        } catch (RuntimeException e) {
            return 100;
        }
    }

    static boolean supportsWidths(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(TARGET, 0);
            return info.versionCode == TARGET_VERSION
                    && ("4.0.1".equals(info.versionName) || "4.0.1.59201".equals(info.versionName));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }
}
