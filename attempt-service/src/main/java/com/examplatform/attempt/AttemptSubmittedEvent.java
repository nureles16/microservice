package com.examplatform.attempt;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Message on the attempt.submitted topic. answers: question id to chosen option id. */
public record AttemptSubmittedEvent(UUID eventId, UUID attemptId, UUID examId, UUID studentId, Instant submittedAt,
        Map<UUID, UUID> answers) {

    static AttemptSubmittedEvent from(Attempt attempt) {
        return new AttemptSubmittedEvent(UUID.randomUUID(), attempt.getId(), attempt.getExamId(),
                attempt.getStudentId(), attempt.getSubmittedAt(), Map.copyOf(attempt.getAnswers()));
    }
}
