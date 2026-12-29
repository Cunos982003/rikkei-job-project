package com.example.ai_career_service.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CandidateContextServiceTests {

    private static final UUID USER_ID = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");
    private static final String INTERNAL_TOKEN = "internal-test-token";

    private HttpServer profileServer;
    private HttpServer assessmentServer;
    private AtomicReference<String> assessmentPath;
    private AtomicReference<String> assessmentToken;

    @BeforeEach
    void setUp() throws IOException {
        assessmentPath = new AtomicReference<>();
        assessmentToken = new AtomicReference<>();

        profileServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        profileServer.createContext("/", exchange -> writeJson(exchange, """
                {
                  "success": true,
                  "data": {
                    "fullName": "Nguyen Van A",
                    "headline": "Backend Java Developer"
                  }
                }
                """));
        profileServer.start();

        assessmentServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        assessmentServer.createContext("/", this::handleAssessmentRequest);
        assessmentServer.start();
    }

    @AfterEach
    void tearDown() {
        if (profileServer != null) profileServer.stop(0);
        if (assessmentServer != null) assessmentServer.stop(0);
    }

    @Test
    void buildProfileSummaryLoadsSkillsFromAssessmentInternalEndpoint() {
        String profileUrl = "http://127.0.0.1:" + profileServer.getAddress().getPort();
        String assessmentUrl = "http://127.0.0.1:" + assessmentServer.getAddress().getPort();
        CandidateContextService service = new CandidateContextService(profileUrl, assessmentUrl, INTERNAL_TOKEN);

        String summary = service.buildProfileSummary(USER_ID);

        assertThat(assessmentPath.get()).isEqualTo("/api/v1/profiles/internal/" + USER_ID + "/skills");
        assertThat(assessmentToken.get()).isEqualTo(INTERNAL_TOKEN);
        assertThat(summary).contains("Backend Java Developer");
        assertThat(summary).contains("Java Core (verified: 88/100)");
        // F-05: Không chèn Họ tên thật vào summary gửi LLM
        assertThat(summary).doesNotContain("Nguyen Van A");
        assertThat(summary).doesNotContain("Họ tên");
    }

    @Test
    void evictFullNameCacheClearsCachedNameForErasure() {
        String profileUrl = "http://127.0.0.1:" + profileServer.getAddress().getPort();
        String assessmentUrl = "http://127.0.0.1:" + assessmentServer.getAddress().getPort();
        CandidateContextService service = new CandidateContextService(profileUrl, assessmentUrl, INTERNAL_TOKEN);

        assertThat(service.fetchCandidateFullName(USER_ID)).contains("Nguyen Van A");
        service.evictFullNameCache(USER_ID);
        profileServer.stop(0);
        assertThat(service.fetchCandidateFullName(USER_ID)).isEmpty();
    }

    private void handleAssessmentRequest(HttpExchange exchange) throws IOException {
        assessmentPath.set(exchange.getRequestURI().getPath());
        assessmentToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
        writeJson(exchange, """
                {
                  "success": true,
                  "statusCode": 200,
                  "data": [
                    {
                      "skillId": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                      "skillCode": "JAVA_CORE",
                      "skillName": "Java Core",
                      "group": "Backend",
                      "verifiedScore": 88,
                      "selfScore": 90,
                      "level": "ADVANCED",
                      "evidences": []
                    }
                  ]
                }
                """);
    }

    private static void writeJson(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
