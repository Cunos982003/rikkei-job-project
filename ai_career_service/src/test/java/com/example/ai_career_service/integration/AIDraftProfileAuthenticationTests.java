package com.example.ai_career_service.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ai_career_service.enums.AIDraftSection;
import com.example.ai_career_service.model.AIDraft;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

class AIDraftProfileAuthenticationTests {

    private static final String INTERNAL_TOKEN = "test-internal-service-token";
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000031");
    private static final UUID CV_ID = UUID.fromString("00000000-0000-0000-0000-000000000032");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-000000000033");

    private HttpServer profileServer;
    private AtomicReference<String> receivedToken;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() throws IOException {
        receivedToken = new AtomicReference<>();
        profileServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        profileServer.createContext("/", this::handleProfileRequest);
        profileServer.start();

        String baseUrl = "http://127.0.0.1:" + profileServer.getAddress().getPort();
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "test",
                Map.of(
                        "app.integrations.profile-service-url", baseUrl,
                        "app.integrations.job-service-url", baseUrl,
                        "internal.service.token", INTERNAL_TOKEN)));
        context.registerBean(
                org.springframework.context.support.PropertySourcesPlaceholderConfigurer.class,
                () -> new org.springframework.context.support.PropertySourcesPlaceholderConfigurer());
        context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
        context.register(HttpAIDraftDataSource.class, HttpAIDraftCvWriter.class);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        if (profileServer != null) {
            profileServer.stop(0);
        }
    }

    @Test
    void profileSnapshotRequestAuthenticatesWithInternalServiceToken() {
        HttpAIDraftDataSource dataSource = context.getBean(HttpAIDraftDataSource.class);

        var snapshot = dataSource.loadInputSnapshot(
                USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null);

        assertThat(snapshot.get("fullName").asText()).isEqualTo("Candidate Example");
        assertThat(receivedToken.get()).isEqualTo(INTERNAL_TOKEN);
    }

    @Test
    void applyingDraftAuthenticatesWithInternalServiceToken() {
        HttpAIDraftCvWriter writer = context.getBean(HttpAIDraftCvWriter.class);
        AIDraft draft = new AIDraft();
        draft.setId(DRAFT_ID);
        draft.setUserId(USER_ID);
        draft.setCvId(CV_ID);
        draft.setSection(AIDraftSection.SUMMARY);
        draft.setOutput("Draft content");

        writer.writeDraft(draft);

        assertThat(receivedToken.get()).isEqualTo(INTERNAL_TOKEN);
    }

    private void handleProfileRequest(HttpExchange exchange) throws IOException {
        String token = exchange.getRequestHeaders().getFirst("X-Internal-Service-Token");
        receivedToken.set(token);
        if (!INTERNAL_TOKEN.equals(token)) {
            respond(exchange, 401, "{\"message\":\"Authentication required\"}");
            return;
        }

        if ("GET".equals(exchange.getRequestMethod())) {
            respond(exchange, 200, "{\"data\":{\"fullName\":\"Candidate Example\"}}");
        } else {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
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
