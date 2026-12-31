package com.examplatform.result;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.kafka.retry-interval=100ms", "spring.testcontainers.beans.startup=parallel"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ResultServiceIT {

    @TestConfiguration
    static class Containers {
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
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("AUTH_SERVICE_URL", TestTokens::authServiceUrl);
    }

    final UUID examId = UUID.randomUUID();
    final UUID attemptId = UUID.randomUUID();
    final UUID question = UUID.randomUUID();
    final UUID right = UUID.randomUUID();
    final UUID studentId = UUID.randomUUID();
    final UUID teacherId = UUID.randomUUID();
    final String student = TestTokens.bearer(studentId, "STUDENT");
    final String teacher = TestTokens.bearer(teacherId, "TEACHER");

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    KafkaContainer kafka;
    @Autowired
    GradingService gradingService;

    @Test
    void submissionIsGradedAndVisibleOnlyToItsStudentAndTeacher(CapturedOutput output) throws Exception {
        send(KafkaConfig.EXAM_PUBLISHED, examId, examEvent());
        send(KafkaConfig.ATTEMPT_SUBMITTED, attemptId, attemptEvent());
        awaitStatus("GRADED");

        call("/api/results/mine", student).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].score").value(5)).andExpect(jsonPath("$[0].maxScore").value(5))
                .andExpect(jsonPath("$[0].examTitle").value("Java"))
                .andExpect(content().string(not(containsString(right.toString()))));
        call("/api/results/attempts/" + attemptId, student).andExpect(status().isOk());
        call("/api/results/attempts/" + attemptId, teacher).andExpect(status().isOk());
        call("/api/results/exams/" + examId, teacher).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        String otherStudent = TestTokens.bearer(UUID.randomUUID(), "STUDENT");
        String otherTeacher = TestTokens.bearer(UUID.randomUUID(), "TEACHER");
        call("/api/results/mine", otherStudent).andExpect(jsonPath("$.length()").value(0));
        call("/api/results/attempts/" + attemptId, otherStudent).andExpect(status().isForbidden());
        call("/api/results/attempts/" + attemptId, otherTeacher).andExpect(status().isForbidden());
        call("/api/results/exams/" + examId, otherTeacher).andExpect(status().isForbidden());
        call("/api/results/exams/" + examId, student).andExpect(status().isForbidden());
        call("/api/results/mine", null).andExpect(status().isUnauthorized());
        assertThat(output).doesNotContain(right.toString());
    }

    @Test
    void submissionThatArrivesBeforeItsExamWaitsAndIsGradedLater() throws Exception {
        send(KafkaConfig.ATTEMPT_SUBMITTED, attemptId, attemptEvent());
        awaitStatus("PENDING");
        call("/api/results/mine", student).andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].score").isEmpty());

        send(KafkaConfig.EXAM_PUBLISHED, examId, examEvent());
        awaitStatus("GRADED");
        call("/api/results/mine", student).andExpect(jsonPath("$[0].score").value(5));
    }

    @Test
    void duplicateEventsChangeNothing(CapturedOutput output) throws Exception {
        String exam = examEvent();
        String attempt = attemptEvent();
        for (int i = 0; i < 2; i++) {
            send(KafkaConfig.EXAM_PUBLISHED, examId, exam);
            send(KafkaConfig.ATTEMPT_SUBMITTED, attemptId, attempt);
        }
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(output.getOut().split("Ignored duplicate event", -1)).hasSize(3));
        call("/api/results/exams/" + examId, teacher).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].score").value(5));
    }

    /** Without the advisory lock this test leaves some results PENDING. */
    @Test
    void examAndSubmissionProcessedAtTheSameMomentAreAlwaysGraded() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 50; i++) {
                UUID exam = UUID.randomUUID();
                UUID attempt = UUID.randomUUID();
                var barrier = new CyclicBarrier(2);
                Future<?> first = pool.submit(() -> {
                    barrier.await();
                    gradingService.examPublished(new ExamPublishedEvent(UUID.randomUUID(), exam, teacherId, "Race",
                            List.of(new ExamPublishedEvent.QuestionData(question, 5, right))));
                    return null;
                });
                Future<?> second = pool.submit(() -> {
                    barrier.await();
                    gradingService.attemptSubmitted(new AttemptSubmittedEvent(UUID.randomUUID(), attempt, exam,
                            studentId, Instant.now(), Map.of(question, right)));
                    return null;
                });
                first.get();
                second.get();
                assertThat(statusOf(attempt)).containsExactly("GRADED");
            }
        }
    }

    @Test
    void brokenMessageGoesToTheDeadLetterTopicWithoutBlockingOthers(CapturedOutput output) throws Exception {
        String broken = "{\"eventId\":\"top-secret-answer\"";
        send(KafkaConfig.ATTEMPT_SUBMITTED, attemptId, broken);
        send(KafkaConfig.ATTEMPT_SUBMITTED, attemptId, attemptEvent());
        awaitStatus("PENDING");
        assertThat(readMessages(KafkaConfig.ATTEMPT_SUBMITTED + KafkaConfig.DEAD_LETTER_SUFFIX))
                .containsExactly(broken);
        assertThat(output).doesNotContain("top-secret-answer");
    }

    @Test
    void databaseErrorIsRetriedAndThenGoesToTheDeadLetterTopic(CapturedOutput output) throws Exception {
        String tooLongTitle = examEvent().replace("Java", "x".repeat(300)); // the column allows 200
        send(KafkaConfig.EXAM_PUBLISHED, examId, tooLongTitle);
        assertThat(readMessages(KafkaConfig.EXAM_PUBLISHED + KafkaConfig.DEAD_LETTER_SUFFIX))
                .containsExactly(tooLongTitle);
        assertThat(jdbc.sql("SELECT count(*) FROM answer_keys WHERE exam_id = ?").param(examId)
                .query(Integer.class).single()).isZero();
        assertThat(output).doesNotContain(right.toString());
    }

    private String examEvent() {
        return """
                {"eventId":"%s","examId":"%s","teacherId":"%s","title":"Java","durationMinutes":30,
                 "publishedAt":"2026-01-01T10:00:00Z","questions":[{"id":"%s","text":"2 + 2?","points":5,
                 "options":[{"id":"%s","text":"4"}],"correctOptionId":"%s"}]}"""
                .formatted(UUID.randomUUID(), examId, teacherId, question, right, right);
    }

    private String attemptEvent() {
        return """
                {"eventId":"%s","attemptId":"%s","examId":"%s","studentId":"%s",
                 "submittedAt":"2026-01-01T10:20:00Z","answers":{"%s":"%s"}}"""
                .formatted(UUID.randomUUID(), attemptId, examId, studentId, question, right);
    }

    private void send(String topic, UUID key, String message) throws Exception {
        kafkaTemplate.send(topic, key.toString(), message).get();
    }

    private void awaitStatus(String expected) {
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(statusOf(attemptId)).containsExactly(expected));
    }

    private List<String> statusOf(UUID attempt) {
        return jdbc.sql("SELECT status FROM results WHERE attempt_id = ?").param(attempt).query(String.class).list();
    }

    private ResultActions call(String path, String token) throws Exception {
        var request = get(path);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    /** Reads until a message arrives, then keeps reading a little to catch duplicates. */
    private List<String> readMessages(String topic) {
        List<String> messages = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest"),
                new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < end) {
                for (var record : consumer.poll(Duration.ofMillis(300))) {
                    messages.add(record.value());
                    end = System.nanoTime() + Duration.ofSeconds(1).toNanos();
                }
            }
        }
        return messages;
    }
}
