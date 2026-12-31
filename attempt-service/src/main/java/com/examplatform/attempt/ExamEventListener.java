package com.examplatform.attempt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ExamEventListener {

    private static final Logger log = LoggerFactory.getLogger(ExamEventListener.class);

    private final JsonMapper jsonMapper;
    private final ProcessedEvents processedEvents;
    private final ExamSnapshotRepository exams;

    public ExamEventListener(JsonMapper jsonMapper, ProcessedEvents processedEvents, ExamSnapshotRepository exams) {
        this.jsonMapper = jsonMapper;
        this.processedEvents = processedEvents;
        this.exams = exams;
    }

    @KafkaListener(topics = KafkaConfig.EXAM_PUBLISHED)
    @Transactional
    public void onExamPublished(String message) {
        ExamPublishedEvent event = jsonMapper.readValue(message, ExamPublishedEvent.class);
        if (!processedEvents.markProcessed(event.eventId())) {
            log.info("Ignored duplicate event {}", event.eventId());
            return;
        }
        exams.save(new ExamSnapshot(event.examId(), event.title(), event.durationMinutes(), event.questions()));
        log.info("Exam {} is now available", event.examId()); // ids only, never the message
    }
}
