package com.examplatform.exam;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ExamRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 2000) String description,
        @Min(1) @Max(600) int durationMinutes,
        @NotNull @Size(max = 100) List<@Valid @NotNull QuestionRequest> questions) {

    public record QuestionRequest(
            @NotBlank @Size(max = 2000) String text,
            @Min(1) @Max(100) int points,
            @NotNull @Size(min = 2, max = 10) List<@Valid @NotNull OptionRequest> options) {

        @AssertTrue(message = "exactly one option must be correct")
        boolean isOneOptionCorrect() {
            return options == null
                    || options.stream().filter(option -> option != null && option.correct()).count() == 1;
        }
    }

    public record OptionRequest(@NotBlank @Size(max = 1000) String text, boolean correct) {
    }
}
