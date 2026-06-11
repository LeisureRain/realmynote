package com.romp.realmynote.data;

/** 一条笔记：只有创建时间和文本内容两个核心字段 */
public class Note {
    public long id;
    public long createdAt;   // epoch 毫秒
    public long updatedAt;   // epoch 毫秒
    public String content;

    public Note() {
    }

    public Note(long id, long createdAt, long updatedAt, String content) {
        this.id = id;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.content = content;
    }
}
