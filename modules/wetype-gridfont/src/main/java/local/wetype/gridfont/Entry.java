package local.wetype.gridfont;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;
import io.github.libxposed.api.XposedModule;

public final class Entry extends XposedModule {
    private static final String TARGET = "com.tencent.wetype";
    private static final int TARGET_VERSION = 59201;

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        ClassLoader loader = param.getClassLoader();
        try {
            TopCandidates.install(this, loader, NumberPad::isActive);
            NumberPad.install(this, loader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("WeTypeSplit", "Unable to enable the split keyboard layout", e);
        }
    }

    static boolean supportsVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(TARGET, 0);
            return info.versionCode == TARGET_VERSION
                    && ("4.0.1".equals(info.versionName) || "4.0.1.59201".equals(info.versionName));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }
}
