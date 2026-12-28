package com.example.apigateway;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.jwt.secret=test-only-signing-key-not-for-production",
                "app.gateway.rate-limit-fail-open=true",
                "app.gateway.allowed-origins=http://localhost:5173",
                "app.gateway.http-client.connect-timeout=500ms",
                "app.gateway.http-client.streaming-read-timeout=2s",
                "management.otlp.metrics.export.enabled=false",
                "management.opentelemetry.tracing.export.otlp.enabled=false"
        })
class GatewayDownstreamErrorIntegrationTest {

    private static final String SECRET = "test-only-signing-key-not-for-production";
    private static final int UNUSED_PORT = allocateUnusedPort();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(3))
            .build();

    @LocalServerPort
    private int port;

    @MockitoBean
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void registerDownstreamPort(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_NOTIFICATION_URL", () -> "http://127.0.0.1:" + UNUSED_PORT);
    }

    @Test
    void returns503JsonWhenNotificationStreamUpstreamIsUnavailable() throws Exception {
        String token = Jwts.builder()
                .subject("candidate-1")
                .claim("role", "CANDIDATE")
                .claim("email", "candidate1@rikkei.vn")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications/stream"))
                .timeout(java.time.Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();

        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body())
                .contains("\"statusCode\":503")
                .contains("Dịch vụ đích tạm thời chưa sẵn sàng");
    }

    private static int allocateUnusedPort() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            int allocated = server.getAddress().getPort();
            server.stop(0);
            return allocated;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
