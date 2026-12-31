package com.examplatform.attempt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AttemptService {

    private static final Logger log = LoggerFactory.getLogger(AttemptService.class);

    private final AttemptRepository attempts;
    private final ExamSnapshotRepository exams;
    private final Outbox outbox;
    private final Clock clock;

    public AttemptService(AttemptRepository attempts, ExamSnapshotRepository exams, Outbox outbox, Clock clock) {
        this.attempts = attempts;
        this.exams = exams;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public AttemptResponse start(UUID studentId, UUID examId) {
        ExamSnapshot exam = findExam(examId);
        if (attempts.existsByExamIdAndStudentId(examId, studentId)) {
            throw alreadyStarted();
        }
        var attempt = new Attempt(examId, studentId, now(), Duration.ofMinutes(exam.durationMinutes()));
        try {
            return AttemptResponse.from(attempts.saveAndFlush(attempt), exam);
        } catch (DataIntegrityViolationException e) {
            // Two start requests at the same time: the unique constraint lets only one through.
            throw alreadyStarted();
        }
    }

    @Transactional
    public AttemptSummary saveAnswer(UUID studentId, UUID attemptId, SaveAnswerRequest request) {
        Attempt attempt = requireOwned(attempts.findByIdForUpdate(attemptId), studentId);
        if (!findExam(attempt.getExamId()).hasOption(request.questionId(), request.optionId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This question or option is not in the exam");
        }
        attempt.saveAnswer(request.questionId(), request.optionId(), now());
        return AttemptSummary.from(attempt);
    }

    /** Safe to call twice, for example after a network error. Only the first call sends an event. */
    @Transactional
    public AttemptSummary submit(UUID studentId, UUID attemptId) {
        Attempt attempt = requireOwned(attempts.findByIdForUpdate(attemptId), studentId);
        submitAndPublish(attempt, now());
        return AttemptSummary.from(attempt);
    }

    /** Submits attempts whose time is over, with the answers saved so far. */
    @Scheduled(fixedDelayString = "${app.expiry.poll-interval}")
    @Transactional
    public void submitExpired() {
        Instant now = now();
        List<Attempt> expired = attempts.findExpiredForUpdate(now);
        expired.forEach(attempt -> submitAndPublish(attempt, now));
        if (!expired.isEmpty()) {
            log.info("Submitted {} expired attempts", expired.size());
        }
    }

    @Transactional(readOnly = true)
    public AttemptResponse get(UUID studentId, UUID attemptId) {
        Attempt attempt = requireOwned(attempts.findById(attemptId), studentId);
        return AttemptResponse.from(attempt, findExam(attempt.getExamId()));
    }

    @Transactional(readOnly = true)
    public List<AttemptSummary> findMine(UUID studentId) {
        return attempts.findByStudentIdOrderByStartedAtDesc(studentId).stream().map(AttemptSummary::from).toList();
    }

    private void submitAndPublish(Attempt attempt, Instant now) {
        if (attempt.submit(now)) {
            outbox.add(KafkaConfig.ATTEMPT_SUBMITTED, attempt.getId(), AttemptSubmittedEvent.from(attempt));
        }
    }

    private ExamSnapshot findExam(UUID examId) {
        return exams.findById(examId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exam not found"));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS); // the precision of PostgreSQL
    }

    private static Attempt requireOwned(Optional<Attempt> found, UUID studentId) {
        Attempt attempt = found
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attempt not found"));
        if (!attempt.isOwnedBy(studentId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This attempt belongs to another student");
        }
        return attempt;
    }

    private static AttemptStateException alreadyStarted() {
        return new AttemptStateException("You already have an attempt for this exam");
    }
}
