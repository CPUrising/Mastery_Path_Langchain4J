package com.masterypath.learning.policy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * SM-2 风格的复习排期（纯函数）。
 *
 * <p>把判分结果映射为 SM-2 的质量分：correct=5、partial=3、incorrect=2。
 * 连续通过时间隔按 1 天 → 6 天 → 间隔 × 难度系数推进；答错重置连续次数，
 * 并在 10 分钟后快速复习。难度系数下限 1.3，间隔上限 365 天。
 */
public final class ReviewScheduler {

    public static final int FIRST_INTERVAL_DAYS = 1;
    public static final int SECOND_INTERVAL_DAYS = 6;
    public static final int MAX_INTERVAL_DAYS = 365;
    public static final int FAIL_REVIEW_MINUTES = 10;
    public static final double DEFAULT_EASE_FACTOR = 2.5;
    public static final double MIN_EASE_FACTOR = 1.3;

    public record Schedule(double easeFactor, int intervalDays, int repetitions,
                           String reviewDueAt) {
    }

    private ReviewScheduler() {
    }

    /** 未掌握时没有排期。首次掌握或重新达标时从第一天开始，忽略旧版遗留的练习次数。 */
    public static Schedule afterAttempt(boolean wasMastered, boolean mastered, Schedule previous,
                                        String result, Instant now) {
        if (!mastered) return new Schedule(DEFAULT_EASE_FACTOR, 0, 0, null);
        if (!wasMastered || previous.reviewDueAt() == null) {
            return afterAttempt(DEFAULT_EASE_FACTOR, 0, 0, result, now);
        }
        return afterAttempt(previous.easeFactor(), previous.intervalDays(), previous.repetitions(), result, now);
    }

    public static Schedule afterAttempt(double currentEaseFactor, int currentIntervalDays,
                                        int currentRepetitions, String result, Instant now) {
        int quality = qualityOf(result);
        double baseEase = currentEaseFactor > 0 ? currentEaseFactor : DEFAULT_EASE_FACTOR;
        double ease = Math.max(MIN_EASE_FACTOR, baseEase + easeDelta(quality));

        if (quality < 3) {
            return new Schedule(ease, 0, 0,
                    now.plus(FAIL_REVIEW_MINUTES, ChronoUnit.MINUTES).toString());
        }

        int repetitions = Math.max(0, currentRepetitions) + 1;
        int interval;
        if (repetitions == 1) {
            interval = FIRST_INTERVAL_DAYS;
        } else if (repetitions == 2) {
            interval = SECOND_INTERVAL_DAYS;
        } else {
            int baseInterval = currentIntervalDays > 0
                    ? currentIntervalDays : SECOND_INTERVAL_DAYS;
            interval = (int) Math.min(MAX_INTERVAL_DAYS,
                    Math.round(baseInterval * ease));
        }
        return new Schedule(ease, interval, repetitions,
                now.plus(interval, ChronoUnit.DAYS).toString());
    }

    private static int qualityOf(String result) {
        return switch (result) {
            case "correct" -> 5;
            case "partial" -> 3;
            case "incorrect" -> 2;
            default -> 0;
        };
    }

    /** SM-2 的难度系数更新公式。 */
    private static double easeDelta(int quality) {
        int diff = 5 - quality;
        return 0.1 - diff * (0.08 + diff * 0.02);
    }

    /** ISO 时间的小数秒位数可能不同，按实际时刻比较。 */
    public static boolean isDue(String reviewDueAt, Instant now) {
        return reviewDueAt != null && !reviewDueAt.isBlank()
                && !Instant.parse(reviewDueAt).isAfter(now);
    }
}
