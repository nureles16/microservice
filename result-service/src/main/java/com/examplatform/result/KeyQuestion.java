package com.examplatform.result;

import java.util.UUID;

import jakarta.persistence.Embeddable;

/** A record can be a JPA embeddable. toString is overridden so the correct answer cannot reach a log. */
@Embeddable
public record KeyQuestion(UUID questionId, UUID correctOptionId, int points) {

    @Override
    public String toString() {
        return "KeyQuestion[questionId=" + questionId + "]";
    }
}
