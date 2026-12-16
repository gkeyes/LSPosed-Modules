# LSPosed 模块合集

仓库收录 6 个模块。主题导入提供两种机型构建，共 7 个 APK 构建目标。[下载本期正式合集](https://github.com/gkeyes/LSPosed-Modules/releases/tag/modules-2026.11.30) · [审计与验证记录](docs/release-audit-20261130.md)

| 模块 | 本期版本 | 作用域或机型 |
| --- | --- | --- |
| [主题导入与混搭](modules/theme-import) | 18 Fold 0.13.0，Fold 4 暂缓 | 主题壁纸，18 Fold 可选智能助理 |
| [微信输入法双栏数字键盘](modules/wetype-gridfont) | 2.6.1 | 微信输入法 4.0.1（59201） |
| [振动与触感联动](modules/haptic-gate) | [1.1（2）](https://github.com/gkeyes/LSPosed-Modules/releases/tag/haptic-gate-2-1.1) | 系统框架、微信输入法（自动识别按键振动设置） |
| [FrameFit 画幅位置](modules/framefit) | 2.7.1 | 系统框架，适配小米宽折 |
| [滴答清单 Local Pro](modules/ticktick-local-pro) | [1.0（1）](https://github.com/gkeyes/LSPosed-Modules/releases/tag/ticktick-local-pro-1-1.0-api102) | 滴答清单 8.2.4.0 |
| [微信防撤回](modules/wechat-antirecall) | 1.5.1 | 微信 8.0.80（3220） |

模块分别安装、分别启用。FrameFit 本期开始使用独立的长期签名，旧签名安装需要一次卸载重装，再在 LSPosed 中启用系统框架作用域。滴答清单 Local Pro 的 1.0 是首个正式包，单独发行并使用新的固定签名（此前未发布过正式包，无覆盖升级问题）。其余三个正式包沿用已有证书。

[主题模块的 LSPosed 公共发布页](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport/releases) · [合并前的历史与附件](https://github.com/gkeyes/LSPosed-Modules/tree/archive/pre-consolidation)
