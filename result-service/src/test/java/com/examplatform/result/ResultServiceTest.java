package com.examplatform.result;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Permission rules. */
class ResultServiceTest {

    private final UUID examId = UUID.randomUUID();
    private final UUID attemptId = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID();
    private final ResultRepository results = mock(ResultRepository.class);
    private final AnswerKeyRepository answerKeys = mock(AnswerKeyRepository.class);
    private final ResultService service = new ResultService(results, answerKeys);

    @BeforeEach
    void setUp() {
        when(results.findById(attemptId)).thenReturn(Optional.of(
                new Result(attemptId, examId, student, Instant.now(), Map.of())));
        when(answerKeys.findById(examId)).thenReturn(Optional.of(
                new AnswerKey(examId, teacher, "Java", List.of())));
    }

    @Test
    void studentAndExamOwnerCanSeeAResult() {
        assertThat(service.getByAttempt(student, attemptId).attemptId()).isEqualTo(attemptId);
        assertThat(service.getByAttempt(teacher, attemptId).attemptId()).isEqualTo(attemptId);
    }

    @Test
    void nobodyElseCanSeeAResult() {
        assertStatus(HttpStatus.FORBIDDEN, () -> service.getByAttempt(UUID.randomUUID(), attemptId));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.findByExam(UUID.randomUUID(), examId));
    }

    @Test
    void whileTheExamIsUnknownOnlyTheStudentCanSeeTheResult() {
        when(answerKeys.findById(examId)).thenReturn(Optional.empty());
        assertThat(service.getByAttempt(student, attemptId).status()).isEqualTo(ResultStatus.PENDING);
        assertStatus(HttpStatus.FORBIDDEN, () -> service.getByAttempt(teacher, attemptId));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.findByExam(teacher, examId));
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(action::run)
                .satisfies(e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }
}
