package com.romp.realmynote.io;

import com.romp.realmynote.data.Note;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** JSON 导入：支持本 App 的导出格式，也兼容顶层直接是数组的结构 */
public class JsonImporter {

    public static ImportResult parse(byte[] data) throws Exception {
        String text = new String(data, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == (char) 0xFEFF) {
            text = text.substring(1);
        }
        Object parsed = new JSONTokener(text).nextValue();
        JSONArray arr;
        if (parsed instanceof JSONObject) {
            arr = ((JSONObject) parsed).optJSONArray("notes");
            if (arr == null) {
                throw new IOException("JSON 中找不到 notes 数组");
            }
        } else if (parsed instanceof JSONArray) {
            arr = (JSONArray) parsed;
        } else {
            throw new IOException("无法识别的 JSON 结构");
        }

        List<Note> notes = new ArrayList<>();
        int fallback = 0;
        long now = System.currentTimeMillis();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String content = o.optString("content", "");
            if (content.trim().isEmpty()) {
                continue;
            }
            Long t = null;
            Object rawTime = o.opt("createdAt");
            if (rawTime instanceof Number) {
                long v = ((Number) rawTime).longValue();
                t = v < 100000000000L ? v * 1000L : v;   // 秒 / 毫秒时间戳
            } else if (rawTime instanceof String) {
                t = DateParser.parse((String) rawTime);
            }
            if (t == null) {
                fallback++;
                t = now;
            }
            notes.add(new Note(0, t, t, content));
        }
        return new ImportResult(notes, fallback);
    }
}
