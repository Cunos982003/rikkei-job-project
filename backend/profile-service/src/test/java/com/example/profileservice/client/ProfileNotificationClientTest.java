package com.example.profileservice.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileNotificationClientTest {

    @Test
    void sendNotificationPostsValidJsonWithInternalToken() throws IOException {
        AtomicReference<String> receivedBody = new AtomicReference<>();
        AtomicReference<String> receivedToken = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/v1/notifications/internal/send", exchange -> {
            receivedToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            ProfileNotificationClient client = new ProfileNotificationClient(baseUrl, "test-secret");
            UUID userId = UUID.randomUUID();
            client.sendNotification(
                    userId,
                    "CANDIDATE",
                    "CONTACT_REQUEST_SUBMITTED",
                    "Doanh nghiệp muốn xem thông tin liên hệ của bạn",
                    "Rikkeisoft vừa gửi yêu cầu",
                    "/candidate/contact-requests",
                    Map.of("kind", "CONTACT_REQUEST_SUBMITTED"),
                    "contact-req-new:1:" + userId);

            assertThat(receivedToken.get()).isEqualTo("test-secret");
            assertThat(receivedBody.get())
                    .contains("\"userId\":\"" + userId + "\"")
                    .contains("\"recipientRole\":\"CANDIDATE\"")
                    .contains("\"type\":\"CONTACT_REQUEST_SUBMITTED\"")
                    .contains("\"actionUrl\":\"/candidate/contact-requests\"");
        } finally {
            server.stop(0);
        }
    }
}
