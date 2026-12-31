package com.examplatform.result;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Works in any order: whichever event comes second does the grading. */
@Service
public class GradingService {

    private static final Logger log = LoggerFactory.getLogger(GradingService.class);

    private final AnswerKeyRepository answerKeys;
    private final ResultRepository results;
    private final ProcessedEvents processedEvents;

    public GradingService(AnswerKeyRepository answerKeys, ResultRepository results, ProcessedEvents processedEvents) {
        this.answerKeys = answerKeys;
        this.results = results;
        this.processedEvents = processedEvents;
    }

    @Transactional
    public void examPublished(ExamPublishedEvent event) {
        answerKeys.lockExam(event.examId());
        if (!processedEvents.markProcessed(event.eventId())) {
            log.info("Ignored duplicate event {}", event.eventId());
            return;
        }
        AnswerKey key = answerKeys.save(new AnswerKey(event.examId(), event.teacherId(), event.title(),
                event.questions().stream()
                        .map(question -> new KeyQuestion(question.id(), question.correctOptionId(), question.points()))
                        .toList()));
        List<Result> waiting = results.findByExamIdAndStatus(event.examId(), ResultStatus.PENDING);
        waiting.forEach(result -> result.grade(key, Instant.now()));
        log.info("Saved the answer key of exam {} and graded {} waiting results", event.examId(), waiting.size());
    }

    @Transactional
    public void attemptSubmitted(AttemptSubmittedEvent event) {
        answerKeys.lockExam(event.examId());
        if (!processedEvents.markProcessed(event.eventId())) {
            log.info("Ignored duplicate event {}", event.eventId());
            return;
        }
        var result = new Result(event.attemptId(), event.examId(), event.studentId(), event.submittedAt(),
                event.answers());
        answerKeys.findById(event.examId()).ifPresent(key -> result.grade(key, Instant.now()));
        results.save(result);
        log.info("Attempt {} is {}", event.attemptId(), result.getStatus());
    }
}
