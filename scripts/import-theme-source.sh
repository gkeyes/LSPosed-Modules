#!/usr/bin/env bash
set -euo pipefail
prefix=modules/theme-import/project
upstream=https://github.com/gkeyes/hyperos-theme-import-lsposed.git
commit=da3d9e3f2370724b41b437b88fe9e31595be826a
cd "$(git rev-parse --show-toplevel)"
if [ -e "$prefix" ] || [ -n "$(git status --porcelain)" ]; then
  printf '%s\n' '要求干净的工作树，且目标目录不能已存在。' >&2
  exit 1
fi
git fetch --no-tags "$upstream" refs/tags/13-0.13.0-api102
if [ "$(git rev-parse 'FETCH_HEAD^{commit}')" != "$commit" ]; then
  printf '%s\n' '上游标签和固定提交不匹配，停止。' >&2
  exit 1
fi
mkdir -p "$prefix"
git archive "$commit" -- app/src/main/java app/src/main/res app/src/main/resources app/src/main/AndroidManifest.xml app/src/test app/build.gradle build.gradle settings.gradle gradle.properties | tar -x -C "$prefix"
git add -- "$prefix"
printf '%s\n' '导入已暂存。请检查 git diff --cached 后再提交。'
