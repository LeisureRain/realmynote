package com.romp.realmynote.data;

/** 一次云备份尝试的结果记录（持久化到本地库 backup_log 表）。 */
public class BackupLog {
    public final long id;
    /** 发生时间（epoch 毫秒） */
    public final long ts;
    /** 触发类型："manual" / "auto" */
    public final String type;
    /** 结果："ok" / "fail" */
    public final String status;
    /** 面向用户的说明：成功为条数提示，失败为原因 */
    public final String message;
    /** 本次备份涉及的笔记条数 */
    public final int noteCount;

    public BackupLog(long id, long ts, String type, String status, String message, int noteCount) {
        this.id = id;
        this.ts = ts;
        this.type = type;
        this.status = status;
        this.message = message;
        this.noteCount = noteCount;
    }

    public boolean isOk() {
        return "ok".equals(status);
    }
}
