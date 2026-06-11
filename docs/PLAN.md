# 我的记事本（RealMyNote）— 设计方案与实施记录

> 本文档是项目启动时确认的实施方案存档，并附最终落地情况与验证结果（2026-06-11）。

## 背景与目标

做一个完全属于自己的个人笔记 App：无账号、纯本地存储、像传统日记本/记事本。

1. 纯文本笔记，只关心 **创建时间 + 文本内容** 两个字段
2. 仅支持 Android 手机端
3. **桌面小组件快速启动写作界面（关键功能）**
4. 导入多种格式（Excel/CSV/JSON，只取两列：创建时间、内容）
5. 一键导出全部数据为单个文件（JSON / CSV）
6. 支持 Android 系统自动备份（Auto Backup）

技术决策：Java 开发；兼容老设备（minSdk 21，Android 5.0+）；不上架应用商店，侧载使用。

## 环境方案（按本机实际情况定制）

| 项目 | 取值 | 说明 |
|---|---|---|
| 构建 JDK | `D:\develop\Android Studio\jre`（JDK 11） | gradle.properties 指定；系统 JDK 8 太老（TLS 证书 + AGP 要求都不满足） |
| Android SDK | `D:\develop\Android_SDK` | local.properties 指定 |
| compileSdk / targetSdk | 31 | 本机已有最高平台，无需下载 |
| buildTools | 30.0.3 | 本机已有 |
| minSdk | 21 | 最大化兼容老设备；Auto Backup 在 6.0+ 生效 |
| AGP / Gradle | 7.0.4 / 7.2 | 与 JDK 11、compileSdk 31 匹配 |
| UI | 传统 View 体系 | Compose 不支持 Java |
| 镜像 | Gradle→腾讯云，Maven→阿里云 | 官方源国内网络超时（实施中发现并解决） |

## 架构

包 `com.romp.realmynote`，应用名「我的记事本」。

- **数据层**：原生 SQLiteOpenHelper（不用 Room，零依赖零注解处理器），单表 `notes(id, created_at, updated_at, content)` + created_at 索引；NoteRepository 单例，批量导入走单事务并按 created_at+content 去重。
- **UI**：MainActivity 时间线列表（倒序、长按删除、菜单导入导出）+ EditorActivity 写作界面（onPause 自动保存、空内容不保存、键盘自动弹出）。全中文界面。
- **小组件**：RemoteViews，点击经 PendingIntent（NEW_TASK|CLEAR_TASK）直达写作界面新建模式；写完按返回直接回桌面（快速记录场景）。
- **导入**（SAF 选文件，按扩展名/文件头识别）：
  - XLSX：自写轻量解析器（ZIP + XmlPullParser，不用 Apache POI），支持共享字符串/inlineStr/Excel 序列日期；不支持 .xls（提示转存）。
  - CSV：手写 RFC 4180 状态机；UTF-8 严格解码失败自动回退 GBK。
  - JSON：本 App 导出格式 + 顶层数组兼容。
  - 公共规则：表头自动跳过、时间解析失败回退当前时间并提示条数。
- **导出**（SAF 存文件）：JSON（完整备份可重新导入）/ CSV（UTF-8 BOM + CRLF，Excel 直接打开）。
- **备份**：fullBackupContent + dataExtractionRules 双配置，include 整个 database 域。

## 验证结果（Pixel 3 XL API 28 模拟器，全部通过 ✅)

| 项目 | 结果 |
|---|---|
| 构建 | assembleDebug 一次通过，APK ≈ app/build/outputs/apk/debug/app-debug.apk |
| 新建/自动保存 | FAB 进入编辑器，输入后返回即入库并刷新列表 |
| 小组件 | 桌面添加成功，点击直达写作界面，保存正常 |
| CSV 导入 | 5 条新增；表头跳过；引号内逗号/换行正确；无法识别时间的行回退当前时间并提示 |
| 去重 | 重复导入同文件：跳过 4 条重复 |
| XLSX 导入 | 序列日期 45307.354→2024-01-16 08:30、文本日期、inlineStr 均正确 |
| GBK CSV | 解码正确（与 UTF-8 版内容完全一致，被去重证实） |
| epoch 时间戳 | 1718000000 → 2024-06-10（UTC）正确 |
| JSON 导出 | 12 条全量、中文正常、多行转义正确 |
| CSV 导出 | BOM（EF BB BF）+ CRLF + 引号转义正确 |
| Auto Backup | bmgr backupnow Success；pm clear 后 bmgr restore 全部 12 条恢复 |

## 遗留与可选后续

- 上架 Google Play 需 targetSdk 34+，须升级工具链（JDK 17 + 新 SDK）
- 可选增强：列表搜索、暗色主题微调、release 签名配置
