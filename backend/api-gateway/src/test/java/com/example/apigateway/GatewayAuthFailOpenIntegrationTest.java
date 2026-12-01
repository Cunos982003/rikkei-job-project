package com.example.apigateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.jwt.secret=test-only-signing-key-not-for-production",
                "app.gateway.rate-limit-fail-open=true",
                "app.gateway.auth-fallback-rate-limit-per-minute=5"
        })
class GatewayAuthFailOpenIntegrationTest {
    private static final HttpServer AUTH_UPSTREAM = startUpstream();
    private static final HttpServer JOB_UPSTREAM = startUpstream();
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @MockitoBean
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_AUTH_URL", () -> "http://localhost:" + AUTH_UPSTREAM.getAddress().getPort());
        registry.add("GATEWAY_JOB_URL", () -> "http://localhost:" + JOB_UPSTREAM.getAddress().getPort());
    }

    @BeforeEach
    void simulateRedisDown() {
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new RedisConnectionFailureException("Redis unavailable"));
    }

    @AfterAll
    static void stopUpstreams() {
        AUTH_UPSTREAM.stop(0);
        JOB_UPSTREAM.stop(0);
    }

    @Test
    void blocksBruteForceLoginWith429WhileAllowingNonAuthRequestsWhenRedisIsDown() throws Exception {
        for (int i = 1; i <= 5; i++) {
            HttpResponse<String> allowed = send("POST", "/api/v1/auth/login");
            assertThat(allowed.statusCode()).as("attempt %d", i).isEqualTo(200);
        }

        for (int i = 6; i <= 10; i++) {
            HttpResponse<String> blocked = send("POST", "/api/v1/auth/login");
            assertThat(blocked.statusCode()).as("attempt %d", i).isEqualTo(429);
            assertThat(blocked.body()).contains("\"statusCode\":429");
        }

        // Public non-auth endpoints still fail-open when rate-limit-fail-open=true
        HttpResponse<String> jobs = send("GET", "/api/v1/jobs");
        assertThat(jobs.statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                byte[] bytes = "ok".getBytes(StandardCharsets.UTF_8);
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
