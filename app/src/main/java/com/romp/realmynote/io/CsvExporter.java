package com.romp.realmynote.io;

import com.romp.realmynote.DateFmt;
import com.romp.realmynote.data.Note;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 导出为 CSV（UTF-8 带 BOM，Excel 双击打开不乱码） */
public class CsvExporter {

    public static void export(List<Note> notes, OutputStream os) throws IOException {
        os.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        Writer w = new OutputStreamWriter(os, StandardCharsets.UTF_8);
        w.write("创建时间,内容\r\n");
        for (Note n : notes) {
            w.write(escape(DateFmt.export(n.createdAt)));
            w.write(',');
            w.write(escape(n.content));
            w.write("\r\n");
        }
        w.flush();
    }

    private static String escape(String s) {
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
