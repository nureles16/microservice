package com.examplatform.exam;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Message on the exam.published topic. It contains the correct answers because result-service needs them,
 * so it must never be logged.
 */
public record ExamPublishedEvent(UUID eventId, UUID examId, UUID teacherId, String title, int durationMinutes,
        Instant publishedAt, List<QuestionData> questions) {

    public record QuestionData(UUID id, String text, int points, List<OptionData> options, UUID correctOptionId) {
    }

    public record OptionData(UUID id, String text) {
    }

    static ExamPublishedEvent from(Exam exam) {
        List<QuestionData> questions = exam.getQuestions().stream()
                .map(question -> new QuestionData(question.getId(), question.getText(), question.getPoints(),
                        question.getOptions().stream()
                                .map(option -> new OptionData(option.getOptionId(), option.getText()))
                                .toList(),
                        question.getCorrectOptionId()))
                .toList();
        return new ExamPublishedEvent(UUID.randomUUID(), exam.getId(), exam.getTeacherId(), exam.getTitle(),
                exam.getDurationMinutes(), exam.getPublishedAt(), questions);
    }

    @Override
    public String toString() {
        return "ExamPublishedEvent[eventId=" + eventId + ", examId=" + examId + "]";
    }
}
