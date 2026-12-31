package com.examplatform.attempt;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * This service's view of the exam.published message. The message also has correctOptionId, but this record
 * has no such field, so Jackson drops the correct answers while reading.
 */
public record ExamPublishedEvent(UUID eventId, UUID examId, String title, int durationMinutes,
        List<ExamSnapshot.QuestionData> questions) {

    public ExamPublishedEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(examId, "examId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(questions, "questions");
    }
}
