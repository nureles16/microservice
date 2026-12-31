package com.examplatform.result;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "results")
public class Result {

    @Id
    private UUID attemptId;
    private UUID examId;
    private UUID studentId;
    @Enumerated(EnumType.STRING)
    private ResultStatus status;
    private Integer score;
    private Integer maxScore;
    private Instant submittedAt;
    private Instant gradedAt;
    @ElementCollection
    @CollectionTable(name = "result_answers", joinColumns = @JoinColumn(name = "attempt_id"))
    @MapKeyColumn(name = "question_id")
    @Column(name = "option_id")
    private Map<UUID, UUID> answers = new HashMap<>();

    protected Result() {
        // for JPA
    }

    public Result(UUID attemptId, UUID examId, UUID studentId, Instant submittedAt, Map<UUID, UUID> answers) {
        this.attemptId = attemptId;
        this.examId = examId;
        this.studentId = studentId;
        this.submittedAt = submittedAt;
        this.status = ResultStatus.PENDING;
        this.answers.putAll(answers);
    }

    public void grade(AnswerKey key, Instant now) {
        score = key.score(answers);
        maxScore = key.maxScore();
        gradedAt = now;
        status = ResultStatus.GRADED;
    }

    public UUID getAttemptId() {
        return attemptId;
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getStudentId() {
        return studentId;
    }

    public ResultStatus getStatus() {
        return status;
    }

    public Integer getScore() {
        return score;
    }

    public Integer getMaxScore() {
        return maxScore;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getGradedAt() {
        return gradedAt;
    }
}
