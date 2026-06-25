package com.romp.realmynote.backup;

import android.content.Context;
import android.content.SharedPreferences;

import com.romp.realmynote.data.Note;
import com.romp.realmynote.data.NoteRepository;
import com.romp.realmynote.io.JsonExporter;
import com.romp.realmynote.io.WebDavClient;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 备份编排中枢。两层职责：
 * <ul>
 *   <li><b>本地落盘</b>：每次增/改/删后把全量 JSON 写到私有 files/backup.json（不丢底线 + 上传数据源）。</li>
 *   <li><b>WebDAV 上传</b>：到期且数据有变动时上传；手动「立即备份」无视周期但仍跳过「与上次成功上传相同」。</li>
 * </ul>
 * 所有耗时操作走单线程串行执行，避免并发写盘/重复上传。
 */
public final class BackupManager {

    private static final String SNAPSHOT_FILE = "backup.json";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    /** 保证落盘与上传读数不交错 */
    private static final Object LOCK = new Object();

    private BackupManager() {
    }

    // ---------- 对外入口 ----------

    /** 数据变更后调用：后台落盘，并顺带检查一次是否到期需要云备。 */
    public static void onDataChanged(Context ctx) {
        Context app = ctx.getApplicationContext();
        IO.execute(() -> {
            writeSnapshot(app);
            runPeriodicIfDue(app);
        });
    }

    /** App 启动/回前台调用：仅在到期且有变动时上传。 */
    public static void maybeRunPeriodic(Context ctx) {
        Context app = ctx.getApplicationContext();
        IO.execute(() -> runPeriodicIfDue(app));
    }

    /** 手动「立即本地备份」：同步写本地快照（私有 + 公共 Download），返回结果供 UI 展示。 */
    public static LocalResult backupLocalNow(Context ctx) {
        return writeSnapshot(ctx.getApplicationContext());
    }

    /** 上次本地备份时间（epoch 毫秒），0 表示从未。 */
    public static long lastLocalBackupAt(Context ctx) {
        return new Prefs(ctx.getApplicationContext()).lastLocalBackupAt();
    }

    /**
     * 手动「立即备份」：无视周期立即尝试上传（仍跳过无变化）。
     * 同步执行，调用方应放在自己的后台线程中并把 {@link Result} 回投到 UI。
     */
    public static Result backupNow(Context ctx) {
        Context app = ctx.getApplicationContext();
        synchronized (LOCK) {
            writeSnapshot(app);
            return runBackup(app, "manual");
        }
    }

    /** 设置页「测试连接」用，同步执行。 */
    public static String testConnection(Context ctx) {
        Prefs p = new Prefs(ctx.getApplicationContext());
        if (!p.isConfigured()) {
            return "请先填写服务器地址等配置";
        }
        try {
            WebDavClient.testConnection(p.url(), p.user(), p.pass(), p.remoteDir(), p.insecureTls());
            return null; // null 表示成功
        } catch (Exception e) {
            return reasonOf(e);
        }
    }

    // ---------- 内部逻辑 ----------

    private static void runPeriodicIfDue(Context app) {
        Prefs p = new Prefs(app);
        if (!p.enabled() || !p.isConfigured()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - p.lastBackupAt() < p.intervalMillis()) {
            return; // 周期未到
        }
        synchronized (LOCK) {
            runBackup(app, "auto");
        }
    }

    /** 实际上传逻辑：生成全量 JSON → 哈希比对 → 上传 → 记日志。返回结果供手动调用展示。 */
    private static Result runBackup(Context app, String type) {
        Prefs p = new Prefs(app);
        if (!p.isConfigured()) {
            return Result.notConfigured();
        }
        byte[] data;
        int noteCount;
        try {
            List<Note> notes = NoteRepository.get(app).getAll();
            noteCount = notes.size();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            JsonExporter.export(notes, bos);
            data = bos.toByteArray();
        } catch (Exception e) {
            return Result.fail("生成备份数据失败：" + reasonOf(e));
        }

        String hash = sha256(data);
        if (hash != null && hash.equals(p.lastBackupHash())) {
            return Result.skipped(); // 与上次成功上传完全相同，无需重传
        }

        long now = System.currentTimeMillis();
        try {
            WebDavClient.put(p.url(), p.user(), p.pass(), p.remotePath(), data, p.insecureTls());
            p.setLastBackup(now, hash);
            String msg = "已备份 " + noteCount + " 条";
            NoteRepository.get(app).insertBackupLog(now, type, "ok", msg, noteCount);
            return Result.ok(msg);
        } catch (Exception e) {
            String reason = reasonOf(e);
            NoteRepository.get(app).insertBackupLog(now, type, "fail", reason, noteCount);
            return Result.fail(reason);
        }
    }

