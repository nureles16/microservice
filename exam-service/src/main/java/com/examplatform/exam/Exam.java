package com.examplatform.exam;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

@Entity
@Table(name = "exams")
public class Exam {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID teacherId;
    private String title;
    private String description;
    private int durationMinutes;
    @Enumerated(EnumType.STRING)
    private ExamStatus status;
    private Instant createdAt;
    private Instant publishedAt;
    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<Question> questions = new ArrayList<>();

    protected Exam() {
        // for JPA
    }

    public Exam(UUID teacherId, ExamRequest request) {
        this.teacherId = teacherId;
        this.status = ExamStatus.DRAFT;
        this.createdAt = Instant.now();
        setContent(request);
    }

    public void edit(ExamRequest request) {
        requireDraft();
        setContent(request);
    }

    public void publish(Instant now) {
        requireDraft();
        if (questions.isEmpty()) {
            throw new ExamStateException("An exam needs at least one question before it can be published");
        }
        status = ExamStatus.PUBLISHED;
        publishedAt = now;
    }

    public boolean isOwnedBy(UUID userId) {
        return teacherId.equals(userId);
    }

    private void requireDraft() {
        if (status != ExamStatus.DRAFT) {
            throw new ExamStateException("A published exam cannot be changed");
        }
    }

    private void setContent(ExamRequest request) {
        title = request.title().strip();
        description = request.description();
        durationMinutes = request.durationMinutes();
        questions.clear();
        for (ExamRequest.QuestionRequest question : request.questions()) {
            questions.add(new Question(this, questions.size(), question));
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getTeacherId() {
        return teacherId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public ExamStatus getStatus() {
        return status;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public List<Question> getQuestions() {
        return questions;
    }
}
