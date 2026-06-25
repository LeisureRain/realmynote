#!/usr/bin/env bash
#
# 打包脚本：构建 Release APK 并复制到 dist/ 目录（带版本号）。
# 用法：  bash package.sh
# 产物：  dist/realmynote-v1.2-release.apk
#
set -euo pipefail

cd "$(dirname "$0")"

# 从 build.gradle 提取版本号
VERSION=$(grep 'versionName' app/build.gradle | head -1 | sed 's/.*"\(.*\)".*/\1/')
echo "==> 版本号：$VERSION"

# 构建
echo "==> 构建 Release APK ……"
JAVA_HOME="D:/develop/Android Studio/jre" ./gradlew assembleRelease --quiet

# 复制到 dist
mkdir -p dist
SRC="app/build/outputs/apk/release/app-release.apk"
DST="dist/realmynote-v${VERSION}-release.apk"
cp "$SRC" "$DST"
echo "==> 产物：$DST（$(du -h "$DST" | cut -f1)）"

# 顺便把 debug 包也打包一份（可选，日常调试用）
DBG_SRC="app/build/outputs/apk/debug/app-debug.apk"
if [ -f "$DBG_SRC" ]; then
    DBG_DST="dist/realmynote-v${VERSION}-debug.apk"
    cp "$DBG_SRC" "$DBG_DST"
    echo "==> 产物：$DBG_DST（$(du -h "$DBG_DST" | cut -f1)）"
fi

echo "==> 完成"
