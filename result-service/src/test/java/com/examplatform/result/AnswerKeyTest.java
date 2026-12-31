package com.examplatform.result;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Grading rules. */
class AnswerKeyTest {

    private final UUID question1 = UUID.randomUUID();
    private final UUID question2 = UUID.randomUUID();
    private final UUID right1 = UUID.randomUUID();
    private final UUID right2 = UUID.randomUUID();
    private final AnswerKey key = new AnswerKey(UUID.randomUUID(), UUID.randomUUID(), "Java", List.of(
            new KeyQuestion(question1, right1, 3), new KeyQuestion(question2, right2, 7)));

    @Test
    void allCorrectGivesTheMaximum() {
        assertThat(key.maxScore()).isEqualTo(10);
        assertThat(key.score(Map.of(question1, right1, question2, right2))).isEqualTo(10);
    }

    @Test
    void wrongAndMissingAnswersGiveZeroPoints() {
        assertThat(key.score(Map.of(question1, UUID.randomUUID(), question2, right2))).isEqualTo(7);
        assertThat(key.score(Map.of(question1, right1))).isEqualTo(3);
        assertThat(key.score(Map.of())).isZero();
    }

    @Test
    void aCorrectOptionOfAnotherQuestionDoesNotCount() {
        assertThat(key.score(Map.of(question1, right2, question2, right1))).isZero();
    }

    @Test
    void unknownQuestionsAreIgnored() {
        assertThat(key.score(Map.of(UUID.randomUUID(), right1, question1, right1))).isEqualTo(3);
    }
}
