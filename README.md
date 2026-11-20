# 合并前的 Git 历史与发布附件

正在维护的三个模块位于 [main](https://github.com/gkeyes/LSPosed-Modules/tree/main)。本分支保存两个原私有仓库的分支、标签、提交历史和三次 Release 的原始附件。签名私钥由原持有人单独保管。

| 原仓库 | 历史 | 分支 | 提交数 |
| --- | --- | --- | --- |
| HapticGate102 | [history.bundle](HapticGate102/history.bundle) | main | 9 |
| hyperos-theme-import-lsposed | [history.bundle](hyperos-theme-import-lsposed/history.bundle) | main、fold4 | 74 |

下载对应 bundle 后，可用 `git clone --mirror history.bundle restored.git` 恢复所有 Git 引用。发布说明及各附件的 SHA-256 见 [releases.json](releases.json)。
