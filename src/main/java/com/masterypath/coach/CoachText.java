package com.masterypath.coach;

import java.time.Instant;
import java.util.Locale;

/** 教练模块的纯格式化工具，不依赖 Spring，也不碰数据库。 */
public final class CoachText {

    private CoachText() {
    }

    /** 统一使用 ISO-8601 字符串存时间，和现有实体保持一致。 */
    public static String now() {
        return Instant.now().toString();
    }

    /** 0.0–1.0 的掌握度转成 0–100 的整数。 */
    public static int pct(double value) {
        return (int) Math.round(Math.max(0, Math.min(1, value)) * 100);
    }

    /** 把判分结果映射成前端配色 tone。 */
    public static String toneOf(String result) {
        return switch (result == null ? "" : result.toLowerCase(Locale.ROOT)) {
            case "correct" -> "correct";
            case "partial" -> "partial";
            default -> "incorrect";
        };
    }

    /** 依次取第一个非空字符串，用作兜底文案。 */
    public static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    /** 截断长文本，避免把过长的历史塞进 prompt。 */
    public static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.strip();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
