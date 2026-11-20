# 18 Fold 发布操作

## 当前发布状态

2026-11-20 已完成固定签名配置并发布 `13-0.13.0-api102`。请保留同一密钥；下面的一次性配置流程仅用于首次设置或从既有备份恢复，不要为后续版本重新生成签名。

- 公共分发：[Xposed-Modules-Repo/io.github.gkeyes.themeimport](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport)
- 首个正式版：[0.13.0-api102](https://github.com/Xposed-Modules-Repo/io.github.gkeyes.themeimport/releases/tag/13-0.13.0-api102)
- 固定证书：[SIGNING-CERT-SHA256.txt](../SIGNING-CERT-SHA256.txt)
- 首版 APK SHA-256：`54e55b7d6eed696a4e3f2a338303086dbddd150a66cec60adc5a4bdb2dfdb6b9`

## 一次性签名配置

请在可信电脑使用 Bash、JDK 17（`keytool`）、OpenSSL 和官方 GitHub CLI。登录与授权只在 GitHub 官方页面完成；不要把 token、签名文件内容或密码粘贴到聊天、Issue 或构建日志。

```sh
gh auth login --hostname github.com --web
gh repo clone gkeyes/LSPosed-Modules
cd LSPosed-Modules/modules/theme-import/18fold
umask 077
bash scripts/configure-release-signing.sh "$HOME/.apk-signing/themeimport-release.p12"
```

脚本用 `gkeyes` 身份检查仓库权限，并用已发布证书核对原 PKCS12 签名备份（别名 `themeimport`）。密码在本机终端不回显。请在单独的安全位置备份 `.p12`，把密码保存在密码管理器；GitHub Secrets 不能导出，丢失备份将影响同签名更新。已有签名时脚本只接受匹配的备份，不覆盖密钥、Secrets 或证书指纹。

手动配置时，在 GitHub 仓库 **Settings → Secrets and variables → Actions** 中填写：

| 类型 | 名称 | 内容 |
|---|---|---|
| Secret | `RELEASE_KEYSTORE_BASE64` | PKCS12 文件的 Base64（单行） |
| Secret | `RELEASE_STORE_PASSWORD` | PKCS12 的密码（私钥与签名库使用同一密码） |
| Variable | `RELEASE_CERT_SHA256` | DER 签名证书的 SHA-256（64 位十六进制） |

## 发布

```sh
gh workflow run theme-release.yml --ref main --repo gkeyes/LSPosed-Modules
```

也可在 [Actions](https://github.com/gkeyes/LSPosed-Modules/actions/workflows/theme-release.yml) 手动选择 `main` 运行。检查分开的构建、签名与发布作业均成功，并检查同一版本的 GitHub Release 中有 APK（非 `-unsigned`）、`SHA256SUMS.txt`、`SIGNING-CERT-SHA256.txt`。重复发布前检查已有标签/草稿；不要替换已公开版本的 APK，改用更高版本号。证书不匹配或签名材料未配置时会失败，不会回退到 Debug 签名。

## LSPosed 模块仓库

[收录申请 #2670](https://github.com/Xposed-Modules-Repo/submission/issues/2670)已获批，协作者邀请已接受，无需重复申请。公共模块仓库须填写描述及 `SUMMARY`、`README.md`，无需上传源代码。发布时把上述同一签名 APK 附到 `版本号-版本名` 标签（本版 `13-0.13.0-api102`），确认 APK MIME 为 `application/vnd.android.package-archive`，再检查 [在线仓库](https://modules.lsposed.org/) 是否已收录。

现有 `theme-release.yml` 在源码仓库完成构建、签名和发布，不会自动跨仓同步。更新公共模块仓库时，下载该次正式 Release 的原始 APK 和两份校验文件，校验证书指纹及 APK SHA-256 一致后，创建对应标签的草稿、附好全部文件再一次性发布。不要上传 Debug 或重新签名的包，也不要替换已公开的同版本 APK。公共仓库只放分发说明和正式附件，不上传签名备份。
