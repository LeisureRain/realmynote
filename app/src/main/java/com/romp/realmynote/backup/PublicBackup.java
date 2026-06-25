package com.romp.realmynote.backup;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * 把备份写到「公共下载目录」Download/RealMyNote/backup.json：文件 App 可见，
 * 且 App 卸载 / 清除数据都不会删除——作为防卸载的本地保险。
 *
 * <ul>
 *   <li>Android 10+（API 29）：走 MediaStore，无需任何存储权限。</li>
 *   <li>Android 9 及以下：直接写公共目录，需 WRITE_EXTERNAL_STORAGE（已授予才写）。</li>
 * </ul>
 */
public final class PublicBackup {

    public static final String DIR_NAME = "RealMyNote";
    public static final String FILE_NAME = "backup.json";
    /** MediaStore 相对路径：Download/RealMyNote */
    private static final String RELATIVE_PATH = Environment.DIRECTORY_DOWNLOADS + "/" + DIR_NAME;

    private PublicBackup() {
    }

    /** 面向用户的可读路径，用于在设置页展示。 */
    public static String displayPath() {
        return Environment.DIRECTORY_DOWNLOADS + "/" + DIR_NAME + "/" + FILE_NAME;
    }

    /** 是否能在当前系统/权限下写公共目录（API 29+ 恒为 true）。 */
    public static boolean isWritable(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return true;
        }
        return ContextCompat.checkSelfPermission(ctx,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** 覆盖写入公共备份文件。失败抛异常，调用方自行决定是否忽略。 */
    public static void write(Context ctx, byte[] data) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeViaMediaStore(ctx, data);
        } else {
            writeLegacy(ctx, data);
        }
    }

    private static void writeViaMediaStore(Context ctx, byte[] data) throws Exception {
        ContentResolver resolver = ctx.getContentResolver();
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        Uri target = findExisting(resolver, collection);
        if (target == null) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
            values.put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH);
            target = resolver.insert(collection, values);
        }
        if (target == null) {
            throw new Exception("无法创建公共备份文件");
        }
        try (OutputStream os = resolver.openOutputStream(target, "wt")) {
            if (os == null) {
                throw new Exception("无法打开公共备份文件");
            }
            os.write(data);
            os.flush();
        }
    }

    /** 按相对路径 + 文件名查已存在的条目，避免每次新建产生 backup (1).json 这种副本。 */
    private static Uri findExisting(ContentResolver resolver, Uri collection) {
        String selection = MediaStore.Downloads.RELATIVE_PATH + "=? AND "
                + MediaStore.Downloads.DISPLAY_NAME + "=?";
        // MediaStore 存储的相对路径带尾部斜杠
        String[] args = {RELATIVE_PATH + "/", FILE_NAME};
        try (Cursor c = resolver.query(collection,
                new String[]{MediaStore.Downloads._ID}, selection, args, null)) {
            if (c != null && c.moveToFirst()) {
                return ContentUris.withAppendedId(collection, c.getLong(0));
            }
        } catch (Exception ignored) {
            // 查询失败则当作不存在，走新建
        }
        return null;
    }

    private static void writeLegacy(Context ctx, byte[] data) throws Exception {
        if (ContextCompat.checkSelfPermission(ctx,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            throw new Exception("缺少存储权限，无法写入公共目录");
        }
        File dir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new Exception("无法创建目录 " + dir.getAbsolutePath());
        }
        File f = new File(dir, FILE_NAME);
        try (OutputStream os = new FileOutputStream(f)) {
            os.write(data);
            os.flush();
        }
    }
}
