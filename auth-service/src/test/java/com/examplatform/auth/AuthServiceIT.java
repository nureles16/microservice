package com.examplatform.auth;

import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthServiceIT {

    @TestConfiguration
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine")
                    .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"));
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        registry.add("app.jwt.private-key", () -> pem);
        registry.add("app.admin.email", () -> "admin@test.local");
        registry.add("app.admin.password", () -> "admin-password");
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper jsonMapper;

    @Test
    void registrationAlwaysCreatesAStudentEvenIfARoleIsSent() throws Exception {
        postJson("/api/auth/register", """
                {"email":"Sneaky@Test.local","password":"password1","fullName":"Sneaky","role":"ADMIN"}""", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.email").value("sneaky@test.local"))
                .andExpect(content().string(not(containsString("assword"))));
    }

    @Test
    void onlyAdminCanCreateATeacher() throws Exception {
        String teacher = user("teacher@test.local");
        postJson("/api/auth/teachers", teacher, null)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401));

        postJson("/api/auth/register", user("student@test.local"), null).andExpect(status().isCreated());
        postJson("/api/auth/teachers", teacher, login("student@test.local", "password1"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));

        postJson("/api/auth/teachers", teacher, login("admin@test.local", "admin-password"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("TEACHER"));
        postJson("/api/auth/teachers", user("teacher2@test.local"), login("teacher@test.local", "password1"))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateEmailIsAConflict() throws Exception {
        postJson("/api/auth/register", user("twice@test.local"), null).andExpect(status().isCreated());
        postJson("/api/auth/register", user("TWICE@test.local"), null).andExpect(status().isConflict());
    }

    @Test
    void invalidInputReturnsProblemDetailWithFieldErrors() throws Exception {
        postJson("/api/auth/register", """
                {"email":"not-an-email","password":"short","fullName":""}""", null)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.fullName").exists());
    }

    @Test
    void passwordOverTheBcryptByteLimitIsRejected() throws Exception {
        // 40 characters, but 80 bytes in UTF-8
        postJson("/api/auth/register", """
                {"email":"long@test.local","password":"%s","fullName":"Long"}""".formatted("\u00e9".repeat(40)), null)
                .andExpect(status().isBadRequest());
    }

    @Test
    void wrongPasswordAndUnknownUserLookTheSame() throws Exception {
        for (String email : new String[] {"admin@test.local", "nobody@test.local"}) {
            postJson("/api/auth/login", credentials(email, "wrong-password"), null)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Wrong email or password"));
        }
    }

    @Test
    void tokenIsRs256AndMatchesTheKeyInJwks() throws Exception {
        String token = login("admin@test.local", "admin-password");
        SignedJWT jwt = SignedJWT.parse(token);
        assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("RS256");

        mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kid").value(jwt.getHeader().getKeyID()))
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void healthProbesAndApiDocsArePublic() throws Exception {
        for (String path : new String[] {"/actuator/health/liveness", "/actuator/health/readiness", "/v3/api-docs"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }

    private String login(String email, String password) throws Exception {
        String body = postJson("/api/auth/login", credentials(email, password), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(body).get("accessToken").asString();
    }

    private ResultActions postJson(String path, String body, String token) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private static String user(String email) {
        return """
                {"email":"%s","password":"password1","fullName":"Test User"}""".formatted(email);
    }

    private static String credentials(String email, String password) {
        return """
                {"email":"%s","password":"%s"}""".formatted(email, password);
    }
}
