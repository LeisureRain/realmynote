package com.romp.realmynote;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 日期显示与导出格式 */
public class DateFmt {

    /** 界面显示：2026年6月11日 星期四 09:30（星期固定中文，与全中文界面一致） */
    public static String display(long millis) {
        return new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm", Locale.CHINA)
                .format(new Date(millis));
    }

    /** 导出格式：2026-06-11 09:30:00 */
    public static String export(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new Date(millis));
    }
}
