package com.examplatform.exam;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.outbox.poll-interval=200ms", "spring.testcontainers.beans.startup=parallel"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ExamServiceIT {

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

    static final String EXAM = """
            {"title":"Java basics","description":"Intro","durationMinutes":30,"questions":[
              {"text":"What is 2 + 2?","points":5,"options":[
                {"text":"secret-right-answer","correct":true},{"text":"5","correct":false}]}]}""";

    final String teacher = TestTokens.bearer(UUID.randomUUID(), "TEACHER");
    final String student = TestTokens.bearer(UUID.randomUUID(), "STUDENT");

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper jsonMapper;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    Outbox outbox;
    @Autowired
    KafkaContainer kafka;

    @Test
    void publishedExamIsSentToKafkaOnceAndCannotBeEdited(CapturedOutput output) throws Exception {
        JsonNode exam = create(teacher);
        String examId = exam.get("id").asString();
        String correctId = exam.at("/questions/0/options/0/id").asString();

        call(HttpMethod.POST, "/api/exams/" + examId + "/publish", null, teacher)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));

        List<String> messages = readMessages(examId);
        assertThat(messages).hasSize(1);
        JsonNode event = jsonMapper.readTree(messages.getFirst());
        assertThat(event.get("examId").asString()).isEqualTo(examId);
        assertThat(event.at("/questions/0/correctOptionId").asString()).isEqualTo(correctId);
        assertThat(jdbc.sql("SELECT count(*) FROM outbox_events").query(Integer.class).single()).isZero();

        call(HttpMethod.PUT, "/api/exams/" + examId, EXAM, teacher)
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
        assertThat(output).doesNotContain(correctId).doesNotContain("secret-right-answer");
    }

    @Test
    void draftCanBeEditedAndQuestionsAreReplaced() throws Exception {
        String examId = create(teacher).get("id").asString();
        call(HttpMethod.PUT, "/api/exams/" + examId, EXAM.replace("Java basics", "Java 21"), teacher)
                .andExpect(status().isOk());
        call(HttpMethod.GET, "/api/exams/" + examId, null, teacher)
                .andExpect(jsonPath("$.title").value("Java 21"))
                .andExpect(jsonPath("$.questions.length()").value(1))
                .andExpect(jsonPath("$.questions[0].options.length()").value(2));
    }

    @Test
    void studentsSeeOnlyASafeListOfPublishedExams() throws Exception {
        String draftId = create(teacher).get("id").asString();
        String publishedId = create(teacher).get("id").asString();
        call(HttpMethod.POST, "/api/exams/" + publishedId + "/publish", null, teacher).andExpect(status().isOk());

        call(HttpMethod.GET, "/api/exams/published", null, student).andExpect(status().isOk())
                .andExpect(content().string(containsString(publishedId)))
                .andExpect(content().string(not(containsString(draftId))))
                .andExpect(content().string(not(containsString("secret-right-answer"))))
                .andExpect(content().string(not(containsString("correct"))));
        call(HttpMethod.GET, "/api/exams/" + publishedId, null, student).andExpect(status().isForbidden());
        call(HttpMethod.POST, "/api/exams", EXAM, student).andExpect(status().isForbidden());
        call(HttpMethod.GET, "/api/exams/published", null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherTeacherHasNoAccess() throws Exception {
        String examId = create(teacher).get("id").asString();
        String otherTeacher = TestTokens.bearer(UUID.randomUUID(), "TEACHER");
        call(HttpMethod.GET, "/api/exams/" + examId, null, otherTeacher).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/api/exams/" + examId, EXAM, otherTeacher).andExpect(status().isForbidden());
        call(HttpMethod.POST, "/api/exams/" + examId + "/publish", null, otherTeacher)
                .andExpect(status().isForbidden());
    }

    @Test
    void aQuestionNeedsExactlyOneCorrectOption() throws Exception {
        call(HttpMethod.POST, "/api/exams", EXAM.replace("false", "true"), teacher)
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("exactly one option must be correct")));
    }

    @Test
    void outboxNeedsATransaction() {
        assertThatExceptionOfType(IllegalTransactionStateException.class)
                .isThrownBy(() -> outbox.add("topic", UUID.randomUUID(), "event"));
    }

    private JsonNode create(String token) throws Exception {
        return jsonMapper.readTree(call(HttpMethod.POST, "/api/exams", EXAM, token)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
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
    private List<String> readMessages(String key) {
        List<String> messages = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest"),
                new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(KafkaConfig.EXAM_PUBLISHED));
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < end) {
                for (var record : consumer.poll(Duration.ofMillis(300))) {
                    if (record.key().equals(key)) {
                        messages.add(record.value());
                        end = System.nanoTime() + Duration.ofSeconds(1).toNanos();
                    }
                }
            }
        }
        return messages;
    }
}
