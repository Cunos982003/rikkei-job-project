package com.example.apigateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.jwt.secret=test-only-signing-key-not-for-production",
                "app.gateway.rate-limit-fail-open=false"
        })
class GatewaySecurityHardeningTest {
    private static final String SECRET = "test-only-signing-key-not-for-production";
    private static final Map<String, HttpServer> UPSTREAMS = startUpstreams();
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @MockitoBean
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        UPSTREAMS.forEach((service, server) -> registry.add("GATEWAY_" + service.toUpperCase() + "_URL",
                () -> "http://localhost:" + server.getAddress().getPort()));
    }

    @BeforeEach
    void allowRateLimit() {
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(1L);
    }

    @AfterAll
    static void stopUpstreams() {
        UPSTREAMS.values().forEach(server -> server.stop(0));
    }

    @Test
    void blocksAllInternalAndDownstreamManagementBypassPathsEvenForAdmin() throws Exception {
        String adminToken = jwt("admin-1", "ADMIN");
        String candidateToken = jwt("cand-1", "CANDIDATE");

        List<String> forbiddenPaths = List.of(
                "/auth/internal/users/11111111-1111-1111-1111-111111111111",
                "/internal/job-views/stats",
                "/ai-career/internal/v1/ai/stats",
                "/api/services/job/internal/job-views/stats",
                "/api/services/ai/internal/v1/ai/stats",
                "/api/services/auth/actuator/prometheus",
                "/api/services/job/h2-console/login.do",
                "/api/services/profile/v3/api-docs",
                "/api/services/profile/swagger-ui/index.html"
        );

        for (String path : forbiddenPaths) {
            assertThat(send("GET", path, adminToken, null).statusCode()).as("ADMIN " + path).isEqualTo(403);
            assertThat(send("GET", path, candidateToken, null).statusCode()).as("CANDIDATE " + path).isEqualTo(403);
        }
    }

    @Test
    void narrowsPermitAllWithoutBreakingPublicAvatarsPublicCvOrInternalPrometheus() throws Exception {
        // Must require auth (401)
        for (String protectedPath : List.of(
                "/api/v1/candidates",
                "/api/v1/candidates/11111111-1111-1111-1111-111111111111/contact",
                "/api/v1/candidate-directory/search",
                "/api/v1/jobs/11111111-1111-1111-1111-111111111111/board",
                "/api/v1/jobs/11111111-1111-1111-1111-111111111111/candidates",
                "/api/v1/jobs/me/invitations",
                "/api/v1/files/minio/cvs/11111111-1111-1111-1111-111111111111.pdf")) {
            assertThat(send("GET", protectedPath, null, null).statusCode())
                    .as("Unauthenticated " + protectedPath).isEqualTo(401);
        }

        // External IP must not scrape /actuator/prometheus anonymously
        HttpResponse<String> externalProm = send("GET", "/actuator/prometheus", null, "203.0.113.50");
        assertThat(externalProm.statusCode()).isIn(401, 403);

        // Internal loopback IP can still scrape /actuator/prometheus & health probes
        assertThat(send("GET", "/actuator/prometheus", null, null).statusCode()).isEqualTo(200);
        // /actuator/health may report 503 when Redis is mocked, but must never be blocked by security (401/403)
        assertThat(send("GET", "/actuator/health", null, null).statusCode()).isIn(200, 503);
        assertThat(send("GET", "/actuator/health/liveness", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/actuator/health/readiness", null, null).statusCode()).isEqualTo(200);

        // Public CV, public avatar images, HMAC signed CV downloads (verified downstream by profile-service), and public job endpoints remain accessible
        assertThat(send("GET", "/api/v1/profiles/public/demo-token", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/v1/files/minio/avatar-demo.png", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/v1/files/minio/cvs/11111111-1111-1111-1111-111111111111.pdf?exp=9999999999&sig=test-hmac", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/v1/jobs", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/v1/jobs/11111111-1111-1111-1111-111111111111", null, null).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> send(String method, String path, String token, String forwardedFor) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (forwardedFor != null) {
            req.header("X-Forwarded-For", forwardedFor);
        }
        return CLIENT.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String jwt(String subject, String role) {
        return Jwts.builder()
                .subject(subject)
                .claim("userId", subject)
                .claim("role", role)
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private static Map<String, HttpServer> startUpstreams() {
        Map<String, HttpServer> servers = new LinkedHashMap<>();
        for (String service : List.of("auth", "profile", "evidence", "assessment", "job",
                "recruitment", "notification", "audit", "learning", "ai")) {
            servers.put(service, startUpstream(service));
        }
        return servers;
    }

    private static HttpServer startUpstream(String service) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                byte[] bytes = (service + ":" + exchange.getRequestURI()).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot start test upstream", ex);
        }
    }
}
