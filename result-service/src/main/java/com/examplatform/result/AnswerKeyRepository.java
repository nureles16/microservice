package com.examplatform.result;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.NativeQuery;

public interface AnswerKeyRepository extends JpaRepository<AnswerKey, UUID> {

    /**
     * Only one transaction at a time can work on the same exam. Without this lock, an exam and its first
     * submission could be processed in parallel, not see each other, and leave the result PENDING forever.
     * PostgreSQL releases the lock when the transaction ends.
     */
    @NativeQuery("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(CAST(:examId AS text), 0))) AS l")
    Integer lockExam(UUID examId);
}
