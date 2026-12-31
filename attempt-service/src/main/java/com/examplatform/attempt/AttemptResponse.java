package com.examplatform.attempt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AttemptResponse(UUID id, UUID examId, String examTitle, AttemptStatus status, Instant startedAt,
        Instant deadline, Instant submittedAt, List<ExamSnapshot.QuestionData> questions, Map<UUID, UUID> answers) {

    static AttemptResponse from(Attempt attempt, ExamSnapshot exam) {
        return new AttemptResponse(attempt.getId(), exam.examId(), exam.title(), attempt.getStatus(),
                attempt.getStartedAt(), attempt.getDeadline(), attempt.getSubmittedAt(), exam.questions(),
                Map.copyOf(attempt.getAnswers()));
    }
}
