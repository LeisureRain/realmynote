package com.romp.realmynote.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV 导入：两列（创建时间、内容），RFC 4180 风格解析，
 * 支持引号包裹、字段内换行/逗号；编码自动检测 UTF-8 / GBK。
 */
public class CsvImporter {

    public static ImportResult parse(byte[] data) throws IOException {
        String text = decode(data);
        List<String[]> rows = new ArrayList<>();
        for (List<String> r : parseCsv(text)) {
            rows.add(new String[]{
                    r.size() > 0 ? r.get(0) : "",
                    r.size() > 1 ? r.get(1) : ""});
        }
        return ImportResult.fromRows(rows);
    }

    /** UTF-8 BOM → UTF-8；否则严格按 UTF-8 解码，失败则按 GBK（中文 Excel 导出的 CSV 常见） */
    static String decode(byte[] data) {
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        try {
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return dec.decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("GBK"));
        }
    }

    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        int i = 0;
        int n = text.length();
        while (i < n) {
            char ch = text.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                        continue;
                    }
                    inQuotes = false;
                    i++;
                    continue;
                }
                field.append(ch);
                i++;
                continue;
            }
            if (ch == '"') {
                inQuotes = true;
                i++;
                continue;
            }
            if (ch == ',') {
                row.add(field.toString());
                field.setLength(0);
                i++;
                continue;
            }
            if (ch == '\r' || ch == '\n') {
                if (ch == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i++;
                }
                i++;
                row.add(field.toString());
                field.setLength(0);
                if (!isRowEmpty(row)) {
                    rows.add(new ArrayList<>(row));
                }
                row.clear();
                continue;
            }
            field.append(ch);
            i++;
        }
        row.add(field.toString());
        if (!isRowEmpty(row)) {
            rows.add(row);
        }
        return rows;
    }

    private static boolean isRowEmpty(List<String> row) {
        for (String f : row) {
            if (!f.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