    private static LocalResult writeSnapshot(Context app) {
        synchronized (LOCK) {
            byte[] data;
            try {
                List<Note> notes = NoteRepository.get(app).getAll();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                JsonExporter.export(notes, bos);
                data = bos.toByteArray();
            } catch (Exception e) {
                return new LocalResult(false, false, "生成备份数据失败：" + reasonOf(e), 0L);
            }
            // 1) 私有副本：崩溃兜底
            boolean privateOk = false;
            try {
                File f = new File(app.getFilesDir(), SNAPSHOT_FILE);
                try (OutputStream os = new FileOutputStream(f)) {
                    os.write(data);
                    os.flush();
                }
                privateOk = true;
            } catch (Exception ignored) {
            }
            // 2) 公共可见副本（Download/RealMyNote）：卸载/清数据不删
            boolean publicOk = false;
            String publicError = null;
            try {
                PublicBackup.write(app, data);
                publicOk = true;
            } catch (Exception e) {
                publicError = reasonOf(e);
            }
            long now = System.currentTimeMillis();
            if (privateOk || publicOk) {
                new Prefs(app).setLastLocalBackupAt(now);
            }
            return new LocalResult(privateOk, publicOk, publicError, now);
        }
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static String reasonOf(Exception e) {
        if (e instanceof java.net.UnknownHostException) {
            return "无法连接服务器，请检查网络或地址";
        }
        if (e instanceof java.net.SocketTimeoutException) {
            return "连接超时，请检查网络或服务器";
        }
        if (e instanceof javax.net.ssl.SSLException) {
            return "HTTPS 连接失败（证书或协议问题）";
        }
        String m = e.getMessage();
        if (m == null || m.isEmpty()) {
            return e.getClass().getSimpleName();
        }
        return m;
    }

    // ---------- 结果 ----------

    public static final class Result {
        public enum Status {OK, SKIPPED, NOT_CONFIGURED, FAIL}

        public final Status status;
        public final String message;

        private Result(Status status, String message) {
            this.status = status;
            this.message = message;
        }

        static Result ok(String m) {
            return new Result(Status.OK, m);
        }

        static Result skipped() {
            return new Result(Status.SKIPPED, "数据无变化，已是最新");
        }

        static Result notConfigured() {
            return new Result(Status.NOT_CONFIGURED, "请先填写服务器地址等配置");
        }

        static Result fail(String m) {
            return new Result(Status.FAIL, m);
        }
    }

    /** 本地备份结果：私有/公共各自是否成功 + 时间。 */
    public static final class LocalResult {
        public final boolean privateOk;
        public final boolean publicOk;
        /** 公共目录写入失败原因（成功为 null） */
        public final String publicError;
        public final long ts;

        LocalResult(boolean privateOk, boolean publicOk, String publicError, long ts) {
            this.privateOk = privateOk;
            this.publicOk = publicOk;
            this.publicError = publicError;
            this.ts = ts;
        }
    }

    // ---------- 配置存储 ----------

    /** WebDAV 配置 + 备份状态，存私有 SharedPreferences（已从 Auto Backup 排除）。 */
    public static final class Prefs {
        public static final String FILE = "webdav_backup";

        private final SharedPreferences sp;

        public Prefs(Context ctx) {
            sp = ctx.getApplicationContext()
                    .getSharedPreferences(FILE, Context.MODE_PRIVATE);
        }

        public boolean enabled() {
            return sp.getBoolean("enabled", false);
        }

        public boolean insecureTls() {
            return sp.getBoolean("insecure_tls", false);
        }

        public String url() {
            return sp.getString("url", "").trim();
        }

        public String user() {
            return sp.getString("user", "");
        }

        public String pass() {
            return sp.getString("pass", "");
        }

        public String remoteDir() {
            return sp.getString("remote_dir", "realmynote").trim();
        }

        public String fileName() {
            String f = sp.getString("file_name", "realmynote-backup.json").trim();
            return f.isEmpty() ? "realmynote-backup.json" : f;
        }

        public int intervalDays() {
            return sp.getInt("interval_days", 7);
        }

        public long intervalMillis() {
            return intervalDays() * 24L * 60L * 60L * 1000L;
        }

        public long lastBackupAt() {
            return sp.getLong("last_backup_at", 0L);
        }

        public long lastLocalBackupAt() {
            return sp.getLong("last_local_backup_at", 0L);
        }

        void setLastLocalBackupAt(long ts) {
            sp.edit().putLong("last_local_backup_at", ts).apply();
        }

        public String lastBackupHash() {
            return sp.getString("last_backup_hash", "");
        }

        /** 远程完整相对路径：目录 + 文件名 */
        public String remotePath() {
            String dir = remoteDir();
            if (dir.isEmpty()) {
                return fileName();
            }
            if (!dir.endsWith("/")) {
                dir = dir + "/";
            }
            return dir + fileName();
        }

        public boolean isConfigured() {
            return !url().isEmpty();
        }

        public void save(boolean enabled, String url, String user, String pass,
                         String remoteDir, String fileName, int intervalDays, boolean insecureTls) {
            // 备份目标（地址/目录/文件名）变了就清空哈希，确保新目标会被重新上传一次
            boolean destChanged =
                    !url().equals(url == null ? "" : url.trim())
                            || !remoteDir().equals(remoteDir == null ? "" : remoteDir.trim())
                            || !fileName().equals(fileName == null ? "" : fileName.trim());
            SharedPreferences.Editor e = sp.edit()
                    .putBoolean("enabled", enabled)
                    .putString("url", url == null ? "" : url.trim())
                    .putString("user", user == null ? "" : user)
                    .putString("pass", pass == null ? "" : pass)
                    .putString("remote_dir", remoteDir == null ? "" : remoteDir.trim())
                    .putString("file_name", fileName == null ? "" : fileName.trim())
                    .putInt("interval_days", intervalDays)
                    .putBoolean("insecure_tls", insecureTls);
            if (destChanged) {
                e.putString("last_backup_hash", "");
            }
            e.apply();
        }

        void setLastBackup(long ts, String hash) {
            sp.edit()
                    .putLong("last_backup_at", ts)
                    .putString("last_backup_hash", hash == null ? "" : hash)
                    .apply();
        }
    }
}
