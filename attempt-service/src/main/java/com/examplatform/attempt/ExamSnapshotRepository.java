package com.examplatform.attempt;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The questions are stored as JSON because they are always read together and never change. */
@Repository
public class ExamSnapshotRepository {

    private final JdbcClient jdbc;
    private final JsonMapper jsonMapper;

    public ExamSnapshotRepository(JdbcClient jdbc, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    public void save(ExamSnapshot exam) {
        jdbc.sql("""
                INSERT INTO exam_snapshots (exam_id, title, duration_minutes, questions) VALUES (?, ?, ?, ?)
                ON CONFLICT (exam_id) DO NOTHING""")
                .params(exam.examId(), exam.title(), exam.durationMinutes(),
                        jsonMapper.writeValueAsString(exam.questions()))
                .update();
    }

    public Optional<ExamSnapshot> findById(UUID examId) {
        return jdbc.sql("SELECT title, duration_minutes, questions FROM exam_snapshots WHERE exam_id = ?")
                .param(examId)
                .query((row, number) -> new ExamSnapshot(examId, row.getString("title"),
                        row.getInt("duration_minutes"),
                        Arrays.asList(jsonMapper.readValue(row.getString("questions"),
                                ExamSnapshot.QuestionData[].class))))
                .optional();
    }
}
