# 构建 FrameFit 2.7.1（30）

这是画幅位置的独立源码目录。`app/src/main/` 包含实际运行的 Java、Android 清单、界面资源和现代 LSPosed 元数据。API 102 仅编译时引用；官方 service 和 interface 进入 DEX。无需 Gradle、ADB、手机或 OEM 的 JAR。

## 远端编译

仓库的 **Build FrameFit (unsigned)** 工作流只在本模块或它自己的工作流文件随 `main` 更新时运行，也支持手动触发。它在 Ubuntu 24.04 上安装 JDK 21 和原生 aapt/zipalign/apksigner，用各自固定的 SHA-256 核验 Android 34、D8 8.7.18 和三个 libxposed 102.0.0 AAR。下载完成后在离线模式执行策略/作用域与竖屏测试、编译、ZIP 对齐与静态包检查。

工作流只读仓库，不向 GitHub 提供发布私钥，也不自动对外发布。Artifacts 中有未签名的 APK、SHA-256、静态验收和记录 commit/逐项哈希的构建回执。未签名 APK 仅供核对，不要安装或作为正式附件分发。

在模块目录中使用同一命令（需 JDK 21 和宿主可执行的 aapt2、aapt、zipalign、apksigner）：

```sh
python3 -B ci/prepare_inputs.py
export ANDROID_JAR="$PWD/toolchain/cache/android-34.jar"
export D8_JAR="$PWD/toolchain/cache/r8-8.7.18.jar"
bash build.sh unsigned --offline
(cd build && sha256sum -c framefit-unsigned.apk.sha256)
```

## 正式签名

发布者应先核对远端 commit、产物哈希及内容，再在持有原始发布密钥的可信环境对该产物签名。签名后的 APK 必须通过证书指纹、v2/v3、清单、权限、对齐、DEX 与 LSPosed 入口检查。保留原包名的构建使用 `dev.framefit.gravity`，作用域 `system`，不申请应用权限；原签名证书 SHA-256 为 `9a337e08cc34e59e67ab170ba4dc3174f73795ad198cbd3bc4dc211919c19175`。不要把密钥、口令、设备日志或 ROM 二进制放进仓库。
