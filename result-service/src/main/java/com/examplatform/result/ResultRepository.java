package com.examplatform.result;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ResultRepository extends JpaRepository<Result, UUID> {

    List<Result> findByExamIdAndStatus(UUID examId, ResultStatus status);

    List<Result> findByExamIdOrderBySubmittedAt(UUID examId);

    List<Result> findByStudentIdOrderBySubmittedAtDesc(UUID studentId);
}
