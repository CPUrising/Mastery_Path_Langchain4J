package com.masterypath.coach.domain;

import com.masterypath.coach.domain.CoachStepType;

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
@Table(name = "coach_step")
@Getter
@Setter
@NoArgsConstructor
public class CoachStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String runId;

    @Column(nullable = false)
    private int stepIndex;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CoachStepType type;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    private String tone;

    @Column(nullable = false)
    private String createdAt;

    public static CoachStep of(String runId, int stepIndex, CoachStepType type,
                               String title, String content, String tone) {
        CoachStep step = new CoachStep();
        step.runId = runId;
        step.stepIndex = stepIndex;
        step.type = type;
        step.title = title;
        step.content = content;
        step.tone = tone;
        step.createdAt = Instant.now().toString();
        return step;
    }
}
