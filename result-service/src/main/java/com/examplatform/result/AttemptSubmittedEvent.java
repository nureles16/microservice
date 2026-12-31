package com.examplatform.result;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** answers: question id to chosen option id. */
public record AttemptSubmittedEvent(UUID eventId, UUID attemptId, UUID examId, UUID studentId, Instant submittedAt,
        Map<UUID, UUID> answers) {

    public AttemptSubmittedEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(attemptId, "attemptId");
        Objects.requireNonNull(examId, "examId");
        Objects.requireNonNull(studentId, "studentId");
        Objects.requireNonNull(submittedAt, "submittedAt");
        Objects.requireNonNull(answers, "answers");
    }
}
