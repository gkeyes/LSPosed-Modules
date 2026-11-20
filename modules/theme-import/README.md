# HyperOS 主题导入与混搭恢复

恢复主题壁纸的本地导入与混搭入口。已发布版本为 0.13.0-api102，适配主题壁纸 80.9.4.0（80940，`com.android.thememanager`）。兼容范围以原项目的说明为准。

- [固定版本源码](https://github.com/gkeyes/hyperos-theme-import-lsposed/tree/13-0.13.0-api102)
- [安装包及发布记录](https://github.com/gkeyes/hyperos-theme-import-lsposed/releases/tag/13-0.13.0-api102)

此目录是合集入口，源码与安装包暂仍在原私有仓库。要并入源码，在有两个私有仓库读取权限的电脑上，从合集根目录运行 `bash scripts/import-theme-source.sh`，检查 `git diff --cached` 后再提交。它只将固定版本的项目文件导入新目录，不修改旧仓库，也不会导入上游工作流、发布配置或签名文件。
