# RealMyNote (我的记事本)

> [中文版](README.md)

A truly personal Android notes app — **no account, no network by default, purely local storage**. It cares about only two things: **when you wrote it** and **what you wrote**, just like a traditional diary.

| | |
|---|---|
| Package | `com.romp.realmynote` |
| Min SDK | Android 5.0 (API 21) |
| Target SDK | 31 |
| Language | Java + traditional View system |
| Dependencies | Only 3 androidx basics (appcompat / material / recyclerview). Zero third-party libraries. |

## Features

- ✍️ **Write** – Tap the **+** button or the home-screen widget to start writing immediately. **Pressing back auto-saves** (empty notes are discarded).
- 📌 **Home-screen widget** – Long-press desktop → Widgets → find "RealMyNote · Quick Note" → tap to jump straight into the editor.
- 📥 **Import** – Supports **XLSX**, **CSV** (UTF-8/GBK), and **JSON**. Just prepare two columns: created-at time and content. [See Chinese README](README.md) for a step-by-step guide.
- 📤 **Export** – Menu → Export All → **JSON** (full backup, re-importable) or **CSV** (open in Excel directly).
- 🔒 **Local auto-backup** – Every note change (add/edit/delete) automatically writes a full JSON snapshot to `Download/RealMyNote/backup.json`. This file **survives app uninstall and data wipe** — visible in any file manager. Reinstall → Import to restore.
- ☁️ **Optional WebDAV cloud backup** – Configure your own NAS or cloud drive in Settings. Periodic (1/3/7/30 days) or one-tap manual. Supports HTTP and self-signed HTTPS (toggle in settings). Zero server-side dependency — your data, your infrastructure.
- 🔄 **System Auto Backup** – If the phone has system backup enabled (Google Drive / vendor cloud), the app's database is included (note: relies on GMS, may not work on all devices in China).

## Quick Start

```bash
# Build debug APK
JAVA_HOME="D:/develop/Android Studio/jre" ./gradlew assembleDebug

# Build signed release APK
JAVA_HOME="D:/develop/Android Studio/jre" ./gradlew assembleRelease

# Or use the packaging script
bash package.sh
# → dist/realmynote-v<version>-release.apk
# → dist/realmynote-v<version>-debug.apk
```

## Tech Stack

- **Language**: Java (no Kotlin)
- **UI**: Traditional View system (no Jetpack Compose)
- **Database**: Raw SQLite via `SQLiteOpenHelper` (no Room)
- **Import/Export**: Hand-written parsers — RFC 4180 CSV state machine, lightweight XLSX (ZIP + XML), JSON via `org.json` (built-in)
- **Backup**: `HttpURLConnection`-based WebDAV client (no OkHttp/RestTemplate)
- **Build**: AGP 7.0.4 + Gradle 7.2 + JDK 11 (bundled with Android Studio)

## Architecture

```
app/src/main/java/com/romp/realmynote/
├── data/          – Note model, NoteDbHelper (SQLite), NoteRepository (singleton CRUD)
├── io/            – Import/export engines (CSV, XLSX, JSON, WebDAV client)
├── backup/        – Local auto-backup + WebDAV orchestration
├── widget/        – Home-screen widget (RemoteViews)
├── MainActivity.java       – Note list, menu, import/export
├── EditorActivity.java     – Note editor (auto-save on pause)
├── SettingsActivity.java   – WebDAV configuration
└── DateFmt.java            – Date display formatting
```

## Screenshots

See [docs/screenshots/](docs/screenshots/) for UI previews.

## License

Personal project by [LeisureRain](https://github.com/LeisureRain). Free to use, modify, and distribute.

中文版： [README.md](README.md)
