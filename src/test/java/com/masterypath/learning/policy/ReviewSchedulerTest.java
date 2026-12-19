package com.masterypath.learning.policy;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ReviewSchedulerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void masteryDeterminesWhetherAnIncorrectAnswerKeepsAReview() {
        var previous = new ReviewScheduler.Schedule(2.7, 6, 2, NOW.toString());
        var atThreshold = MasteryPolicy.apply(0.9, "incorrect");
        assertThat(atThreshold.mastered()).isTrue();
        var quick = ReviewScheduler.afterAttempt(true, atThreshold.mastered(), previous, "incorrect", NOW);
        assertThat(quick.reviewDueAt()).isEqualTo(NOW.plus(10, ChronoUnit.MINUTES).toString());

        var below = MasteryPolicy.apply(atThreshold.mastery(), "incorrect");
        assertThat(below.mastered()).isFalse();
        var cleared = ReviewScheduler.afterAttempt(true, below.mastered(), quick, "incorrect", NOW);
        assertThat(cleared.reviewDueAt()).isNull();
        assertThat(cleared.repetitions()).isZero();
    }

    @Test
    void firstMasteryIgnoresOldPracticeIntervals() {
        var legacy = new ReviewScheduler.Schedule(3.0, 60, 5, NOW.toString());
        var firstReview = ReviewScheduler.afterAttempt(false, true, legacy, "correct", NOW);
        assertThat(firstReview.intervalDays()).isOne();
        assertThat(firstReview.repetitions()).isOne();
        assertThat(ReviewScheduler.afterAttempt(true, true, firstReview, "correct", NOW).intervalDays()).isEqualTo(6);
    }

    @Test
    void firstCorrectSchedulesOneDay() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                ReviewScheduler.DEFAULT_EASE_FACTOR, 0, 0, "correct", NOW);

        assertThat(schedule.easeFactor()).isCloseTo(2.6, within(1e-9));
        assertThat(schedule.intervalDays()).isEqualTo(1);
        assertThat(schedule.repetitions()).isEqualTo(1);
        assertThat(schedule.reviewDueAt())
                .isEqualTo(NOW.plus(1, ChronoUnit.DAYS).toString());
    }

    @Test
    void secondCorrectSchedulesSixDays() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                2.6, 1, 1, "correct", NOW);

        assertThat(schedule.easeFactor()).isCloseTo(2.7, within(1e-9));
        assertThat(schedule.intervalDays()).isEqualTo(6);
        assertThat(schedule.repetitions()).isEqualTo(2);
    }

    @Test
    void laterCorrectGrowsIntervalByEaseFactor() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                2.7, 6, 2, "correct", NOW);

        assertThat(schedule.easeFactor()).isCloseTo(2.8, within(1e-9));
        assertThat(schedule.intervalDays()).isEqualTo(17); // round(6 * 2.8)
        assertThat(schedule.repetitions()).isEqualTo(3);
    }

    @Test
    void incorrectResetsAndSchedulesQuickReview() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                2.5, 17, 3, "incorrect", NOW);

        assertThat(schedule.easeFactor()).isCloseTo(2.18, within(1e-9));
        assertThat(schedule.intervalDays()).isZero();
        assertThat(schedule.repetitions()).isZero();
        assertThat(schedule.reviewDueAt())
                .isEqualTo(NOW.plus(10, ChronoUnit.MINUTES).toString());
    }

    @Test
    void easeFactorNeverDropsBelowFloor() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                ReviewScheduler.MIN_EASE_FACTOR, 1, 1, "incorrect", NOW);

        assertThat(schedule.easeFactor()).isEqualTo(ReviewScheduler.MIN_EASE_FACTOR);
    }

    @Test
    void partialCountsAsPassWithLowerEase() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                2.5, 0, 0, "partial", NOW);

        assertThat(schedule.easeFactor()).isCloseTo(2.36, within(1e-9));
        assertThat(schedule.intervalDays()).isEqualTo(1);
        assertThat(schedule.repetitions()).isEqualTo(1);
    }

    @Test
    void intervalIsCapped() {
        ReviewScheduler.Schedule schedule = ReviewScheduler.afterAttempt(
                2.8, ReviewScheduler.MAX_INTERVAL_DAYS, 5, "correct", NOW);

        assertThat(schedule.intervalDays()).isEqualTo(ReviewScheduler.MAX_INTERVAL_DAYS);
    }

    @Test
    void isDueComparesIsoTimestamps() {
        assertThat(ReviewScheduler.isDue(null, NOW)).isFalse();
        assertThat(ReviewScheduler.isDue("", NOW)).isFalse();
        assertThat(ReviewScheduler.isDue(
                NOW.plus(1, ChronoUnit.MINUTES).toString(), NOW)).isFalse();
        assertThat(ReviewScheduler.isDue(
                NOW.minus(1, ChronoUnit.MINUTES).toString(), NOW)).isTrue();
        assertThat(ReviewScheduler.isDue(NOW.toString(), NOW)).isTrue();
        assertThat(ReviewScheduler.isDue(NOW.plusMillis(1).toString(), NOW)).isFalse();
        assertThat(ReviewScheduler.isDue(NOW.toString(), NOW.plusMillis(1))).isTrue();
    }
}
