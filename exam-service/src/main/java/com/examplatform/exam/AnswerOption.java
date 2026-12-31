package com.examplatform.exam;

import java.util.UUID;

import jakarta.persistence.Embeddable;

@Embeddable
public class AnswerOption {

    private UUID optionId;
    private String text;
    private boolean correct;

    protected AnswerOption() {
        // for JPA
    }

    AnswerOption(UUID optionId, String text, boolean correct) {
        this.optionId = optionId;
        this.text = text;
        this.correct = correct;
    }

    public UUID getOptionId() {
        return optionId;
    }

    public String getText() {
        return text;
    }

    public boolean isCorrect() {
        return correct;
    }
}
