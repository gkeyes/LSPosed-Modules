# 主题导入与混搭恢复 · 18 Fold

独立 LSPosed 模块，包名 `io.github.gkeyes.themeimport`，只使用现代 libxposed API 102。不修改系统应用 APK，不伪装系统机型，不绕过购买、授权、尺寸或添加校验。

## 功能

- 恢复主题壁纸原生的本地 MTZ 导入和「混搭」入口，沿用原应用逻辑。
- 主题壁纸：可分别切换已适配的商店请求、主题首页、综合推荐、壁纸首页、视频壁纸首页和主题详情小组件列表。
- 智能助理：可分别切换桌面小组件推荐目录、推荐请求的手机类型和功能分类目录。推荐的手机类型需要同时开启推荐目录。分类内容由服务端决定；18 Fold 实测的手机分类仅返回时钟、天气所在的一组卡片，不保证内容比原目录多。
- 从 `0.13.0-api102` 起，新装默认开启全部九个目录开关；已有明确保存的关闭项不会被覆盖。

## 安装与使用

1. Android 14+、root，以及支持 **libxposed API 102** 的 LSPosed 或同类框架。仅支持旧 API 82 的构建不适用。
2. 在 [LSPosed 公共模块仓库 Releases](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport/releases) 下载正式 APK。首次从以前的临时 Debug 签名迁移时，只卸载旧的本模块，再装正式包及重新勾选作用域；不要卸载或清除主题壁纸、智能助理。后续同一正式签名的版本可覆盖升级。
3. 在 LSPosed 启用模块，分别勾选「主题壁纸」(`com.android.thememanager`) 和需要时的「智能助理」(`com.miui.personalassistant`)，重启相关应用进程。没有桌面图标，开关在 LSPosed 的模块设置中。
4. 在主题壁纸的本地主题列表使用「导入」，在「我的」页使用「混搭」。如果 HyperCeiler 也启用了恢复导入，请只保留一种实现。切换目录后要重启对应应用，不用清数据。

适配参考：18 Fold 的主题壁纸 `80.9.4.0` 与智能助理 `25.41.87.00-10301052`。不是全版本兼容承诺：未识别的方法/结构会跳过相应适配。服务直达、导航、系统布局以及加购/添加校验不在修改范围内。Fold 4 单独在 [fold4](../fold4) 构建。

## 构建与签名

GitHub Actions 使用 Java 17、Gradle 9.6、AGP 9.5 和 Android SDK 37。本模块在 `main` 更新时构建用于测试的 Debug 包和未签名 Release 变体；正式签名和发布只在手动运行 **Build and publish signed 18 Fold release** 时执行。签名、包名、版本、作用域、API 102 入口和无桌面入口均会校验。

首个固定签名版本于 2026-11-20 在原仓库发布，证书指纹见 [SIGNING-CERT-SHA256.txt](SIGNING-CERT-SHA256.txt)。后续使用同一签名，不重新生成密钥。在合集首次签名前，用原签名备份恢复 Actions 配置。参考 [签名配置脚本](scripts/configure-release-signing.sh) 与 [发布说明](docs/RELEASING.md)，签名私钥和密码不提交到 Git。[Release 构建记录](https://github.com/gkeyes/LSPosed-Modules/actions/workflows/theme-release.yml)包含各次运行结果。正式 Release 附 APK 和两份 SHA-256 校验信息。

## 公开发布

[LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport)已创建并发布 `13-0.13.0-api102`。[收录申请 #2670](https://github.com/Xposed-Modules-Repo/submission/issues/2670)已获批。公开仓库提供中英说明、正式 APK 和校验信息；源码仓库继续用于开发和构建。LSPosed 网站/客户端的索引更新与 GitHub Release 发布为两个独立步骤。
