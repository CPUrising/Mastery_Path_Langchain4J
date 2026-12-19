package com.masterypath.learning.outline.draft.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "outline_draft_step")
@Getter
@Setter
@NoArgsConstructor
public class OutlineDraftStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String runId;

    @Column(nullable = false)
    private int stepIndex;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutlineDraftStepType type;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    @Column(nullable = false)
    private String createdAt;

    public static OutlineDraftStep of(String runId, int stepIndex, OutlineDraftStepType type,
                                      String title, String content) {
        OutlineDraftStep step = new OutlineDraftStep();
        step.runId = runId;
        step.stepIndex = stepIndex;
        step.type = type;
        step.title = title;
        step.content = content;
        step.createdAt = Instant.now().toString();
        return step;
    }
}
