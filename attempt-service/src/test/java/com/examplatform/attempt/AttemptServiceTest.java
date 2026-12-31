package com.examplatform.attempt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Permission rules. */
class AttemptServiceTest {

    private final AttemptRepository attempts = mock(AttemptRepository.class);
    private final Outbox outbox = mock(Outbox.class);
    private final AttemptService service = new AttemptService(attempts, mock(ExamSnapshotRepository.class), outbox,
            Clock.systemUTC());

    @Test
    void anotherStudentCannotReadAnswerOrSubmit() {
        UUID attemptId = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var attempt = new Attempt(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), Duration.ofMinutes(30));
        when(attempts.findById(attemptId)).thenReturn(Optional.of(attempt));
        when(attempts.findByIdForUpdate(attemptId)).thenReturn(Optional.of(attempt));

        assertForbidden(() -> service.get(other, attemptId));
        assertForbidden(() -> service.saveAnswer(other, attemptId,
                new SaveAnswerRequest(UUID.randomUUID(), UUID.randomUUID())));
        assertForbidden(() -> service.submit(other, attemptId));
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.IN_PROGRESS);
        verify(outbox, never()).add(any(), any(), any());
    }

    private static void assertForbidden(Runnable action) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(action::run)
                .satisfies(e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
