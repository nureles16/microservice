package com.examplatform.result;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Errors are not caught here: the error handler in KafkaConfig retries and uses the dead-letter topic. */
@Component
public class EventListeners {

    private final JsonMapper jsonMapper;
    private final GradingService gradingService;

    public EventListeners(JsonMapper jsonMapper, GradingService gradingService) {
        this.jsonMapper = jsonMapper;
        this.gradingService = gradingService;
    }

    @KafkaListener(topics = KafkaConfig.EXAM_PUBLISHED)
    public void onExamPublished(String message) {
        gradingService.examPublished(jsonMapper.readValue(message, ExamPublishedEvent.class));
    }

    @KafkaListener(topics = KafkaConfig.ATTEMPT_SUBMITTED)
    public void onAttemptSubmitted(String message) {
        gradingService.attemptSubmitted(jsonMapper.readValue(message, AttemptSubmittedEvent.class));
    }
}
