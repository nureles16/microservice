package com.examplatform.result;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "answer_keys")
public class AnswerKey {

    @Id
    private UUID examId;
    private UUID teacherId;
    private String title;
    @ElementCollection
    @CollectionTable(name = "answer_key_questions", joinColumns = @JoinColumn(name = "exam_id"))
    private Set<KeyQuestion> questions = new HashSet<>();

    protected AnswerKey() {
        // for JPA
    }

    public AnswerKey(UUID examId, UUID teacherId, String title, List<KeyQuestion> questions) {
        this.examId = examId;
        this.teacherId = teacherId;
        this.title = title;
        this.questions.addAll(questions);
    }

    /** Full points for a correct answer, zero for a wrong or missing one. Unknown questions are ignored. */
    public int score(Map<UUID, UUID> answers) {
        return questions.stream()
                .filter(question -> question.correctOptionId().equals(answers.get(question.questionId())))
                .mapToInt(KeyQuestion::points)
                .sum();
    }

    public int maxScore() {
        return questions.stream().mapToInt(KeyQuestion::points).sum();
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getTeacherId() {
        return teacherId;
    }

    public String getTitle() {
        return title;
    }
}
