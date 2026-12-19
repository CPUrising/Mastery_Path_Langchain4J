package com.masterypath.learning.policy;

/**
 * 掌握度更新规则（纯函数）。
 *
 * <p>答对 +0.2，答错 -0.1，达到 0.8 视为掌握。部分正确只推进到练习阶段上限。
 */
public final class MasteryPolicy {

    public static final double PASS_THRESHOLD = 0.8;
    public static final double CORRECT_GAIN = 0.2;
    public static final double INCORRECT_LOSS = 0.1;
    private static final double PARTIAL_GAIN = 0.1;
    private static final double PARTIAL_LIMIT = 0.75;

    public record Update(double mastery, boolean mastered) {
    }

    private MasteryPolicy() {
    }

    public static Update apply(double currentMastery, String result) {
        double next = switch (result) {
            case "correct" -> Math.min(1.0, currentMastery + CORRECT_GAIN);
            case "partial" -> Math.max(currentMastery, Math.min(PARTIAL_LIMIT, currentMastery + PARTIAL_GAIN));
            case "incorrect" -> Math.max(0.0, currentMastery - INCORRECT_LOSS);
            default -> currentMastery;
        };
        // 消除多次加减后 0.7999999999999999 这样的阈值误差。
        next = Math.round(next * 1_000_000) / 1_000_000.0;
        return new Update(next, next >= PASS_THRESHOLD);
    }
}
