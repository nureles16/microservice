package com.examplatform.attempt;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record SaveAnswerRequest(@NotNull UUID questionId, @NotNull UUID optionId) {
}
