package com.examplatform.gateway;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the real gateway in front of a small fake backend that also serves the JWKS. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
class ApiGatewayTest {

    static final String ISSUER = "https://exam-platform.local";
    static final RSAKey KEY = newKey();
    static final HttpServer BACKEND = startBackend();

    @LocalServerPort
    int port;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String backend = "http://localhost:" + BACKEND.getAddress().getPort();
        registry.add("AUTH_SERVICE_URL", () -> backend);
        registry.add("EXAM_SERVICE_URL", () -> backend);
        registry.add("RESULT_SERVICE_URL", () -> "http://localhost:1"); // nothing listens here
    }

    @AfterAll
    static void stopBackend() {
        BACKEND.stop(0);
    }

    @Test
    void publicEndpointIsForwardedWithoutAToken() throws Exception {
        HttpResponse<String> response = send("POST", "/api/auth/login", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("/api/auth/login auth=null");
    }

    @Test
    void missingOrInvalidTokensAreRejectedWithProblemDetail() throws Exception {
        Instant now = Instant.now();
        String expired = token(KEY, ISSUER, "exam-platform", now.minusSeconds(600));
        String wrongKey = token(newKey(), ISSUER, "exam-platform", now.plusSeconds(600));
        String wrongIssuer = token(KEY, "https://evil.example", "exam-platform", now.plusSeconds(600));
        String wrongAudience = token(KEY, ISSUER, "other", now.plusSeconds(600));
        for (String token : new String[] {null, "garbage", expired, wrongKey, wrongIssuer, wrongAudience}) {
            HttpResponse<String> response = send("GET", "/api/exams/1", token);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        }
    }

    @Test
    void validTokenIsForwardedToTheService() throws Exception {
        String token = validToken();
        HttpResponse<String> response = send("GET", "/api/exams/1", token);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("/api/exams/1 auth=Bearer " + token);
    }

    @Test
    void unavailableServiceReturns503() throws Exception {
        HttpResponse<String> response = send("GET", "/api/results/mine", validToken());
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body()).contains("not available").doesNotContain("localhost");
    }

    @Test
    void openApiPathIsRewritten() throws Exception {
        assertThat(send("GET", "/docs/exam/v3/api-docs", null).body()).startsWith("/v3/api-docs ");
    }

    @Test
    void metricsAreNotOnThePublicPort() throws Exception {
        assertThat(send("GET", "/actuator/prometheus", null).statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> send(String method, String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String validToken() {
        return token(KEY, ISSUER, "exam-platform", Instant.now().plusSeconds(600));
    }

    private static String token(RSAKey key, String issuer, String audience, Instant expiresAt) {
        var claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject("user")
                .claim("roles", List.of("STUDENT")).issuedAt(expiresAt.minusSeconds(3600)).expiresAt(expiresAt).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)))
                .encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body = path.equals("/.well-known/jwks.json")
                        ? new JWKSet(KEY.toPublicJWK()).toString()
                        : path + " auth=" + exchange.getRequestHeaders().getFirst("Authorization");
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
