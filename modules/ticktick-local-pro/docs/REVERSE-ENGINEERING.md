# 滴答清单 8.2.4.0 逆向笔记：订阅体系与反盗版

> 目标 `cn.ticktick.task` 8.2.4.0 (8240)，minSdk 26 / targetSdk 37，官方 **V2-only 签名**
> sha256 `80efccbbbc822a799ff7e787b889d02f3376cc4b829875eaa237adf19e578196`

## 1. 两套「订阅」

| 机制 | 说明 | 核心类 |
|---|---|---|
| 日历订阅 | CalDAV/Exchange/iCloud/iCal URL/Google 日历接入 | `CalendarSubscribeSyncManager`、`CalendarSubscribeProfile` |
| 高级订阅(Pro) | 月/年会员 | `PayCheckHelper`、`SubscribeInfoView`、`SubscriptionSpecification` |

日历订阅是 Pro 专属（功能码 430 → `AccountLimitManager.handleCalendarSubscribeLimit()`）。

## 2. Pro 判定链

```java
// com.ticktick.task.data.User
public boolean isPro() { return proType == 1 || isActiveTeamUser(); }
```

服务端下发落点：

```java
// TickTickAccountManager.saveUserStatus(String userId, SignUserInfo info)
user.setActiveTeamUser(info.isActiveTeamUser());
boolean pro = info.isPro();
if (user.isActiveTeamUser()) pro = true;   // 团队用户 → proType = 2
user.setProType(pro ? 1 : 0);
```

`isPro()` 的调用点 150+ 处，含 `FragmentActivity` / `AppCompatActivity` 的 `onCreate/onStart/onResume`
（统一 UI 分流），因此改这一处即可覆盖绝大多数功能。

## 3. 本地限额也是 Pro 分档

```java
// com.ticktick.task.helper.LimitHelper
getLimits(boolean pro, boolean team) → getLimitsPro() / getLimitsFree() / getLimitsTeam()
```

三套限额表本地都有（`LimitsConfig.getFree()/getPro()` 一次下发后落盘），
isPro 变 true 后附件大小/任务数等额度自动切 Pro 档。

## 4. 五层反盗版

### 4.1 空对象探测

```java
// com.ticktick.task.LogCollector.isPiracyUser()  与  od.e.h()  逻辑相同
User r0 = new User();                        // accountType=4(LOCAL_MODE), proType=0
if (r0.isPro()) return true;                 // (A)
if (r0.getProType() != 0) return true;       // (B)
if (new SignUserInfo().isPro()) return true; // (C)
User r1 = d1.a();
if (r1.isLocalMode()) return r1.isPro();
if (!r1.isPro()) return false;
if (r1.getProTypeForFake() != 0) return false;  // (D)
return true;
```

`new User()` 的 `accountType == 4`（`Constants$AccountType.ACCOUNT_TYPE_LOCAL_MODE`）
是官方自带的「空对象/本地模式」判据，可用来安全区分真实账号。

### 4.2 `_db` 盗版后缀

```java
// TickTickUtils.piracyUserSuffix()
if (u.isLocalMode()) return u.isPro() ? "_db" : "";
if (!u.isPro()) return "";
if (u.getProTypeForFake() != 0) return "";
return "_db";
```

后缀拼进 `deviceInfo`（`getAppInfo() + suffix`）随请求上报 ⇒ `getProTypeForFake()` 必须为 1。

### 4.3 签名证书 MD5 上报

```java
// hc.a （source: ParsePackage.java）
public static String c(TickTickApplicationBase app) {
    String apk = app.getApplicationInfo().publicSourceDir;
    Certificate cert = b(apk);            // JarFile 遍历 META-INF/ 读证书
    if (cert == null) return null;
    return a(hex(cert.getEncoded()));     // MD5(证书DER的hex字符串)
}
```

调用点：`fakeapk.VerifyJob.onRun()`、`v.SyncJob.onRun()`：

```java
String id = hc.a.c(app);
if (id == null || id.isEmpty()) return;   // 官方 V2-only APK 走这里，从不上报
api.G({"id": id}) / api.P({"id": id})
```

**结论**：官方 APK 无 `META-INF/*.RSA` → `b()` 返回 null → 从不上报；
重签名（尤其 V1）会生成 `META-INF/ANDROID.RSA` → 暴露证书 MD5 → 判盗版。

### 4.4 强制登出

资源 `account_token_time_out` = 「你的账户授权已过期，请重新登录。」

```
GET api/v2/user/status → SignUserInfo(token 为空)
  → d9.c$a.onPostExecute (TokenRefreshHelper)
    → ActivityUtils.handleAccountTokenExpired(activity)
      → signOutAndStartLoginActivity()   ← 客户端主动登出
      → Toast(account_token_time_out)
```

另有 `d9.a.f(User)` 直接弹 `TokenTimeoutPopupActivity`。

关键：`saveRefreshTokenResult()` 仅在 token 非空时调用、`updateToken()` 零调用
⇒ 空 token 不会覆盖本地 token，客户端却自毁会话 ⇒ 置空这两个方法即可保住登录态。

### 4.5 付费墙

`ActivityUtils.gotoProFeatureActivity` 三个重载 → 最终 `startActivity(ProFeaturesActivity)`。

## 5. 关键 API 端点

```
GET  api/v2/user/status                    ← 续期/token 刷新（返回 SignUserInfo）
GET  api/v2/subscribe/info
GET  /api/v2/subscribe/list
GET  api/v2/subscribe/subscribe_spec?platform=alipay
POST api/v2/calendar/subscribe              ← 日历订阅（服务端校验 Pro）
DEL  api/v2/calendar/unsubscribe/{id}
GET  /api/v2/payment/isBlacklist
POST /api/v1/payment/cancel/{type}
```

Retrofit 注解混淆对照：`lm/f`=GET、`lm/o`=POST、`lm/p`=PATCH、`lm/b`=DELETE。

## 6. 换版本重定位

```
1. 反盗版: smali 搜 "dao_ban_yong_hu" | "jia_yong_hu" | "jia_yonghu_tongji" | "daoban"
2. 证书上报: 搜 "META-INF/" → 找 JarFile + Certificate.getEncoded
3. 强制登出: 资源表搜 "授权已过期" → 资源名 → 搜该资源 id 引用
4. Pro 判定: dex_names 搜 "isPro" / "getProTypeForFake" / "proType"
5. 付费墙: 搜 "gotoProFeatureActivity" / "handleCalendarSubscribeLimit"
6. 接口: 搜 "api/v2/..."
```

## 7. 边界

1. 服务端权威：`api/v2/calendar/subscribe` 等按账号真实等级校验，本地放行不了
2. 多端同步的 Pro 专属数据拿不到
3. 账号若已被服务端标记盗版并吊销 token，本地无解
