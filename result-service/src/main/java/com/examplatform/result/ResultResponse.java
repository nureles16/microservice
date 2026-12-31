package com.examplatform.result;

import java.time.Instant;
import java.util.UUID;

/** Only the score: neither the correct answers nor which questions were wrong. */
public record ResultResponse(UUID attemptId, UUID examId, String examTitle, UUID studentId, ResultStatus status,
        Integer score, Integer maxScore, Instant submittedAt, Instant gradedAt) {

    /** key is null while the result is PENDING. */
    static ResultResponse from(Result result, AnswerKey key) {
        return new ResultResponse(result.getAttemptId(), result.getExamId(), key == null ? null : key.getTitle(),
                result.getStudentId(), result.getStatus(), result.getScore(), result.getMaxScore(),
                result.getSubmittedAt(), result.getGradedAt());
    }
}
