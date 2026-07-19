# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目简介

「我的记事本」(RealMyNote) —— 完全本地存储的安卓个人笔记 App。纯文本笔记，只有两个核心字段：创建时间、内容。无账号、无网络权限。核心功能：桌面小组件一键进入写作界面、导入（CSV/JSON/XLSX）、导出（JSON/CSV）、Android Auto Backup。

## 构建命令

```bash
# 构建 debug APK（产物：app/build/outputs/apk/debug/app-debug.apk）
JAVA_HOME="D:/develop/Android Studio/jre" ./gradlew assembleDebug

# 构建签名 release APK（产物：app/build/outputs/apk/release/app-release.apk）
# 签名密钥：keystore/release.jks，凭据在 keystore.properties（两者务必备份，且勿提交到公开仓库）
JAVA_HOME="D:/develop/Android Studio/jre" ./gradlew assembleRelease

# 安装到设备/模拟器
/d/develop/Android_SDK/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk

# 启动本机模拟器（已有 AVD：Pixel_3_XL_API_28 / Pixel_2_API_24 等）
ANDROID_AVD_HOME=/d/develop/Android_AVD ANDROID_SDK_ROOT=/d/develop/Android_SDK \
  /d/develop/Android_SDK/emulator/emulator.exe -avd Pixel_3_XL_API_28 -no-audio -no-boot-anim

# 备份/恢复验证（LocalTransport）
adb shell bmgr enable true
adb shell bmgr transport android/com.android.internal.backup.LocalTransport
adb shell bmgr backupnow com.romp.realmynote
adb shell bmgr restore 1 com.romp.realmynote
```

本项目无单元测试、无 lint 配置；验证方式是构建 + 模拟器/真机走查（参考 docs/PLAN.md 验证方案）。

## 环境约束（重要，勿随意升级）

- **构建 JVM 必须是 JDK 11**：`gradle.properties` 中 `org.gradle.java.home` 指向 `D:/develop/Android Studio/jre`（Studio 自带 JDK 11）。系统默认 Java 是 1.8，不满足 AGP 7 要求，且其根证书过旧导致 HTTPS 下载失败——**运行 `./gradlew` 时也要设置 `JAVA_HOME` 为该 JDK 11**（wrapper 进程本身的 TLS 需要它）。
- **工具链锁定**：AGP 7.0.4 + Gradle 7.2 + compileSdk/targetSdk 31 + buildTools 30.0.3 + minSdk 21。这是本机 SDK（最高 android-31）能支撑的组合；升级 compileSdk/AGP 需要先下载新 SDK 平台和 JDK 17。
- **国内镜像**：Gradle 发行包走腾讯镜像（gradle-wrapper.properties），Maven 依赖走阿里云镜像（settings.gradle）。官方源在本机网络环境下超时。
- **语言**：Java（用户明确选择，不引入 Kotlin）；UI 为传统 View 体系（Compose 不支持 Java）。
- 不引入 Room/注解处理器、不引入 Apache POI（XLSX 用自写解析器），保持零三方依赖（仅 androidx appcompat/material/recyclerview）。

## Windows/Git-Bash 命令注意事项

- adb 操作设备路径时加 `MSYS_NO_PATHCONV=1`，否则 `/sdcard/...` 会被转成本地盘符路径。
- `adb pull` 的本地目标路径要用 Windows 风格（如 `D:/temp/x.json`），adb 是 Windows 程序不认 `/d/...`。
- **不要在 bash 命令行里直接写中文文件名**（编码会被破坏导致命令失败），用通配符绕过，如 `adb shell 'cp /sdcard/Download/*2026*.csv ...'`。

## 架构

单模块 app，包 `com.romp.realmynote`，三层结构：

- **data/** — `Note`（id/createdAt/updatedAt/content）、`NoteDbHelper`（原生 SQLiteOpenHelper，单表 notes + created_at 索引）、`NoteRepository`（单例；增删改查 + `bulkInsert` 批量导入：单事务、按 created_at+content 去重）。数据库在默认 databases/ 目录，天然落入 Auto Backup 范围（res/xml/backup_rules.xml + data_extraction_rules.xml include 整个 database 域，连同 -wal 文件）。
- **io/** — 导入导出引擎，全部静态方法、操作 byte[]/OutputStream，与 UI 解耦：
  - `DateParser`：十余种文本日期格式 + epoch 秒/毫秒 + Excel 序列日期（1899-12-30 起算，按本地时区；范围限定 1000–80000 防误判普通数字）。
  - `XlsxImporter`：自写轻量解析器。xlsx=ZIP，用 ZipInputStream 全量缓存条目后读 `xl/sharedStrings.xml`（zip 内顺序不定，必须先缓存）和第一张工作表，只取 A/B 两列；支持共享字符串、inlineStr、富文本多 `<t>` 拼接。不支持二进制 .xls（界面提示转存）。
  - `CsvImporter`：手写 RFC 4180 状态机（引号包裹、字段内换行/逗号）；编码检测：UTF-8 BOM → 严格 UTF-8 试解码 → 失败回退 GBK（中文 Excel 导出常见）。
  - 行→笔记的公共规则在 `ImportResult.fromRows`：首行时间解析失败视为表头跳过；内容空行跳过；时间解析失败回退当前时间并计数（导入完成弹窗会提示）。
  - `JsonExporter`/`CsvExporter`：JSON 为完整备份格式（可重新导入）；CSV 输出 UTF-8 带 BOM + CRLF（Excel 双击不乱码）。
- **UI** — `MainActivity`（列表/菜单/SAF 导入导出编排，格式识别：扩展名优先，否则文件头嗅探 PK→xlsx、{/[→json、其余 CSV；列表为分页加载：每页 100 条、后台线程查询、滚动近底部预取下一页，onResume 按「已加载条数」整页刷新以保持滚动位置，`listGeneration` 令牌使在途旧结果作废）；`EditorActivity`（**onPause 自动保存**是核心交互：新建模式空内容不落库，返回即保存；manifest 中 `windowSoftInputMode=stateVisible` 保证键盘随界面弹出）；`widget/QuickNoteWidgetProvider`（RemoteViews 小组件，PendingIntent 以 NEW_TASK|CLEAR_TASK 直达 EditorActivity 新建模式，所以从小组件进入后按返回是回桌面而非 App 列表，这是有意设计）。

## 测试数据

`testdata/` 下有验证导入用的样例：`test_import.csv`（UTF-8 多日期格式+引号多行）、`test_gbk.csv`（GBK 编码）、`test_import.xlsx`（由 `xlsx_src/` 用 `jar -cfM` 打包的最小 xlsx，含序列日期/共享字符串/inlineStr）。修改导入逻辑后用它们回归。
## Windows packaging

On Windows, use the root `package.bat` script to build package artifacts into `dist/`.
It mirrors `package.sh`: reads `versionName` from `app/build.gradle`, sets
`JAVA_HOME=D:\develop\Android Studio\jre`, runs `gradlew.bat assembleRelease --quiet`,
copies `app/build/outputs/apk/release/app-release.apk` to
`dist/realmynote-v<version>-release.apk`, and also copies the existing debug APK to
`dist/realmynote-v<version>-debug.apk` when present.
