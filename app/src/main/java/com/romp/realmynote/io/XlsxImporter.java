package com.romp.realmynote.io;

import android.util.Xml;

import com.romp.realmynote.DateFmt;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 轻量 .xlsx 解析器（不依赖 Apache POI）。
 * .xlsx 本质是 ZIP 包：读取 xl/sharedStrings.xml（共享字符串表）
 * 和第一张工作表，只取 A 列（时间）、B 列（内容）。
 * 不支持老式二进制 .xls。
 */
public class XlsxImporter {

    public static ImportResult parse(byte[] data) throws Exception {
        byte[] sharedXml = null;
        TreeMap<String, byte[]> sheets = new TreeMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if ("xl/sharedStrings.xml".equals(name)) {
                    sharedXml = readAll(zis);
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    sheets.put(name, readAll(zis));
                }
            }
        }
        if (sheets.isEmpty()) {
            throw new IOException("不是有效的 .xlsx 文件（找不到工作表）");
        }
        byte[] sheetXml = sheets.containsKey("xl/worksheets/sheet1.xml")
                ? sheets.get("xl/worksheets/sheet1.xml")
                : sheets.firstEntry().getValue();
        List<String> shared = sharedXml != null
                ? parseSharedStrings(sharedXml)
                : new ArrayList<String>();
        List<String[]> rows = parseSheet(sheetXml, shared);
        return ImportResult.fromRows(rows);
    }

    /** 共享字符串表：每个 <si> 内所有 <t> 文本拼接（兼容富文本分段） */
    private static List<String> parseSharedStrings(byte[] xml) throws Exception {
        List<String> result = new ArrayList<>();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new ByteArrayInputStream(xml), null);
        StringBuilder cur = null;
        boolean inT = false;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                if ("si".equals(p.getName())) {
                    cur = new StringBuilder();
                } else if ("t".equals(p.getName())) {
                    inT = true;
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inT && cur != null) {
                    cur.append(p.getText());
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("t".equals(p.getName())) {
                    inT = false;
                } else if ("si".equals(p.getName()) && cur != null) {
                    result.add(cur.toString());
                    cur = null;
                }
            }
        }
        return result;
    }

    private static List<String[]> parseSheet(byte[] xml, List<String> shared) throws Exception {
        List<String[]> rows = new ArrayList<>();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new ByteArrayInputStream(xml), null);
        String colA = null;
        String colB = null;
        String curCol = null;
        String curType = null;
        StringBuilder curVal = null;
        boolean inV = false;
        boolean inT = false;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                String tag = p.getName();
                if ("row".equals(tag)) {
                    colA = null;
                    colB = null;
                } else if ("c".equals(tag)) {
                    String r = p.getAttributeValue(null, "r");
                    curCol = r == null ? null : r.replaceAll("\\d", "");
                    curType = p.getAttributeValue(null, "t");
                    curVal = new StringBuilder();
                } else if ("v".equals(tag)) {
                    inV = true;
                } else if ("t".equals(tag)) {
                    inT = true;   // inlineStr 单元格的 <is><t>
                }
            } else if (ev == XmlPullParser.TEXT) {
                if ((inV || inT) && curVal != null) {
                    curVal.append(p.getText());
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String tag = p.getName();
                if ("v".equals(tag)) {
                    inV = false;
                } else if ("t".equals(tag)) {
                    inT = false;
                } else if ("c".equals(tag)) {
                    if (curVal != null && ("A".equals(curCol) || "B".equals(curCol))) {
                        String textVal = cellText(curVal.toString(), curType, shared,
                                "A".equals(curCol));
                        if ("A".equals(curCol)) {
                            colA = textVal;
                        } else {
                            colB = textVal;
                        }
                    }
                    curCol = null;
                    curType = null;
                    curVal = null;
                } else if ("row".equals(tag)) {
                    if (colA != null || colB != null) {
                        rows.add(new String[]{
                                colA == null ? "" : colA,
                                colB == null ? "" : colB});
                    }
                }
            }
        }
        return rows;
    }

    /** 单元格原始值 → 文本。共享字符串查表；时间列的数字尝试按 Excel 序列日期转换 */
    private static String cellText(String raw, String type, List<String> shared,
                                   boolean isTimeColumn) {
        if ("s".equals(type)) {
            try {
                int idx = Integer.parseInt(raw.trim());
                if (idx >= 0 && idx < shared.size()) {
                    return shared.get(idx);
                }
            } catch (NumberFormatException ignored) {
            }
            return "";
        }
        if (type == null || "n".equals(type)) {
            if (isTimeColumn) {
                try {
                    double d = Double.parseDouble(raw.trim());
                    Long millis = DateParser.fromExcelSerial(d);
                    if (millis != null) {
                        return DateFmt.export(millis);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return raw;
        }
        return raw;   // "str"（公式结果）、"inlineStr" 等
    }

    private static byte[] readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
