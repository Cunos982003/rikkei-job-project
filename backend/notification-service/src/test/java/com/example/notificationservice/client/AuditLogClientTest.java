package com.example.notificationservice.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AuditLogClientTest {

    @Test
    void recordEvent_sendsImmediatelyWhenNoActiveTransaction() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        AuditLogClient client = new AuditLogClient(builder.build(), "secret-token", 1, 0L);
        client.recordEvent(
                UUID.randomUUID(),
                "notification-service",
                "ADMIN",
                UUID.randomUUID(),
                "EMAIL_TEMPLATE_UPDATED",
                "EMAIL_TEMPLATE",
                null,
                "trace-1",
                OffsetDateTime.now(),
                Map.of("templateCode", "WELCOME"));

        server.verify();
    }

    @Test
    void recordEvent_defersUntilAfterCommitAndSkipsOnRollback() throws Exception {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        AuditLogClient client = new AuditLogClient(builder.build(), "secret-token", 1, 0L);

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            client.recordSystemAnnouncementSent(UUID.randomUUID(), "user-1", "Hello", "CANDIDATE");
            // Rollback should NOT trigger HTTP call
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            client.recordSystemAnnouncementSent(UUID.randomUUID(), "user-2", "Committed", "CANDIDATE");
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }

        // Wait briefly for CompletableFuture.runAsync afterCommit callback
        long deadline = System.currentTimeMillis() + 3000L;
        AssertionError lastErr = null;
        while (System.currentTimeMillis() < deadline) {
            try {
                server.verify();
                lastErr = null;
                break;
            } catch (AssertionError err) {
                lastErr = err;
                Thread.sleep(25);
            }
        }
        if (lastErr != null) {
            throw lastErr;
        }
    }
}
