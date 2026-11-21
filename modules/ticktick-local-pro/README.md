# TickTick Local Pro

滴答清单 `cn.ticktick.task` 的本地 Pro 解锁模块（libxposed API 102）。

- 目标：`cn.ticktick.task` **8.2.4.0 (8240)**
- 作用：让客户端按 Pro 分支运行（UI 门禁、本地限额、主题/音效/自习室/打印分享等）
- 原理：Pro 判定集中在 `com.ticktick.task.data.User#isPro()`，改这一处即可覆盖 150+ 调用点
- 详细逆向：见 [`docs/REVERSE-ENGINEERING.md`](docs/REVERSE-ENGINEERING.md)

## ⚠️ 三个必须遵守的约束

### 1. 不能把 `isPro()` 写成恒 `true`
官方有反盗版检测（`LogCollector.isPiracyUser()` / `od.e.h()`），会用 **空对象**探测：

```java
User r0 = new User();                        // 无参构造: accountType=4(LOCAL_MODE), proType=0
if (r0.isPro()) return true;                 // (A)
if (r0.getProType() != 0) return true;       // (B)
if (new SignUserInfo().isPro()) return true; // (C)
```

恒 `true` 会命中 (A)(B)(C) → 客户端给账号打 `_db` 标记并上报 → 服务端判定盗版 → **频繁踢登录**。

正确写法（复刻官方逻辑 + 真实账号兜底）：

```java
int proType = (int) invoke(self, "getProType");
boolean team  = (boolean) invoke(self, "isActiveTeamUser");
boolean local = (boolean) invoke(self, "isLocalMode");
return proType == 1 || team || !local;
```

`new User()` 的 `accountType == 4` → `isLocalMode()==true` → 返回 false，不会命中。

### 2. 不能 hook `getProType()` / `isActiveTeamUser()` / `SignUserInfo.isPro()`
这三个是反盗版探测的输入，改了就命中 (B)(C)。必须保持官方原样。

### 3. 保持官方 APK 签名（本模块方案天然满足）
官方 APK 是 **V2-only 签名**，`META-INF/` 里没有 `*.RSA`，所以 `hc.a.c()`（源码名 `ParsePackage.java`）
读不到证书、返回 null、**从不上报签名**。一旦对官方包重签名（尤其带 V1），APK 里会多出
`META-INF/ANDROID.RSA`，`c()` 就会算出你的证书 MD5 并在 `VerifyJob`/`SyncJob` 里上报 → 被判盗版。
模块方案不改 APK，天然安全；代码里仍把 `hc.a.c()` hook 成 `null` 作保险。

## Hook 清单（20 处）

| 分组 | 类 | 方法 | 结果 |
|---|---|---|---|
| Pro 判定 | `data.User` | `isPro()` | 自定义逻辑（见上） |
| | `data.User` | `getProTypeForFake()` | `1` |
| | `data.User` | `getProEndTime()` | `4102444800000L` |
| | `data.User` | `getTeamPro()` | `true` |
| | `data.User` | `isNeedSubscribe()` | `false` |
| | `data.User` | `isDuplicateSubscribeError()` | `false` |
| | `data.User` | `isSubscriptionRenewalFailed()` | `false` |
| 订阅模型 | `...payment.model.SubscriptionInfo` | `getIsPro()` | `true` |
| | `...payment.model.SubscriptionInfo` | `isNeedSubscribe()` | `false` |
| | `...payment.model.CancelSubscriptionInfo` | `isPro()` | `true` |
| 付费墙/门禁 | `manager.AccountLimitManager` | `handleCalendarSubscribeLimit()` | `false` |
| | `manager.CalendarSubscribeSyncManager` | `canSync()` | `false` |
| | `helper.pro.PayCheckHelper` | `getInProBlackList()` | `false` |
| | `helper.pro.PayCheckHelper$Companion` | `getInBlackList()` | `false` |
| | `utils.ActivityUtils` | `gotoProFeatureActivity`（全部重载） | 置空 |
| 反盗版/登录态 | `hc.a` | `c(TickTickApplicationBase)` | `null` |
| | `utils.ActivityUtils` | `handleAccountTokenExpired(Activity)` | 置空 |
| | `d9.a` | `f(User)` | 置空 |

## 已知边界

- **服务端仍是权威**：`api/v2/calendar/subscribe` 等接口按账号真实等级校验，本地补丁放行不了；
  多端同步的 Pro 专属数据拿不到。
- 若服务端已把**账号**标为盗版并吊销 token，任何本地手段均无效。
- 混淆名（`hc.a` / `d9.a`）随版本变化，升级需重新定位，见文档第八节。

## 待补齐

- [ ] `settings.gradle` / `gradle.properties` 未随本提交提供（按 haptic-gate 的既有约定补齐）
- [ ] CI workflow（`.github/workflows/ticktick-local-pro.yml`）未创建
- [ ] 未在真机验证（构建后需实测：不掉登录 / 任务能同步 / Pro 项可用）
