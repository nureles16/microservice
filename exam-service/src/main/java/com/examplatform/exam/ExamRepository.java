package com.examplatform.exam;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ExamRepository extends JpaRepository<Exam, UUID> {

    /** The row lock stops an edit and a publish of the same exam from running at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Exam e where e.id = :id")
    Optional<Exam> findByIdForUpdate(UUID id);

    @Query("""
            select new com.examplatform.exam.ExamSummary(
                e.id, e.title, e.description, e.durationMinutes, e.status, size(e.questions))
            from Exam e where e.teacherId = :teacherId order by e.createdAt desc""")
    List<ExamSummary> findSummariesByTeacher(UUID teacherId);

    @Query("""
            select new com.examplatform.exam.ExamSummary(
                e.id, e.title, e.description, e.durationMinutes, e.status, size(e.questions))
            from Exam e where e.status = com.examplatform.exam.ExamStatus.PUBLISHED order by e.publishedAt desc""")
    List<ExamSummary> findPublishedSummaries();
}
