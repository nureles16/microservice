package com.examplatform.attempt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AttemptRepository extends JpaRepository<Attempt, UUID> {

    boolean existsByExamIdAndStudentId(UUID examId, UUID studentId);

    List<Attempt> findByStudentIdOrderByStartedAtDesc(UUID studentId);

    /** The row lock makes "save answer", "submit" and the expiry job run one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Attempt a where a.id = :id")
    Optional<Attempt> findByIdForUpdate(UUID id);

    /** SKIP LOCKED lets several replicas run the expiry job at the same time. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM attempts WHERE status = 'IN_PROGRESS' AND deadline <= :now
            ORDER BY deadline LIMIT 100 FOR UPDATE SKIP LOCKED""")
    List<Attempt> findExpiredForUpdate(Instant now);
}
