package com.example.jobservice.match.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.jobservice.match.dto.CandidateSummaryDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.web.context.request.RequestContextHolder;

class RestCandidateSkillClientAuthenticationTest {

    private static final String INTERNAL_TOKEN = "job-service-internal-token";
    private static final UUID CANDIDATE_ID = UUID.fromString("00000000-0000-0000-0000-000000000041");
    private static final String SKILL_ID = "00000000-0000-0000-0000-000000000042";

    private HttpServer profileServer;
    private AtomicReference<String> receivedToken;
    private AtomicReference<String> receivedAuthorization;
    private AtomicReference<String> receivedUserId;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() throws IOException {
        RequestContextHolder.resetRequestAttributes();
        receivedToken = new AtomicReference<>();
        receivedAuthorization = new AtomicReference<>();
        receivedUserId = new AtomicReference<>();
        profileServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        profileServer.createContext("/", this::handleProfileRequest);
        profileServer.start();

        String baseUrl = "http://127.0.0.1:" + profileServer.getAddress().getPort();
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "test",
                Map.of(
                        "candidate.skills.base-url", baseUrl,
                        "internal.service.token", INTERNAL_TOKEN)));
        context.registerBean(
                PropertySourcesPlaceholderConfigurer.class,
                () -> new PropertySourcesPlaceholderConfigurer());
        context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
        context.register(RestCandidateSkillClient.class);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        if (context != null) {
            context.close();
        }
        if (profileServer != null) {
            profileServer.stop(0);
        }
    }

    @Test
    void getSkillsUsesInternalTokenWhenCallerHasNoUserJwt() {
        List<CandidateSkillScore> skills = client().getSkills(CANDIDATE_ID);

        assertThat(skills).containsExactly(
                new CandidateSkillScore(SKILL_ID, "JAVA", "Java", 85, 70));
        assertThat(receivedToken.get()).isEqualTo(INTERNAL_TOKEN);
        assertThat(receivedAuthorization.get()).isNull();
        assertThat(receivedUserId.get()).isEqualTo(CANDIDATE_ID.toString());
    }

    @Test
    void getPublicCandidateIdsUsesInternalToken() {
        List<UUID> userIds = client().getPublicCandidateUserIds();

        assertThat(userIds).containsExactly(CANDIDATE_ID);
        assertThat(receivedToken.get()).isEqualTo(INTERNAL_TOKEN);
        assertThat(receivedAuthorization.get()).isNull();
    }

    @Test
    void getBatchSummariesUsesInternalToken() {
        List<CandidateSummaryDto> summaries = client().getBatchSummaries(List.of(CANDIDATE_ID));

        assertThat(summaries).containsExactly(
                new CandidateSummaryDto(CANDIDATE_ID, "Candidate Example", "Developer", null, null, 85, List.of()));
        assertThat(receivedToken.get()).isEqualTo(INTERNAL_TOKEN);
        assertThat(receivedAuthorization.get()).isNull();
    }

    private RestCandidateSkillClient client() {
        return context.getBean(RestCandidateSkillClient.class);
    }

    private void handleProfileRequest(HttpExchange exchange) throws IOException {
        receivedToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
        receivedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
        receivedUserId.set(exchange.getRequestHeaders().getFirst("X-User-Id"));
        String path = exchange.getRequestURI().getPath();
        if (!INTERNAL_TOKEN.equals(receivedToken.get())
                || (path.endsWith("/skill-scores") && !CANDIDATE_ID.toString().equals(receivedUserId.get()))) {
            respond(exchange, 401, "{\"message\":\"Authentication required\"}");
            return;
        }

        if (path.endsWith("/skill-scores")) {
            respond(exchange, 200, """
                    {"data":[{"skillId":"%s","skillCode":"JAVA","skillName":"Java","verifiedScore":85,"selfScore":70}]}
                    """.formatted(SKILL_ID));
        } else if (path.endsWith("/public-user-ids")) {
            respond(exchange, 200, "{\"data\":[\"" + CANDIDATE_ID + "\"]}");
        } else if (path.endsWith("/batch-summary")) {
            respond(exchange, 200, """
                    {"data":[{"userId":"%s","fullName":"Candidate Example","headline":"Developer","overallScore":85,"skills":[]}]}
                    """.formatted(CANDIDATE_ID));
        } else {
            respond(exchange, 404, "{\"message\":\"Not found\"}");
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }
}
