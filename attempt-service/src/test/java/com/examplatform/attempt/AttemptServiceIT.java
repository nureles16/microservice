package com.examplatform.attempt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.outbox.poll-interval=200ms", "app.expiry.poll-interval=200ms",
        "app.kafka.retry-interval=100ms", "spring.testcontainers.beans.startup=parallel"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AttemptServiceIT {

    @TestConfiguration
    static class TestBeans {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine")
                    .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"));
        }

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka-native:4.2.0");
        }

        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }
    }

    static class MovableClock extends Clock {
        volatile Duration offset = Duration.ZERO;

        @Override
        public Instant instant() {
            return Instant.now().plus(offset);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("AUTH_SERVICE_URL", TestTokens::authServiceUrl);
    }

    final UUID examId = UUID.randomUUID();
    final UUID question = UUID.randomUUID();
    final UUID right = UUID.randomUUID();
    final UUID wrong = UUID.randomUUID();
    final UUID studentId = UUID.randomUUID();
    final String student = TestTokens.bearer(studentId, "STUDENT");

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper jsonMapper;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    KafkaContainer kafka;
    @Autowired
    MovableClock clock;

    @AfterEach
    void resetClock() {
        clock.offset = Duration.ZERO;
    }

    @Test
    void studentTakesAnExamAndOneEventIsSent() throws Exception {
        publishExam();
        JsonNode attempt = start();
        String path = "/api/attempts/" + attempt.get("id").asString();
        assertThat(attempt.toString()).contains(right.toString()).doesNotContainIgnoringCase("correct");

        call(HttpMethod.PUT, path + "/answers", answer(wrong), student).andExpect(status().isOk());
        call(HttpMethod.PUT, path + "/answers", answer(right), student).andExpect(status().isOk());
        call(HttpMethod.POST, path + "/submit", null, student)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        call(HttpMethod.POST, path + "/submit", null, student).andExpect(status().isOk());
        call(HttpMethod.PUT, path + "/answers", answer(wrong), student).andExpect(status().isConflict());

        List<String> messages = readMessages(KafkaConfig.ATTEMPT_SUBMITTED, attempt.get("id").asString());
        assertThat(messages).hasSize(1);
        JsonNode event = jsonMapper.readTree(messages.getFirst());
        assertThat(event.get("studentId").asString()).isEqualTo(studentId.toString());
        assertThat(event.get("answers").get(question.toString()).asString()).isEqualTo(right.toString());
    }

    @Test
    void afterTheDeadlineAnswersAreRejectedAndTheAttemptIsSubmittedAutomatically() throws Exception {
        publishExam();
        JsonNode attempt = start();
        String path = "/api/attempts/" + attempt.get("id").asString();
        call(HttpMethod.PUT, path + "/answers", answer(right), student).andExpect(status().isOk());

        clock.offset = Duration.ofMinutes(30);

        call(HttpMethod.PUT, path + "/answers", answer(wrong), student).andExpect(status().isConflict());
        await().untilAsserted(() -> call(HttpMethod.GET, path, null, student)
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").value(attempt.get("deadline").asString()))
                .andExpect(jsonPath("$.answers['" + question + "']").value(right.toString())));
        assertThat(readMessages(KafkaConfig.ATTEMPT_SUBMITTED, attempt.get("id").asString())).hasSize(1);
    }

    @Test
    void parallelStartsCreateOnlyOneAttempt() throws Exception {
        publishExam();
        Callable<Integer> start = () -> call(HttpMethod.POST, "/api/attempts", startBody(), student)
                .andReturn().getResponse().getStatus();
        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(5)) {
            for (var result : pool.invokeAll(List.of(start, start, start, start, start))) {
                statuses.add(result.get());
            }
        }
        assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409, 409);
    }

    @Test
    void otherUsersHaveNoAccess() throws Exception {
        publishExam();
        String path = "/api/attempts/" + start().get("id").asString();
        String otherStudent = TestTokens.bearer(UUID.randomUUID(), "STUDENT");
        String teacher = TestTokens.bearer(UUID.randomUUID(), "TEACHER");
        for (String token : new String[] {otherStudent, teacher}) {
            call(HttpMethod.GET, path, null, token).andExpect(status().isForbidden());
            call(HttpMethod.PUT, path + "/answers", answer(right), token).andExpect(status().isForbidden());
            call(HttpMethod.POST, path + "/submit", null, token).andExpect(status().isForbidden());
        }
        call(HttpMethod.GET, path, null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownExamAndForeignOptionsAreRejected() throws Exception {
        call(HttpMethod.POST, "/api/attempts", startBody(), student).andExpect(status().isNotFound());
        call(HttpMethod.POST, "/api/attempts", "{}", student).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.examId").exists());
        publishExam();
        String path = "/api/attempts/" + start().get("id").asString();
        call(HttpMethod.PUT, path + "/answers", answer(UUID.randomUUID()), student)
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateEventIsIgnoredAndCorrectAnswersAreNotStoredOrLogged(CapturedOutput output) throws Exception {
        String event = examEvent();
        kafkaTemplate.send(KafkaConfig.EXAM_PUBLISHED, examId.toString(), event).get();
        kafkaTemplate.send(KafkaConfig.EXAM_PUBLISHED, examId.toString(), event).get();
        await().untilAsserted(() -> assertThat(output).contains("Ignored duplicate event"));

        assertThat(jdbc.sql("SELECT questions FROM exam_snapshots WHERE exam_id = ?").param(examId)
                .query(String.class).list()).hasSize(1).first().asString().doesNotContain("correct");
        assertThat(output).doesNotContain(right.toString());
    }

    @Test
    void brokenMessageGoesToTheDeadLetterTopicWithoutBlockingOthers(CapturedOutput output) throws Exception {
        String broken = "{\"eventId\":\"top-secret-answer\"";
        kafkaTemplate.send(KafkaConfig.EXAM_PUBLISHED, examId.toString(), broken).get();
        publishExam(); // same key, so same partition: it is processed after the broken message
        assertThat(readMessages(KafkaConfig.EXAM_PUBLISHED + KafkaConfig.DEAD_LETTER_SUFFIX, examId.toString()))
                .containsExactly(broken);
        assertThat(output).doesNotContain("top-secret-answer");
        call(HttpMethod.GET, "/api/attempts/mine", null, student).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("secret"))));
    }

    private void publishExam() throws Exception {
        kafkaTemplate.send(KafkaConfig.EXAM_PUBLISHED, examId.toString(), examEvent()).get();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(
                jdbc.sql("SELECT count(*) FROM exam_snapshots WHERE exam_id = ?").param(examId)
                        .query(Integer.class).single()).isOne());
    }

    private String examEvent() {
        return """
                {"eventId":"%s","examId":"%s","teacherId":"%s","title":"Java","durationMinutes":30,
                 "publishedAt":"2026-01-01T10:00:00Z","questions":[{"id":"%s","text":"2 + 2?","points":5,
                 "options":[{"id":"%s","text":"4"},{"id":"%s","text":"5"}],"correctOptionId":"%s"}]}"""
                .formatted(UUID.randomUUID(), examId, UUID.randomUUID(), question, right, wrong, right);
    }

    private JsonNode start() throws Exception {
        return jsonMapper.readTree(call(HttpMethod.POST, "/api/attempts", startBody(), student)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private String startBody() {
        return "{\"examId\":\"" + examId + "\"}";
    }

    private String answer(UUID option) {
        return "{\"questionId\":\"" + question + "\",\"optionId\":\"" + option + "\"}";
    }

    private ResultActions call(HttpMethod method, String path, String body, String token) throws Exception {
        var request = request(method, path);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    /** Reads until the message arrives, then keeps reading a little to catch duplicates. */
    private List<String> readMessages(String topic, String key) {
        List<String> messages = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest"),
                new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < end) {
                for (var record : consumer.poll(Duration.ofMillis(300))) {
                    if (key.equals(record.key())) {
                        messages.add(record.value());
                        end = System.nanoTime() + Duration.ofSeconds(1).toNanos();
                    }
                }
            }
        }
        return messages;
    }
}
