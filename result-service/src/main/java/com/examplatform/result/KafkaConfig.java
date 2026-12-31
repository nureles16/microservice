package com.examplatform.result;

import java.time.Duration;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import tools.jackson.core.JacksonException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration
public class KafkaConfig {

    public static final String EXAM_PUBLISHED = "exam.published";
    public static final String ATTEMPT_SUBMITTED = "attempt.submitted";
    /** The service name is part of the topic name because each consumer has its own failures. */
    static final String DEAD_LETTER_SUFFIX = ".result-service.dlt";

    // Producer and consumer both declare a topic. Whoever starts first creates it.
    @Bean
    NewTopic examPublishedTopic() {
        return TopicBuilder.name(EXAM_PUBLISHED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic attemptSubmittedTopic() {
        return TopicBuilder.name(ATTEMPT_SUBMITTED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic examPublishedDeadLetterTopic() {
        return TopicBuilder.name(EXAM_PUBLISHED + DEAD_LETTER_SUFFIX).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic attemptSubmittedDeadLetterTopic() {
        return TopicBuilder.name(ATTEMPT_SUBMITTED + DEAD_LETTER_SUFFIX).partitions(1).replicas(1).build();
    }

    /** Three retries with growing pauses, then the dead-letter topic. Broken JSON is not retried. */
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafka,
            @Value("${app.kafka.retry-interval}") Duration retryInterval) {
        var deadLetters = new DeadLetterPublishingRecoverer(kafka,
                (record, exception) -> new TopicPartition(record.topic() + DEAD_LETTER_SUFFIX, 0));
        var backOff = new ExponentialBackOff(retryInterval.toMillis(), 2.0);
        backOff.setMaxAttempts(3);
        var errorHandler = new DefaultErrorHandler(deadLetters, backOff);
        errorHandler.addNotRetryableExceptions(JacksonException.class);
        return errorHandler;
    }

    /** By default Spring Kafka logs the message when a send fails. Dead letters can contain correct answers. */
    @Bean
    ProducerListener<Object, Object> producerListener() {
        var listener = new LoggingProducerListener<Object, Object>();
        listener.setIncludeContents(false);
        return listener;
    }
}
