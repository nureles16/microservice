package com.examplatform.exam;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Contains the correct answers, so it is returned only to the teacher who owns the exam. */
public record ExamResponse(UUID id, String title, String description, int durationMinutes, ExamStatus status,
        Instant publishedAt, List<QuestionResponse> questions) {

    public record QuestionResponse(UUID id, String text, int points, List<OptionResponse> options) {
    }

    public record OptionResponse(UUID id, String text, boolean correct) {
    }

    static ExamResponse from(Exam exam) {
        List<QuestionResponse> questions = exam.getQuestions().stream()
                .map(question -> new QuestionResponse(question.getId(), question.getText(), question.getPoints(),
                        question.getOptions().stream()
                                .map(option -> new OptionResponse(option.getOptionId(), option.getText(),
                                        option.isCorrect()))
                                .toList()))
                .toList();
        return new ExamResponse(exam.getId(), exam.getTitle(), exam.getDescription(), exam.getDurationMinutes(),
                exam.getStatus(), exam.getPublishedAt(), questions);
    }
}
