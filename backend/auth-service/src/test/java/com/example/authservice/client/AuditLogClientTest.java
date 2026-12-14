package com.example.authservice.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class AuditLogClientTest {

    @Test
    void recordAdminAction_normalAndRetrySuccess_incrementsPublishedWithoutDlq() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // Call 1: succeeds immediately
        server.expect(requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());

        // Call 2: transient 500 on attempt 1, succeeds on attempt 2
        server.expect(requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());
        server.expect(requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AuditLogClient client = new AuditLogClient(builder.build(), "test-token", 3, 0L);
        client.setMeterRegistry(registry);

        client.recordAdminAction(UUID.randomUUID(), "USER_LOCKED", "USER", UUID.randomUUID(), Map.of());
        client.recordAdminAction(UUID.randomUUID(), "USER_UNLOCKED", "USER", UUID.randomUUID(), Map.of());

        server.verify();

        Counter published = registry.find(AuditLogClient.METRIC_AUDIT_EVENT_PUBLISHED)
                .tag("source_service", "auth-service").counter();
        Counter dlq = registry.find(AuditLogClient.METRIC_AUDIT_EVENT_DLQ)
                .tag("source_service", "auth-service").counter();
        assertNotNull(published);
        assertNotNull(dlq);
        assertEquals(2.0, published.count());
        assertEquals(0.0, dlq.count());
        assertEquals(0, client.getDeadLetterEvents().size());
    }

    @Test
    void recordAdminAction_whenAuditServiceDropsEvent_routesToDlqAndExposesLossGap() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // All 3 attempts fail -> simulates lost audit event
        for (int i = 0; i < 3; i++) {
            server.expect(requestTo("http://audit-service:8088/internal/audit-logs"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withServerError());
        }

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AuditLogClient client = new AuditLogClient(builder.build(), "test-token", 3, 0L);
        client.setMeterRegistry(registry);

        client.recordAdminAction(UUID.randomUUID(), "ROLE_CHANGED", "USER", UUID.randomUUID(), Map.of());

        server.verify();

        Counter published = registry.find(AuditLogClient.METRIC_AUDIT_EVENT_PUBLISHED)
                .tag("source_service", "auth-service").counter();
        Counter dlq = registry.find(AuditLogClient.METRIC_AUDIT_EVENT_DLQ)
                .tag("source_service", "auth-service").counter();
        assertNotNull(published);
        assertNotNull(dlq);
        assertEquals(1.0, published.count());
        assertEquals(1.0, dlq.count());
        assertEquals(1, client.getDeadLetterEvents().size());
        assertEquals("ROLE_CHANGED", client.getDeadLetterEvents().get(0).get("action"));
    }
}
