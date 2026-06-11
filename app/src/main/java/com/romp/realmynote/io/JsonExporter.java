package com.romp.realmynote.io;

import com.romp.realmynote.DateFmt;
import com.romp.realmynote.data.Note;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 导出为 JSON（完整备份格式，可重新导入） */
public class JsonExporter {

    public static void export(List<Note> notes, OutputStream os) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "realmynote");
        root.put("version", 1);
        root.put("exportedAt", DateFmt.export(System.currentTimeMillis()));
        JSONArray arr = new JSONArray();
        for (Note n : notes) {
            JSONObject o = new JSONObject();
            o.put("createdAt", DateFmt.export(n.createdAt));
            o.put("content", n.content);
            arr.put(o);
        }
        root.put("notes", arr);
        os.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
        os.flush();
    }
}
