package com.examplatform.attempt;

import java.time.Instant;
import java.util.UUID;

public record AttemptSummary(UUID id, UUID examId, AttemptStatus status, Instant startedAt, Instant deadline,
        Instant submittedAt) {

    static AttemptSummary from(Attempt attempt) {
        return new AttemptSummary(attempt.getId(), attempt.getExamId(), attempt.getStatus(), attempt.getStartedAt(),
                attempt.getDeadline(), attempt.getSubmittedAt());
    }
}
