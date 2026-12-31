package com.examplatform.exam;

import org.apache.kafka.clients.admin.NewTopic;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;

@Configuration
public class KafkaConfig {

    public static final String EXAM_PUBLISHED = "exam.published";

    @Bean
    NewTopic examPublishedTopic() {
        return TopicBuilder.name(EXAM_PUBLISHED).partitions(3).replicas(1).build();
    }

    /** By default Spring Kafka logs the message when a send fails. Our messages contain correct answers. */
    @Bean
    ProducerListener<Object, Object> producerListener() {
        var listener = new LoggingProducerListener<Object, Object>();
        listener.setIncludeContents(false);
        return listener;
    }
}
