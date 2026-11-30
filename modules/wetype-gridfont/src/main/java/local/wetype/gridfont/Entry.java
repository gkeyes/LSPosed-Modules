package local.wetype.gridfont;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;
import io.github.libxposed.api.XposedModule;

public final class Entry extends XposedModule {
    private static final String TARGET = "com.tencent.wetype";

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        ClassLoader loader = param.getClassLoader();
        for (HostProfile profile : HostProfile.values()) {
            NumberPad pad;
            TopCandidates candidates;
            try {
                // Resolve both sets of bindings before registering any hooks. Layout changes
                // are additionally gated by exact package version when a View context exists.
                pad = new NumberPad(this, loader, profile);
                candidates = new TopCandidates(loader, profile.candidates);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                continue;
            }
            try {
                candidates.install(this, NumberPad::isActive);
                pad.installHooks();
                Log.i("WeTypeSplit", "Resolved split keyboard bindings for " + profile.versionCode);
            } catch (RuntimeException | LinkageError e) {
                Log.w("WeTypeSplit", "Unable to enable the split keyboard layout", e);
            }
            return;
        }
        Log.i("WeTypeSplit", "No compatible split keyboard bindings; keeping native layout");
    }

    static boolean supportsVersion(Context context, HostProfile profile) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(TARGET, 0);
            return profile.matches(info.versionCode, info.versionName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }
}
