package com.example.apigateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.common.logging.TraceContextFilter;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "app.jwt.secret=test-only-signing-key-not-for-production",
            "app.gateway.rate-limit-fail-open=false",
            "app.gateway.allowed-origins=http://localhost:5173",
            "app.gateway.http-client.connect-timeout=500ms",
            "app.gateway.http-client.read-timeout=400ms",
            "app.gateway.http-client.streaming-read-timeout=10s"
        })
class GatewayHardeningRegressionTest {

    private static final String SECRET = "test-only-signing-key-not-for-production";
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static final HttpServer JOB_UPSTREAM = startJobUpstream();
    private static final HttpServer NOTIFICATION_UPSTREAM = startNotificationUpstream();

    @LocalServerPort
    private int port;

    @Autowired
    private ApplicationContext applicationContext;

    @MockitoBean
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void registerUpstreamUrls(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_JOB_URL", () -> "http://localhost:" + JOB_UPSTREAM.getAddress().getPort());
        registry.add("GATEWAY_NOTIFICATION_URL",
                () -> "http://localhost:" + NOTIFICATION_UPSTREAM.getAddress().getPort());
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void stubRedisDefaults() {
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenReturn(null);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(1L);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @AfterAll
    static void stopUpstreams() {
        JOB_UPSTREAM.stop(0);
        NOTIFICATION_UPSTREAM.stop(0);
    }

    @Test
    void gw01_appliesReadTimeoutToSlowNonStreamingRequestsWhileAllowingSlowSseStreamsAndPreservingRedirects()
            throws Exception {
        String token = signedToken("cand-timeout-1", "CANDIDATE");

        HttpResponse<String> slowResponse = sendGet("/api/v1/jobs/slow", token);
        assertThat(slowResponse.statusCode()).isGreaterThanOrEqualTo(500);

        HttpResponse<String> sseResponse = sendGet("/api/v1/notifications/stream", token);
        assertThat(sseResponse.statusCode()).isEqualTo(200);
        assertThat(sseResponse.body()).contains("event: ping").contains("data: ok");

        long streamStartNs = System.nanoTime();
        HttpRequest openSseRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/notifications/stream"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "text/event-stream")
                .GET()
                .build();
        HttpResponse<java.io.InputStream> streamResponse = HTTP_CLIENT.send(
                openSseRequest,
                HttpResponse.BodyHandlers.ofInputStream());
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(streamResponse.body(), StandardCharsets.UTF_8))) {
            assertThat(streamResponse.statusCode()).isEqualTo(200);
            assertThat(streamResponse.headers().firstValue("X-Accel-Buffering")).contains("no");
            String firstLine = reader.readLine();
            long firstByteElapsedMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - streamStartNs);
            assertThat(firstLine).isEqualTo("event: ping");
            assertThat(firstByteElapsedMs).isLessThan(500L);
        }

