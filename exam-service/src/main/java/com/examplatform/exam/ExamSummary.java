package com.examplatform.exam;

import java.util.UUID;

/** Safe for students: it has no questions and no answers. */
public record ExamSummary(UUID id, String title, String description, int durationMinutes, ExamStatus status,
        int questionCount) {
}
