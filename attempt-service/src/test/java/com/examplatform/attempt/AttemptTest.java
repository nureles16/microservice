package com.examplatform.attempt;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Time limit rules. */
class AttemptTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant DEADLINE = START.plus(Duration.ofMinutes(30));

    private final UUID question = UUID.randomUUID();
    private final UUID option = UUID.randomUUID();
    private final Attempt attempt = new Attempt(UUID.randomUUID(), UUID.randomUUID(), START, Duration.ofMinutes(30));

    @Test
    void answerIsAcceptedUntilJustBeforeTheDeadline() {
        attempt.saveAnswer(question, option, DEADLINE.minusMillis(1));
        assertThat(attempt.getAnswers()).isEqualTo(Map.of(question, option));
    }

    @Test
    void answerIsRejectedAtTheDeadline() {
        assertThatExceptionOfType(AttemptStateException.class)
                .isThrownBy(() -> attempt.saveAnswer(question, option, DEADLINE));
        assertThat(attempt.getAnswers()).isEmpty();
    }

    @Test
    void answerIsRejectedAfterSubmit() {
        attempt.submit(START.plusSeconds(60));
        assertThatExceptionOfType(AttemptStateException.class)
                .isThrownBy(() -> attempt.saveAnswer(question, option, START.plusSeconds(61)));
    }

    @Test
    void anAnswerCanBeChanged() {
        UUID better = UUID.randomUUID();
        attempt.saveAnswer(question, option, START);
        attempt.saveAnswer(question, better, START);
        assertThat(attempt.getAnswers()).isEqualTo(Map.of(question, better));
    }

    @Test
    void lateSubmitGetsTheDeadlineAsItsTime() {
        assertThat(attempt.submit(DEADLINE.plusSeconds(100))).isTrue();
        assertThat(attempt.getSubmittedAt()).isEqualTo(DEADLINE);
    }

    @Test
    void secondSubmitChangesNothing() {
        assertThat(attempt.submit(START.plusSeconds(1))).isTrue();
        assertThat(attempt.submit(START.plusSeconds(2))).isFalse();
        assertThat(attempt.getSubmittedAt()).isEqualTo(START.plusSeconds(1));
    }
}
