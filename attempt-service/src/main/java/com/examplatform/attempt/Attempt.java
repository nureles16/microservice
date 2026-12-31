package com.examplatform.attempt;

import java.time.Duration;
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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "attempts")
public class Attempt {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID examId;
    private UUID studentId;
    @Enumerated(EnumType.STRING)
    private AttemptStatus status;
    private Instant startedAt;
    private Instant deadline;
    private Instant submittedAt;
    /** Question id to chosen option id. */
    @ElementCollection
    @CollectionTable(name = "attempt_answers", joinColumns = @JoinColumn(name = "attempt_id"))
    @MapKeyColumn(name = "question_id")
    @Column(name = "option_id")
    private Map<UUID, UUID> answers = new HashMap<>();

    protected Attempt() {
        // for JPA
    }

    public Attempt(UUID examId, UUID studentId, Instant now, Duration timeLimit) {
        this.examId = examId;
        this.studentId = studentId;
        this.status = AttemptStatus.IN_PROGRESS;
        this.startedAt = now;
        this.deadline = now.plus(timeLimit);
    }

    /** The server's clock decides. The client never sends a time. */
    public void saveAnswer(UUID questionId, UUID optionId, Instant now) {
        if (status == AttemptStatus.SUBMITTED) {
            throw new AttemptStateException("This attempt is already submitted");
        }
        if (!now.isBefore(deadline)) {
            throw new AttemptStateException("The time limit is over");
        }
        answers.put(questionId, optionId);
    }

    /**
     * Returns false if the attempt was submitted before, so that only one event is sent. A late submit is
     * safe: it adds no answers, and answers can only be saved before the deadline.
     */
    public boolean submit(Instant now) {
        if (status == AttemptStatus.SUBMITTED) {
            return false;
        }
        status = AttemptStatus.SUBMITTED;
        submittedAt = now.isBefore(deadline) ? now : deadline;
        return true;
    }

    public boolean isOwnedBy(UUID userId) {
        return studentId.equals(userId);
    }

    public UUID getId() {
        return id;
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getStudentId() {
        return studentId;
    }

    public AttemptStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Map<UUID, UUID> getAnswers() {
        return answers;
    }
}
