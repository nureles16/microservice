package com.examplatform.result;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** This service's view of the exam.published message: only the fields needed for grading. */
public record ExamPublishedEvent(UUID eventId, UUID examId, UUID teacherId, String title,
        List<QuestionData> questions) {

    public ExamPublishedEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(examId, "examId");
        Objects.requireNonNull(teacherId, "teacherId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(questions, "questions");
    }

    public record QuestionData(UUID id, int points, UUID correctOptionId) {

        public QuestionData {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(correctOptionId, "correctOptionId");
        }
    }

    @Override
    public String toString() {
        return "ExamPublishedEvent[eventId=" + eventId + ", examId=" + examId + "]";
    }
}
