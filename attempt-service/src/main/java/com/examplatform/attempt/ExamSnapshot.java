package com.examplatform.attempt;

import java.util.List;
import java.util.UUID;

/** What a student may see of an exam. There is no field for the correct answer. */
public record ExamSnapshot(UUID examId, String title, int durationMinutes, List<QuestionData> questions) {

    public record QuestionData(UUID id, String text, int points, List<OptionData> options) {
    }

    public record OptionData(UUID id, String text) {
    }

    boolean hasOption(UUID questionId, UUID optionId) {
        return questions.stream()
                .filter(question -> question.id().equals(questionId))
                .flatMap(question -> question.options().stream())
                .anyMatch(option -> option.id().equals(optionId));
    }
}
