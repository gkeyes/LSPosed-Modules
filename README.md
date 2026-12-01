# LSPosed 模块合集

仓库收录 5 个模块。主题导入提供两种机型构建，共 6 个 APK 构建目标。[下载本期正式合集](https://github.com/gkeyes/LSPosed-Modules/releases/tag/modules-2026.11.30) · [审计与验证记录](docs/release-audit-20261130.md)

| 模块 | 本期版本 | 作用域或机型 |
| --- | --- | --- |
| [主题导入与混搭](modules/theme-import) | 18 Fold 0.13.0，Fold 4 暂缓 | 主题壁纸，18 Fold 可选智能助理 |
| [微信输入法双栏数字键盘](modules/wetype-gridfont) | 2.6.1 | 微信输入法 4.0.1（59201） |
| [振动与触感联动](modules/haptic-gate) | 1.0 | 系统框架、微信输入法 |
| [FrameFit 画幅位置](modules/framefit) | 2.7.1 | 系统框架，适配小米宽折 |
| [滴答清单 Local Pro](modules/ticktick-local-pro) | [1.0（1）](https://github.com/gkeyes/LSPosed-Modules/releases/tag/ticktick-local-pro-1-1.0-api102) | 滴答清单 8.2.4.0 |

**微信输入法单独发行版：** 上表的 2.6.1 是合集中的 4.0.1（59201）版；[3.0.1-60201 正式版](https://github.com/gkeyes/LSPosed-Modules/releases/tag/wetype-gridfont-16-3.0.1-60201-api102) 仅适配微信输入法 **4.0.2（60201）**。维护者入口：[下一宿主版本适配指南](docs/wetype-next-version-porting.md) · [可复制的适配记录表](docs/wetype-porting-record-template.md)。

模块分别安装、分别启用。FrameFit 本期开始使用独立的长期签名，旧签名安装需要一次卸载重装，再在 LSPosed 中启用系统框架作用域。滴答清单 Local Pro 的 1.0 是首个正式包，单独发行并使用新的固定签名（此前未发布过正式包，无覆盖升级问题）。其余三个正式包沿用已有证书。

[主题模块的 LSPosed 公共发布页](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport/releases) · [合并前的历史与附件](https://github.com/gkeyes/LSPosed-Modules/tree/archive/pre-consolidation)
