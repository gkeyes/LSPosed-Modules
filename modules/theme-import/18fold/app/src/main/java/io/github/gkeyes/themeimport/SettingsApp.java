package io.github.gkeyes.themeimport;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class SettingsApp extends Application {
    XposedService service;
    Runnable refresh;

    @Override public void onCreate() {
        super.onCreate();
        Handler main = new Handler(Looper.getMainLooper());
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override public void onServiceBind(XposedService value) {
                main.post(() -> update(value));
            }
            @Override public void onServiceDied(XposedService value) {
                main.post(() -> { if (service == value) update(null); });
            }
        });
    }

    private void update(XposedService value) {
        service = value;
        if (refresh != null) refresh.run();
    }
}
