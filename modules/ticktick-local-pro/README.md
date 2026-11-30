# TickTick Local Pro

滴答清单 `cn.ticktick.task` 的本地 Pro 解锁模块（libxposed API 102）。

- 目标：`cn.ticktick.task` **8.2.4.0 (8240)**
- 作用：让客户端按 Pro 分支运行（UI 门禁、本地限额、主题/音效/自习室/打印分享等）
- 原理：Pro 判定集中在 `com.ticktick.task.data.User#isPro()`，改这一处即可覆盖 150+ 调用点
- 详细逆向：见 [`docs/REVERSE-ENGINEERING.md`](docs/REVERSE-ENGINEERING.md)
- 正式版：[滴答清单 Local Pro 1.0（1）](https://github.com/gkeyes/LSPosed-Modules/releases/tag/ticktick-local-pro-1-1.0-api102)，固定证书签名（[发布核验](../../docs/release-audit-ticktick-local-pro-1.0.md)）

构建状态：1.0（1）正式包已由 CI 发布并验签（Gradle 9.9.3 / AGP 9.2.1 / JDK 21）。
Debug 流水线继续提供测试包。真机行为尚未验证。

## 构建

```
.github/workflows/ticktick-local-pro.yml  →  JDK21 + android-37 SDK + Gradle(current)
        ↓
modules/ticktick-local-pro  →  gradle assembleDebug  →  artifact: ticktick-local-pro

.github/workflows/ticktick-release.yml  →  assembleRelease（unsigned）
        ↓
固定证书签名 + 逐项校验  →  GitHub Release: ticktick-local-pro-<code>-<version>-api102
```

构建结果会回写到根目录 `ticktick-build-status.json`，同时把结论写进 commit message（便于无 UI 环境自检）。

**两个坑（已踩过）：**
1. `AndroidManifest.xml` **不能写 `<uses-sdk>`** —— AGP 9 会在 `processDebugMainManifest` 阶段报错；
   minSdk/targetSdk 只在 `build.gradle` 的 `defaultConfig` 里给。
2. CI 里抓 gradle 退出码要 `set -o pipefail`，否则 `gradle … | tee log` 会把失败吞成 success。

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
int proType = (int) refGetProType.invoke(self);
boolean team  = Boolean.TRUE.equals(refIsActiveTeamUser.invoke(self));
boolean local = Boolean.TRUE.equals(refIsLocalMode.invoke(self));
return proType == 1 || team || !local;     // 空对象(accountType=4) → false
```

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

## 待办

- [x] `settings.gradle` / `gradle.properties`
- [x] CI workflow（`.github/workflows/ticktick-local-pro.yml`）+ 构建状态回写
- [x] 编译验证（compileDebugJavaWithJavac 通过）
- [x] 固定签名正式包发布（`ticktick-local-pro-1-1.0-api102`）
- [ ] 真机验证：不掉登录 / 任务能同步 / Pro 项可用
