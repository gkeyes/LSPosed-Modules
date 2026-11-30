# 滴答清单 Local Pro 1.0（1）发布核验

发布标签 [`ticktick-local-pro-1-1.0-api102`](https://github.com/gkeyes/LSPosed-Modules/releases/tag/ticktick-local-pro-1-1.0-api102)，对应提交 `7cc89065`，构建运行 [actions/runs/46359447911](https://github.com/gkeyes/LSPosed-Modules/actions/runs/46359447911)。本模块此前只有 Debug 编译记录，本次是首个正式包，使用新建的固定签名证书（与此前发布过的模块无关）。

| 项目 | 值 |
| --- | --- |
| 包名 | `local.ticktick.localpro` |
| 版本 | 1.0（1） |
| 目标应用 | `cn.ticktick.task` 8.2.4.0（8240） |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37 |
| APK | `ticktick-local-pro-1.0.apk`（652,768 字节） |
| APK SHA-256 | `dc248e56d9560f602f623ad57df2ac41a295fcbe049ae6649f2a4ac44b423d57` |
| 签名证书 SHA-256 | `985c602cb7f979731f39015b1c13106f82b9876ce720ed6cd9b5bb72f4f2a8a2` |
| 签名方案 | v1（`META-INF/RELEASE.SF` / `.RSA`）+ v2 + v3，单一证书 |
| LSPosed 元数据 | `minApiVersion=102`、`targetApiVersion=102`、`staticScope=true`；初始化 `local.ticktick.localpro.Entry`；作用域 `cn.ticktick.task` |

## 构建与校验

CI 用 `assembleRelease` 产出 unsigned APK，固定证书签名后逐项校验：包名、versionCode / versionName、`debuggable=false`、`module.prop` 与 APK 版本一致、LSPosed 元数据、DEX 中存在入口类、16 KB 页对齐、签名证书指纹与仓库变量 `TICKTICK_RELEASE_CERT_SHA256` 一致。附件内 `SHA256SUMS.txt` 与 `SIGNING-CERT-SHA256.txt` 可用于下载后复核；上表的 APK 哈希与证书指纹是下载后本地复算的结果。

## 静态审阅要点

- `isPro()` 不写成恒 `true`：按 `proType == 1 || isActiveTeamUser() || !isLocalMode()` 计算，`new User()` 空对象（本地模式）返回 false，避开官方空对象探测。
- 不 hook `getProType()`、`isActiveTeamUser()`、`SignUserInfo.isPro()` 这三个反盗版探测输入；`getProTypeForFake()` 固定为 1，避免 `_db` 后缀。
- 不修改滴答清单官方 APK 与签名；仅把 `hc.a.c()`（证书 MD5 上报）置空作保险。
- 抑制令牌过期登出路径（`handleAccountTokenExpired`、`d9.a.f`）与付费墙入口（`gotoProFeatureActivity`）。

## 未验证与边界

- 未做真机与账号回归，模块与客户端版本的匹配依赖静态分析。
- 服务端仍是权威：日历订阅等接口按账号真实等级校验，本地补丁放行不了；账号若被服务端判定异常，任何本地手段均无效。
- 客户端可能显示与服务端账号权限不一致的状态。
