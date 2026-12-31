package com.examplatform.attempt;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record StartAttemptRequest(@NotNull UUID examId) {
}
