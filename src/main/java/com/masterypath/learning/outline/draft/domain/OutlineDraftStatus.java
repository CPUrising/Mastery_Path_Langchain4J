package com.masterypath.learning.outline.draft.domain;

public enum OutlineDraftStatus {
    RUNNING,
    WAITING_ANSWER,
    WAITING_REVIEW,
    COMPLETED,
    STOPPED,
    FAILED;

    public boolean isTerminal() {
        return this == COMPLETED || this == STOPPED || this == FAILED;
    }
}
