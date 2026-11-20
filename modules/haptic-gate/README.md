# 振动与触感联动（HapticGate102）

基于 libxposed API 102，使 HyperOS 控制中心的振动开关与系统触感以及微信输入法的按键振动联动。作用域为系统框架和微信输入法；启用前请查看原项目的兼容说明。

在本目录用 JDK 21、Gradle 9.5.1 和 Android SDK 37 运行 `gradle assembleDebug`。本目录导入上游 `b70cc2798639aa0f873ea84b6578406e332dbf2f` 的实现，不含签名密钥。

- [原项目说明](https://github.com/gkeyes/HapticGate102/tree/b70cc2798639aa0f873ea84b6578406e332dbf2f)
- [对应的调试构建](https://github.com/gkeyes/HapticGate102/releases/tag/ci-44344028230-1)
