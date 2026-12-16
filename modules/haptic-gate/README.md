# HapticGate102
小米控制中心「振动」直接联动系统触感和微信键盘的按键振动。关闭前分别保存设置，打开后恢复。不会拦截每次振动；这是切换时同步，不是持续强制关闭。

## 构建和使用
从[发布页](https://github.com/gkeyes/LSPosed-Modules/releases?q=haptic-gate)下载固定签名正式版。[Build APK](https://github.com/gkeyes/LSPosed-Modules/actions/workflows/haptic-gate.yml) 的 1.1 测试版使用独立包名 `local.hapticgate.debug`，可以和正式版并存，但不能同时启用。不同 CI 运行的临时测试签名可能不同。

1. 切换版本或停用前先打开总振动，唤起键盘，确认子开关已恢复，再停用旧版。
2. 在支持现代 API 102 的 LSPosed 中只启用一个版本，作用域选系统框架和微信输入法，重启后唤起一次键盘。
3. 按键振动原来打开时，关总振动应同时关掉设置和实际触感，再开应恢复。原来关闭时，切一轮总振动应保持关闭。已打开的设置页可能需要退出再进入。

## 兼容范围
以主用户的小米设备为基准。按响铃模式读取 `vibrate_when_ringing` 或 `vibrate_in_silent`。只在输入法服务进程同步键盘设置，进程启动时补同步。不读取输入内容。

1.1 在安装或更新后从本机微信输入法的 DEX 后台查找引用 `ime_enable_vibrate_status` 的唯一布尔读写方法对，调用输入法自己的保存逻辑，不直接改配置文件。结果按安装版本、更新时间和路径缓存。无法唯一定位时，尝试用 React Native 设置模型的副本识别按键振动字段；只提交该字段，不调整声音、强度或跟随系统。两条路径都不匹配时停止写入，保留待恢复快照。

微信输入法 4.0.2（60201）已静态核对，1.1 测试版已在真机上确认联动有效。后续若存储键和模型同时变化仍可能需要适配。日志标签 `HapticGate`，`WeType ready: storage` 或 `model` 表示对应路径就绪。离线回归：在本目录运行 `gradle testDebugUnitTest`，模拟 DEX 不代替真机验证。
