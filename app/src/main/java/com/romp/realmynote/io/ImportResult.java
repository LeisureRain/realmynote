package com.romp.realmynote.io;

import com.romp.realmynote.data.Note;

import java.util.ArrayList;
import java.util.List;

/** 导入解析结果 */
public class ImportResult {
    public final List<Note> notes;
    /** 时间无法识别、回退为当前时间的条数 */
    public final int dateFallbackCount;

    public ImportResult(List<Note> notes, int dateFallbackCount) {
        this.notes = notes;
        this.dateFallbackCount = dateFallbackCount;
    }

    /**
     * 把「时间文本 + 内容」的行数据转为笔记列表。
     * 规则：内容为空的行跳过；首行时间解析失败视为表头跳过；
     * 其余时间解析失败的行使用当前时间并计数。
     */
    public static ImportResult fromRows(List<String[]> rows) {
        List<Note> notes = new ArrayList<>();
        int fallback = 0;
        boolean firstRow = true;
        long now = System.currentTimeMillis();
        for (String[] row : rows) {
            String timeText = row.length > 0 && row[0] != null ? row[0].trim() : "";
            String content = row.length > 1 && row[1] != null ? row[1] : "";
            if (content.trim().isEmpty()) {
                firstRow = false;
                continue;
            }
            Long t = DateParser.parse(timeText);
            if (t == null && firstRow) {
                firstRow = false;
                continue;   // 表头行
            }
            firstRow = false;
            if (t == null) {
                fallback++;
                t = now;
            }
            notes.add(new Note(0, t, t, content));
        }
        return new ImportResult(notes, fallback);
    }
}
