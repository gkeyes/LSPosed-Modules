package local.ticktick.localpro;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * 滴答清单 cn.ticktick.task 本地 Pro 解锁（libxposed API 102）。
 *
 * 关键约束（详见 README）：
 *  1. 不让 isPro() 恒 true —— 官方用 new User() 空对象探测，恒 true 会被判盗版
 *  2. 不 hook getProType()/isActiveTeamUser()/SignUserInfo.isPro()
 *  3. 官方 APK 不改签名；hc.a.c() 仍保险性地置 null
 */
public final class Entry extends XposedModule {

    private static final String TAG = "TickTickLocalPro";
    private static final String TARGET = "cn.ticktick.task";

    private static final String USER = "com.ticktick.task.data.User";
    private static final String SUB_INFO = "com.ticktick.task.network.sync.payment.model.SubscriptionInfo";
    private static final String SUB_CANCEL = "com.ticktick.task.network.sync.payment.model.CancelSubscriptionInfo";
    private static final String ACTIVITY_UTILS = "com.ticktick.task.utils.ActivityUtils";

    private final AtomicBoolean installed = new AtomicBoolean();
    private final List<HookHandle> handles = new ArrayList<>();

    // isPro 热路径上复用的反射句柄（避免每次调用都查找）
    private Method refGetProType;
    private Method refIsActiveTeamUser;
    private Method refIsLocalMode;

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        if (!installed.compareAndSet(false, true)) return;
        ClassLoader cl = param.getClassLoader();
        try {
            install(cl);
            Log.i(TAG, "hooks installed: " + handles.size());
        } catch (Throwable t) {
            Log.e(TAG, "install failed", t);
        }
    }

    private void install(ClassLoader cl) {

        // ===== 1. Pro 判定层 =====
        hookIsPro(cl);
        hookConst(cl, USER, "getProTypeForFake", 1);
        hookConst(cl, USER, "getProEndTime", 4102444800000L); // 2099-12-31
        hookConst(cl, USER, "getTeamPro", Boolean.TRUE);
        hookConst(cl, USER, "isNeedSubscribe", Boolean.FALSE);
        hookConst(cl, USER, "isDuplicateSubscribeError", Boolean.FALSE);
        hookConst(cl, USER, "isSubscriptionRenewalFailed", Boolean.FALSE);

        // ===== 2. 订阅模型层 =====
        hookConst(cl, SUB_INFO, "getIsPro", Boolean.TRUE);
        hookConst(cl, SUB_INFO, "isNeedSubscribe", Boolean.FALSE);
        hookConst(cl, SUB_CANCEL, "isPro", Boolean.TRUE);

        // ===== 3. 付费墙 / 门禁 / 黑名单 =====
        hookConst(cl, "com.ticktick.task.manager.AccountLimitManager",
                "handleCalendarSubscribeLimit", Boolean.FALSE);
        // canSync 是 private final；置 false 避免服务端拒绝日历订阅同步抛异常→强制登出
        hookConst(cl, "com.ticktick.task.manager.CalendarSubscribeSyncManager",
                "canSync", Boolean.FALSE);
        hookConst(cl, "com.ticktick.task.helper.pro.PayCheckHelper",
                "getInProBlackList", Boolean.FALSE);
        hookConst(cl, "com.ticktick.task.helper.pro.PayCheckHelper$Companion",
                "getInBlackList", Boolean.FALSE);
        hookAll(cl, ACTIVITY_UTILS, "gotoProFeatureActivity", null);

        // ===== 4. 反盗版 / 登录态 =====
        // 4.1 切断签名证书 MD5 上报（hc.a = ParsePackage.java）
        hookAll(cl, "hc.a", "c", null);
        // 4.2 不再因 api/v2/user/status 返回空 token 而主动登出
        hookAll(cl, ACTIVITY_UTILS, "handleAccountTokenExpired", null);
        // 4.3 不再弹 TokenTimeoutPopupActivity
        hookAll(cl, "d9.a", "f", null);
    }

    /** isPro(): 复刻官方逻辑 + 真实账号兜底，绝不对空对象返回 true */
    private void hookIsPro(ClassLoader cl) {
        try {
            Class<?> user = Class.forName(USER, false, cl);
            refGetProType = user.getMethod("getProType");
            refIsActiveTeamUser = user.getMethod("isActiveTeamUser");
            refIsLocalMode = user.getMethod("isLocalMode");

            Method isPro = user.getDeclaredMethod("isPro");
            handles.add(hook(isPro)
                    .setId("ticktick.isPro")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Boolean result = null;
                        try {
                            Object self = chain.getThisObject();
                            int proType = ((Number) refGetProType.invoke(self)).intValue();
                            boolean team = Boolean.TRUE.equals(refIsActiveTeamUser.invoke(self));
                            boolean local = Boolean.TRUE.equals(refIsLocalMode.invoke(self));
                            result = proType == 1 || team || !local;
                        } catch (Throwable t) {
                            Log.w(TAG, "isPro compute failed, fallback to original", t);
                        }
                        return result != null ? result : chain.proceed();
                    }));
        } catch (Throwable t) {
            Log.w(TAG, "miss " + USER + "#isPro", t);
        }
    }

    /** 无参方法改为返回常量 */
    private void hookConst(ClassLoader cl, String cls, String method, Object value) {
        try {
            Class<?> c = Class.forName(cls, false, cl);
            Method m = c.getDeclaredMethod(method);
            m.setAccessible(true);
            handles.add(hook(m)
                    .setId("ticktick." + method)
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> value));
        } catch (Throwable t) {
            Log.w(TAG, "miss " + cls + "#" + method, t);
        }
    }

    /** 按方法名 hook 全部重载（gotoProFeatureActivity / hc.a.c / handleAccountTokenExpired / d9.a.f） */
    private void hookAll(ClassLoader cl, String cls, String method, Object value) {
        try {
            Class<?> c = Class.forName(cls, false, cl);
            int hit = 0;
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(method)) continue;
                m.setAccessible(true);
                handles.add(hook(m)
                        .setId("ticktick.all." + method)
                        .setExceptionMode(ExceptionMode.PROTECTIVE)
                        .intercept(chain -> value));
                hit++;
            }
            if (hit == 0) Log.w(TAG, "no overload " + cls + "#" + method);
        } catch (Throwable t) {
            Log.w(TAG, "miss(all) " + cls + "#" + method, t);
        }
    }
}
