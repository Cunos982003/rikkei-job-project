package com.example.ai_career_service.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpRecommendationDataSourceTests {

    private static final UUID USER_ID = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");
    private static final UUID JOB_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final String INTERNAL_TOKEN = "test-internal-service-token";

    private HttpServer assessmentServer;
    private HttpServer jobServer;
    private AtomicReference<String> requestedSkillPath;
    private AtomicReference<String> requestedInternalToken;

    @BeforeEach
    void setUp() throws IOException {
        requestedSkillPath = new AtomicReference<>();
        requestedInternalToken = new AtomicReference<>();

        assessmentServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        assessmentServer.createContext("/", this::handleAssessmentRequest);
        assessmentServer.start();

        jobServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jobServer.createContext("/", this::handleJobRequest);
        jobServer.start();
    }

    @AfterEach
    void tearDown() {
        if (assessmentServer != null) {
            assessmentServer.stop(0);
        }
        if (jobServer != null) {
            jobServer.stop(0);
        }
    }

    @Test
    void loadSnapshotFetchesVerifiedSkillsFromAssessmentInternalEndpoint() {
        String assessmentUrl = "http://127.0.0.1:" + assessmentServer.getAddress().getPort();
        String jobUrl = "http://127.0.0.1:" + jobServer.getAddress().getPort();
        HttpRecommendationDataSource dataSource =
                new HttpRecommendationDataSource(assessmentUrl, jobUrl, INTERNAL_TOKEN);

        RecommendationSnapshot snapshot = dataSource.loadSnapshot(USER_ID);

        assertThat(requestedSkillPath.get()).isEqualTo("/api/v1/profiles/internal/" + USER_ID + "/skills");
        assertThat(requestedInternalToken.get()).isEqualTo(INTERNAL_TOKEN);

        List<RecommendationSnapshot.VerifiedSkill> skills = snapshot.verifiedSkills();
        assertThat(skills).hasSize(1);
        assertThat(skills.get(0).skillCode()).isEqualTo("JAVA");
        assertThat(skills.get(0).name()).isEqualTo("Java");
        assertThat(skills.get(0).index()).isEqualTo(85);

        assertThat(snapshot.eligibleJobs()).hasSize(1);
        assertThat(snapshot.eligibleJobs().get(0).jobId()).isEqualTo(JOB_ID);
    }

    private void handleAssessmentRequest(HttpExchange exchange) throws IOException {
        requestedSkillPath.set(exchange.getRequestURI().getPath());
        requestedInternalToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
        String body = """
                {
                  "success": true,
                  "statusCode": 200,
                  "message": "OK",
                  "data": [
                    {
                      "skillId": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                      "skillCode": "JAVA",
                      "skillName": "Java",
                      "group": "Backend",
                      "verifiedScore": 85,
                      "selfScore": 90,
                      "level": "ADVANCED",
                      "evidences": []
                    },
                    {
                      "skillId": "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                      "skillCode": "DOCKER",
                      "skillName": "Docker",
                      "group": "DevOps",
                      "verifiedScore": null,
                      "selfScore": 70,
                      "level": "UNVERIFIED",
                      "evidences": []
                    }
                  ]
                }
                """;
        writeJson(exchange, body);
    }

    private void handleJobRequest(HttpExchange exchange) throws IOException {
        String body = """
                {
                  "success": true,
                  "statusCode": 200,
                  "message": "OK",
                  "data": {
                    "items": [
                      {
                        "id": "%s",
                        "title": "Backend Java Developer",
                        "companyName": "Rikkeisoft",
                        "deadline": "2099-12-31",
                        "jobSkills": [
                          {
                            "skillId": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                            "skillCode": "JAVA",
                            "skillName": "Java",
                            "minScore": 70,
                            "isMandatory": true
                          }
                        ]
                      }
                    ],
                    "total": 1
                  }
                }
                """.formatted(JOB_ID);
        writeJson(exchange, body);
    }

    private static void writeJson(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
