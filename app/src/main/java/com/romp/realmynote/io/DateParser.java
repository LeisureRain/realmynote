package com.romp.realmynote.io;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** 多格式时间解析：支持常见文本日期、epoch 时间戳、Excel 序列日期 */
public class DateParser {

    private static final String[] PATTERNS = {
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd",
            "yyyy/M/d HH:mm:ss", "yyyy/M/d HH:mm", "yyyy/M/d",
            "yyyy.M.d HH:mm:ss", "yyyy.M.d",
            "yyyy年M月d日 HH:mm:ss", "yyyy年M月d日 HH:mm", "yyyy年M月d日",
            "yyyyMMdd"
    };

    /** 解析失败返回 null */
    public static Long parse(String s) {
        if (s == null) {
            return null;
        }
        s = s.trim();
        if (s.isEmpty()) {
            return null;
        }
        // 纯数字：按 epoch 时间戳处理
        if (s.matches("\\d{12,13}")) {
            return Long.parseLong(s);            // 毫秒
        }
        if (s.matches("\\d{9,10}")) {
            return Long.parseLong(s) * 1000L;    // 秒
        }
        for (String pattern : PATTERNS) {
            SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
            f.setLenient(false);
            ParsePosition pos = new ParsePosition(0);
            Date d = f.parse(s, pos);
            if (d != null && pos.getIndex() == s.length()) {
                return d.getTime();
            }
        }
        return null;
    }

    /**
     * Excel 序列日期（自 1899-12-30 起的天数，小数部分为时刻）转 epoch 毫秒。
     * 超出 1902–2119 年的合理范围返回 null（避免把普通数字误判为日期）。
     */
    public static Long fromExcelSerial(double serial) {
        if (serial < 1000 || serial > 80000) {
            return null;
        }
        long days = (long) Math.floor(serial);
        double frac = serial - days;
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(1899, Calendar.DECEMBER, 30, 0, 0, 0);
        cal.add(Calendar.DAY_OF_MONTH, (int) days);
        return cal.getTimeInMillis() + Math.round(frac * 86400000.0);
    }
}
