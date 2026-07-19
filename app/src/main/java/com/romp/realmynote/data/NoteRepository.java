package com.romp.realmynote.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.romp.realmynote.backup.BackupManager;

import java.util.ArrayList;
import java.util.List;

public class NoteRepository {
    private static NoteRepository instance;
    private final NoteDbHelper helper;
    private final Context appContext;

    public static synchronized NoteRepository get(Context context) {
        if (instance == null) {
            instance = new NoteRepository(context.getApplicationContext());
        }
        return instance;
    }

    private NoteRepository(Context context) {
        appContext = context;
        helper = new NoteDbHelper(context);
    }

    /** 全部笔记，按创建时间倒序（导出用；列表展示走 getPage） */
    public List<Note> getAll() {
        List<Note> notes = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.query("notes", null, null, null, null, null,
                "created_at DESC, id DESC")) {
            while (c.moveToNext()) {
                notes.add(fromCursor(c));
            }
        }
        return notes;
    }

    /** 分页查询，按创建时间倒序；offset 从 0 开始 */
    public List<Note> getPage(int limit, int offset) {
        List<Note> notes = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.query("notes", null, null, null, null, null,
                "created_at DESC, id DESC", offset + "," + limit)) {
            while (c.moveToNext()) {
                notes.add(fromCursor(c));
            }
        }
        return notes;
    }

    public List<Note> searchPage(String keyword, int limit, int offset) {
        List<Note> notes = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        String pattern = "%" + escapeLike(keyword) + "%";
        try (Cursor c = db.query("notes", null, "content LIKE ? ESCAPE '\\'",
                new String[]{pattern}, null, null,
                "created_at DESC, id DESC", offset + "," + limit)) {
            while (c.moveToNext()) {
                notes.add(fromCursor(c));
            }
        }
        return notes;
    }

    public Note getById(long id) {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.query("notes", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public long insert(Note note) {
        long id = helper.getWritableDatabase().insert("notes", null, toValues(note));
        note.id = id;
        BackupManager.onDataChanged(appContext);
        return id;
    }

    public void update(Note note) {
        helper.getWritableDatabase().update("notes", toValues(note), "id=?",
                new String[]{String.valueOf(note.id)});
        BackupManager.onDataChanged(appContext);
    }

    public void delete(long id) {
        helper.getWritableDatabase().delete("notes", "id=?",
                new String[]{String.valueOf(id)});
        BackupManager.onDataChanged(appContext);
    }

    /**
     * 批量导入（单事务）。created_at 与 content 完全相同的记录视为重复并跳过。
     *
     * @return int[]{新增条数, 跳过的重复条数}
     */
    public int[] bulkInsert(List<Note> notes) {
        SQLiteDatabase db = helper.getWritableDatabase();
        int inserted = 0;
        int skipped = 0;
        db.beginTransaction();
        try {
            for (Note n : notes) {
                if (exists(db, n)) {
                    skipped++;
                    continue;
                }
                db.insert("notes", null, toValues(n));
                inserted++;
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (inserted > 0) {
            BackupManager.onDataChanged(appContext);
        }
        return new int[]{inserted, skipped};
    }

    private boolean exists(SQLiteDatabase db, Note n) {
        try (Cursor c = db.query("notes", new String[]{"id"},
                "created_at=? AND content=?",
                new String[]{String.valueOf(n.createdAt), n.content},
                null, null, null, "1")) {
            return c.moveToFirst();
        }
    }

    private static ContentValues toValues(Note n) {
        ContentValues v = new ContentValues();
        v.put("created_at", n.createdAt);
        v.put("updated_at", n.updatedAt);
        v.put("content", n.content);
        return v;
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private static Note fromCursor(Cursor c) {
        return new Note(
                c.getLong(c.getColumnIndexOrThrow("id")),
                c.getLong(c.getColumnIndexOrThrow("created_at")),
                c.getLong(c.getColumnIndexOrThrow("updated_at")),
                c.getString(c.getColumnIndexOrThrow("content")));
    }

    // ---------- 云备份记录 backup_log ----------

    public void insertBackupLog(long ts, String type, String status, String message, int noteCount) {
        ContentValues v = new ContentValues();
        v.put("ts", ts);
        v.put("type", type);
        v.put("status", status);
        v.put("message", message);
        v.put("note_count", noteCount);
        helper.getWritableDatabase().insert("backup_log", null, v);
    }

    /** 最近一条备份记录，无则返回 null（设置页只展示上一次结果）。 */
    public BackupLog getLastBackupLog() {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.query("backup_log", null, null, null, null, null,
                "ts DESC, id DESC", "1")) {
            if (c.moveToFirst()) {
                return new BackupLog(
                        c.getLong(c.getColumnIndexOrThrow("id")),
                        c.getLong(c.getColumnIndexOrThrow("ts")),
                        c.getString(c.getColumnIndexOrThrow("type")),
                        c.getString(c.getColumnIndexOrThrow("status")),
                        c.getString(c.getColumnIndexOrThrow("message")),
                        c.getInt(c.getColumnIndexOrThrow("note_count")));
            }
        }
        return null;
    }
}
