# Fold 4 · 主题本地导入与混搭

原分支：`fold4`，模块包名 `io.github.gkeyes.themeimport.fold4`，libxposed API 102，无桌面 Activity。基于 com.android.thememanager 80.4.5.0 (80450) 静态分析。样本 SHA-256: `09ea779e58c62116c0acb36413a1b03445827c992b2d9b7871bf90837f429984`。不分发或修改原厂 APK。

- 导入：LocalThemeFragment.cdj(List) → k4jz()；布局 0x7f0e01c7，按钮 0x7f0b0460；沿用原生点击、选择文件与导入流程。
- 混搭：AccountFragment.rf() → zma(int)，混搭是 4，视图 id/mix 0x7f0b05c8。其他菜单项和主题授权保持原样。
- 请勿与原独立模块或者 HyperCeiler 的同类 Hook 同时启用。在 LSPosed 中仅勾选「主题壁纸」，重启该应用。在「我的」查看混搭；在本地主题列表查看导入按钮，刷新后不应重复。
- 源码与编译产物的静态检查不能代替 Fold 4 实机验证。针对该样本的混淆名称与资源 ID 不保证适用于其他版本。

## 正式签名

Fold 4 使用独立包名，正式版沿用 18 Fold 主题模块的发布证书。证书 SHA-256 见[固定指纹](../18fold/SIGNING-CERT-SHA256.txt)。先运行 `gradle :app:lintRelease :app:assembleRelease`。设置 `BUILD_TOOLS` 为 Android Build Tools 35.0.0 目录，通过环境变量提供 `THEME_STORE_PASSWORD`，再执行：

```sh
bash scripts/sign-release.sh app/build/outputs/apk/release/app-release-unsigned.apk /private/themeimport-release.p12 dist
```

脚本校验包名、LSPosed 元数据、ZIP 对齐及签名，输出正式 APK、文件摘要和证书指纹。若已安装旧 CI 的 Debug 包，首次切换需要卸载旧模块并在 LSPosed 中重新启用；之后相同包名和正式签名支持覆盖升级。
