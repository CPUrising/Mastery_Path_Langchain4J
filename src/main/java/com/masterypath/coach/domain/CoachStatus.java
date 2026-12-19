package com.masterypath.coach.domain;

public enum CoachStatus {
    RUNNING,
    WAITING_ANSWER,
    WAITING_REVIEW,
    COMPLETED,
    STOPPED,
    FAILED;

    /** 终态：不会再被推进。 */
    public boolean isTerminal() {
        return this == COMPLETED || this == STOPPED || this == FAILED;
    }
}
