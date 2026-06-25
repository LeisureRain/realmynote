package com.romp.realmynote.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class NoteDbHelper extends SQLiteOpenHelper {
    public static final String DB_NAME = "notes.db";
    // v2：新增 backup_log 表（云备份结果记录）
    public static final int DB_VERSION = 2;

    public NoteDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL, " +
                "content TEXT NOT NULL)");
        db.execSQL("CREATE INDEX idx_notes_created_at ON notes(created_at)");
        createBackupLog(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1 -> v2：仅新增 backup_log 表，notes 表及其数据保持不动
        if (oldVersion < 2) {
            createBackupLog(db);
        }
    }

    private void createBackupLog(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS backup_log (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "ts INTEGER NOT NULL, " +
                "type TEXT NOT NULL, " +
                "status TEXT NOT NULL, " +
                "message TEXT, " +
                "note_count INTEGER NOT NULL DEFAULT 0)");
    }
}