        HttpResponse<String> redirectResponse = sendGet("/api/v1/jobs/redirect-check", token);
        assertThat(redirectResponse.statusCode()).isEqualTo(302);
        assertThat(redirectResponse.headers().firstValue("Location")).contains("/api/v1/jobs/target");
    }

    @Test
    void gw02_disablesDuplicateTraceContextFilterAndUsesVerifiedPrincipalInsteadOfSpoofedHeaders()
            throws Exception {
        assertThat(applicationContext.getBeansOfType(TraceContextFilter.class)).isEmpty();

        Logger correlationLogger = (Logger) LoggerFactory.getLogger(TraceCorrelationFilter.class);
        Logger contextLogger = (Logger) LoggerFactory.getLogger(TraceContextFilter.class);
        ListAppender<ILoggingEvent> correlationAppender = new ListAppender<>();
        ListAppender<ILoggingEvent> contextAppender = new ListAppender<>();
        correlationAppender.start();
        contextAppender.start();
        correlationLogger.addAppender(correlationAppender);
        contextLogger.addAppender(contextAppender);

        try {
            String token = signedToken("real-cand-1", "CANDIDATE");
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + "/api/v1/jobs/ok"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Authorization", "Bearer " + token)
                    .header("X-User-Id", "spoofed-hacker")
                    .header("X-User-Role", "ADMIN")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().allValues("traceparent")).hasSize(1);

            long deadline = System.currentTimeMillis() + 2_000L;
            ILoggingEvent completionLog = null;
            while (System.currentTimeMillis() < deadline) {
                synchronized (correlationAppender) {
                    completionLog = correlationAppender.list.stream()
                            .filter(e -> e.getFormattedMessage().contains("/api/v1/jobs/ok"))
                            .findFirst()
                            .orElse(null);
                }
                if (completionLog != null) {
                    break;
                }
                Thread.sleep(20L);
            }

            assertThat(contextAppender.list).isEmpty();
            assertThat(completionLog).isNotNull();
            assertThat(completionLog.getMDCPropertyMap()).containsEntry("userId", "real-cand-1");
            assertThat(completionLog.getMDCPropertyMap()).containsEntry("role", "CANDIDATE");
            assertThat(completionLog.getMDCPropertyMap().get("userId")).isNotEqualTo("spoofed-hacker");
            assertThat(completionLog.getMDCPropertyMap().get("role")).isNotEqualTo("ADMIN");
        } finally {
            correlationLogger.detachAppender(correlationAppender);
            contextLogger.detachAppender(contextAppender);
        }
    }

    @Test
    void gw03_detectsRefreshEndpointsAsSensitiveAuthPaths() {
        for (String path : List.of(
                "/api/v1/auth/refresh",
                "/api/v1/auth/refresh/",
                "/auth/refresh",
                "/auth/refresh/",
                "/api/services/auth/api/v1/auth/refresh",
                "/api/services/job/auth/refresh")) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.setRequestURI(path);
            assertThat(RateLimitFilter.isSensitiveAuthRequest(request))
                    .as("Expected sensitive auth path: %s", path)
                    .isTrue();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void gw04_blocksNonAdminRequestsToAdminPathsDuringMaintenanceAndAllowsAdmin() throws Exception {
        StringRedisTemplate localRedis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(localRedis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(MaintenanceModeFilter.MAINTENANCE_KEY)).thenReturn("true");

        MaintenanceModeFilter filter = new MaintenanceModeFilter(localRedis);

        SecurityContextHolder.clearContext();
        MockHttpServletRequest anonymousRequest = new MockHttpServletRequest("GET", "/api/v1/admin/users");
        anonymousRequest.setRequestURI("/api/v1/admin/users");
        MockHttpServletResponse anonymousResponse = new MockHttpServletResponse();
        filter.doFilter(anonymousRequest, anonymousResponse, new MockFilterChain());
        assertThat(anonymousResponse.getStatus()).isEqualTo(503);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new GatewayPrincipal("cand-1", "CANDIDATE", null, "cand1@example.com"),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CANDIDATE"))));
        MockHttpServletRequest candidateRequest = new MockHttpServletRequest("GET", "/api/v1/admin/users");
        candidateRequest.setRequestURI("/api/v1/admin/users");
        MockHttpServletResponse candidateResponse = new MockHttpServletResponse();
        filter.doFilter(candidateRequest, candidateResponse, new MockFilterChain());
        assertThat(candidateResponse.getStatus()).isEqualTo(503);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new GatewayPrincipal("admin-1", "ADMIN", null, "admin@example.com"),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        MockHttpServletRequest adminRequest = new MockHttpServletRequest("GET", "/api/v1/admin/users");
        adminRequest.setRequestURI("/api/v1/admin/users");
        MockHttpServletResponse adminResponse = new MockHttpServletResponse();
        filter.doFilter(adminRequest, adminResponse, new MockFilterChain());
        assertThat(adminResponse.getStatus()).isEqualTo(200);
    }

    private HttpResponse<String> sendGet(String path, String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String signedToken(String userId, String role) {
        return Jwts.builder()
                .subject(userId)
                .claim("userId", userId)
                .claim("role", role)
                .claim("tokenUse", "access")
                .issuedAt(Date.from(Instant.now().minusSeconds(5)))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private static HttpServer startJobUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                if ("/api/v1/jobs/slow".equals(path)) {
                    try {
                        Thread.sleep(1_200L);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    byte[] body = "slow-ok".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(body);
                    }
                    return;
                }
                if ("/api/v1/jobs/redirect-check".equals(path)) {
                    exchange.getResponseHeaders().add("Location", "/api/v1/jobs/target");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                    return;
                }
                byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static HttpServer startNotificationUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.getResponseHeaders().add("X-Accel-Buffering", "no");
                exchange.getResponseHeaders().add("Cache-Control", "no-cache, no-transform");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write("event: ping\n\n".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    try {
                        Thread.sleep(700L);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    os.write("data: ok\n\n".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
