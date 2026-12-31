package com.examplatform.attempt;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox. add() saves the event in the caller's database transaction. publishPending() sends
 * saved events to Kafka later. If the app crashes after sending but before deleting, the event is sent again:
 * delivery is "at least once", so consumers must be idempotent.
 */
@Component
public class Outbox {

    private record OutboxEvent(long id, String topic, String messageKey, String payload) {
    }

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper jsonMapper;

    public Outbox(JdbcClient jdbc, KafkaTemplate<String, String> kafka, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.jsonMapper = jsonMapper;
    }

    /** MANDATORY: fails if the caller forgot to start a transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, UUID key, Object event) {
        jdbc.sql("INSERT INTO outbox_events (topic, message_key, payload) VALUES (?, ?, ?)")
                .params(topic, key.toString(), jsonMapper.writeValueAsString(event))
                .update();
    }

    /** SKIP LOCKED lets several replicas run this job without sending the same rows. */
    @Scheduled(fixedDelayString = "${app.outbox.poll-interval}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = jdbc.sql("""
                SELECT id, topic, message_key, payload FROM outbox_events
                ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED""")
                .query(OutboxEvent.class).list();
        if (events.isEmpty()) {
            return;
        }
        List<CompletableFuture<?>> sends = new ArrayList<>();
        for (OutboxEvent event : events) {
            sends.add(kafka.send(event.topic(), event.messageKey(), event.payload()));
        }
        // Wait for Kafka. An error rolls back the transaction and the rows stay for the next run.
        CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new)).join();
        jdbc.sql("DELETE FROM outbox_events WHERE id IN (:ids)")
                .param("ids", events.stream().map(OutboxEvent::id).toList())
                .update();
    }
}
