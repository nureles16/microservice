package com.examplatform.exam;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ExamService {

    private final ExamRepository exams;
    private final Outbox outbox;

    public ExamService(ExamRepository exams, Outbox outbox) {
        this.exams = exams;
        this.outbox = outbox;
    }

    @Transactional
    public ExamResponse create(UUID teacherId, ExamRequest request) {
        return ExamResponse.from(exams.save(new Exam(teacherId, request)));
    }

    @Transactional
    public ExamResponse edit(UUID teacherId, UUID examId, ExamRequest request) {
        Exam exam = requireOwned(exams.findByIdForUpdate(examId), teacherId);
        exam.edit(request);
        exams.flush(); // gives the new questions their ids
        return ExamResponse.from(exam);
    }

    /** The status change and the outbox row are saved in one transaction: both happen, or neither. */
    @Transactional
    public ExamResponse publish(UUID teacherId, UUID examId) {
        Exam exam = requireOwned(exams.findByIdForUpdate(examId), teacherId);
        exam.publish(Instant.now());
        outbox.add(KafkaConfig.EXAM_PUBLISHED, exam.getId(), ExamPublishedEvent.from(exam));
        return ExamResponse.from(exam);
    }

    @Transactional(readOnly = true)
    public ExamResponse get(UUID teacherId, UUID examId) {
        return ExamResponse.from(requireOwned(exams.findById(examId), teacherId));
    }

    @Transactional(readOnly = true)
    public List<ExamSummary> findMine(UUID teacherId) {
        return exams.findSummariesByTeacher(teacherId);
    }

    @Transactional(readOnly = true)
    public List<ExamSummary> findPublished() {
        return exams.findPublishedSummaries();
    }

    private static Exam requireOwned(Optional<Exam> found, UUID teacherId) {
        Exam exam = found.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exam not found"));
        if (!exam.isOwnedBy(teacherId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This exam belongs to another teacher");
        }
        return exam;
    }
}
