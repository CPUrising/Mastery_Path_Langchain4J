package com.masterypath.coach.domain;

import com.masterypath.coach.domain.CoachStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "coach_run")
@Getter
@Setter
@NoArgsConstructor
public class CoachRun {

    @Id
    private String id;

    @Column(nullable = false)
    private String pathId;

    @Column(nullable = false)
    private String knowledgePointId;

    @Column(nullable = false)
    private String sessionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CoachStatus status;

    @Column(nullable = false)
    private String goal;

    @Column(nullable = false)
    private double masteryStart;

    @Column(nullable = false)
    private double masteryTarget;

    @Column(nullable = false)
    private int stepCount;

    @Column(nullable = false)
    private int maxSteps;

    @Column(nullable = false)
    private int consecutiveFailures;

    private String pendingQuestionId;

    private String stopReason;

    @Column(nullable = false)
    private String createdAt;

    @Column(nullable = false)
    private String updatedAt;

    public boolean isReview() {
        return masteryStart >= masteryTarget;
    }

    public static CoachRun create(String pathId, String knowledgePointId, String sessionId,
                                  String goal, double masteryStart, double masteryTarget,
                                  int maxSteps) {
        CoachRun run = new CoachRun();
        run.id = UUID.randomUUID().toString();
        run.pathId = pathId;
        run.knowledgePointId = knowledgePointId;
        run.sessionId = sessionId;
        run.status = CoachStatus.RUNNING;
        run.goal = goal;
        run.masteryStart = masteryStart;
        run.masteryTarget = masteryTarget;
        run.stepCount = 0;
        run.maxSteps = maxSteps;
        run.consecutiveFailures = 0;
        String now = Instant.now().toString();
        run.createdAt = now;
        run.updatedAt = now;
        return run;
    }
}
