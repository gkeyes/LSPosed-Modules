# HapticGate102
小米控制中心「振动」直接联动系统触感和微信键盘的按键振动。关闭前分别保存设置，打开后恢复。不会拦截每次振动；这是切换时同步，不是持续强制关闭。

## 构建和使用
安装固定签名的[正式版 1.0](https://github.com/gkeyes/LSPosed-Modules/releases/tag/haptic-gate-1-1.0)。[Build APK](https://github.com/gkeyes/LSPosed-Modules/actions/workflows/haptic-gate.yml) 另行提供测试用 Debug 产物。安装后在支持现代 API 102 的框架中启用，作用域选系统框架和微信输入法，然后重启。首次使用请分别测试「子开关原来开」和「子开关原来关」。停用或卸载前请先打开总开关，让模块恢复设置。CI 使用临时 debug 签名，不保证不同运行间可覆盖安装。

## 兼容范围
以主用户的小米设备为基准。使用本机观察到的两项系统设置，按响铃模式选择；不会猜测其他 ROM 的控制中心开关。键盘只在输入法服务进程运行时同步，进程启动时也会补同步。微信输入法的 React Native 设置模型已在 4.0.1 上静态核对；不按 versionCode 分支，不硬编码混淆工具类名。上游若更改设置模型或系统启动接口，对应功能可能停止生效。日志标签：HapticGate。未做实机回归，不保证所有后续版本。
