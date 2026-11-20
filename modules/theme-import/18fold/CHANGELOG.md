# 0.13.0-api102

- 18 Fold 首个正式签名发布，包名保持 `io.github.gkeyes.themeimport`。后续 Release 使用同一签名证书，支持覆盖升级。
- 九个目录功能默认开启；保留 LSPosed 模块设置中的独立开关和已保存的选择。
- 保留原生本地 MTZ 导入、混搭入口、布局与添加校验。智能助理的推荐和功能分类分别控制；分类可能只返回时钟、天气组，内容由服务端提供。
- 旧 Debug 测试包与本次签名不同；首次更换只卸载本模块后再装，重新启用 LSPosed 作用域。不要卸载或清数据目标应用。
- 本版只发布 18 Fold `main`；不改 `fold4` 或 HyperCeiler。

# 0.5.0-api102

- Preserve the existing ImportHook implementation from 0.4.0 unchanged.
- Add a separate modern API 102 entry, MixHook, restoring only function 6 (mix) in the native fold-device account menu. Reuse the original preference and click handling; no extra shortcuts or newly built theme UI.
- Remove MainActivity.java and all application activity/launcher declarations. No desktop icon or module settings screen. Manage through LSPosed.
- No version/signature allowlist; method/field names remain a structural profile derived from Theme Manager 80.9.4.0, not universal compatibility.
- Scope only com.android.thememanager. Restart Themes after installing/enabling. Open the theme app's own My/Account page to find 混搭. Import remains on the native local-theme list; the removed module launcher no longer opens that page for you.
- No unlock of other hidden menu entries, theme licensing, component validation, boot-animation eligibility or AOD eligibility.
- CI checks both modern module entries, absence of launcher/activities and MainActivity DEX code, lint and APK signature. Passing CI is not a successful device test.
- Debug signing keys are ephemeral: updating over an older build may fail with a signature conflict. Only uninstall the old standalone module if necessary, never the theme app. Re-enable scope afterwards. Avoid enabling duplicate HyperCeiler import restoration simultaneously.

Historical README instructions mentioning a launcher or a fixed version whitelist describe earlier releases; use this changelog for 0.5.0.
