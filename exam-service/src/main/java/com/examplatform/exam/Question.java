package com.examplatform.exam;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_id")
    private Exam exam;
    private int position;
    private String text;
    private int points;
    @ElementCollection
    @CollectionTable(name = "question_options", joinColumns = @JoinColumn(name = "question_id"))
    @OrderColumn(name = "position")
    private List<AnswerOption> options = new ArrayList<>();

    protected Question() {
        // for JPA
    }

    Question(Exam exam, int position, ExamRequest.QuestionRequest request) {
        this.exam = exam;
        this.position = position;
        this.text = request.text();
        this.points = request.points();
        for (ExamRequest.OptionRequest option : request.options()) {
            options.add(new AnswerOption(UUID.randomUUID(), option.text(), option.correct()));
        }
    }

    public UUID getCorrectOptionId() {
        return options.stream().filter(AnswerOption::isCorrect).findFirst().orElseThrow().getOptionId();
    }

    public UUID getId() {
        return id;
    }

    public String getText() {
        return text;
    }

    public int getPoints() {
        return points;
    }

    public List<AnswerOption> getOptions() {
        return options;
    }
}
