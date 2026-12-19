package com.masterypath.learning.grading;

public record GradingDecision(String result, String reason, String grader) {

    public GradingDecision(String result, String reason) {
        this(result, reason, "engine");
    }

    public boolean isGraded() {
        return !"ungraded".equals(result);
    }

    public String feedback() {
        return "model".equals(grader) ? reason : null;
    }

    static GradingDecision fromModel(String result, String feedback) {
        return new GradingDecision(result, feedback, "model");
    }

    public static GradingDecision ungraded(String reason) {
        return new GradingDecision("ungraded", reason);
    }
}
