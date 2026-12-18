package com.example.assessmentservice.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AssessmentAuditClientTest {

    @Test
    void recordEvent_postsCanonicalAuditPayloadImmediatelyWithoutTransaction() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.sourceService").value("assessment-service"))
                .andExpect(jsonPath("$.actorType").value("ADMIN"))
                .andExpect(jsonPath("$.action").value("ASSESSMENT_SKILL_UPDATED"))
                .andExpect(jsonPath("$.targetType").value("SKILL"))
                .andExpect(jsonPath("$.targetId").value(targetId.toString()))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        AssessmentAuditClient client = new AssessmentAuditClient(builder.build(), "secret-token", 1, 0L);
        client.recordEvent("ADMIN", adminId, "ASSESSMENT_SKILL_UPDATED", "SKILL", targetId, Map.of("field", "active"));
        server.verify();
    }

    @Test
    void recordEvent_defersUntilAfterCommitAndSkipsRollback() throws Exception {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        AssessmentAuditClient client = new AssessmentAuditClient(builder.build(), "secret-token", 1, 0L);

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            client.recordEvent("ADMIN", UUID.randomUUID(), "ASSESSMENT_SKILL_UPDATED", "SKILL", UUID.randomUUID(), Map.of());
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
            client.recordEvent("ADMIN", UUID.randomUUID(), "ASSESSMENT_SKILL_UPDATED", "SKILL", UUID.randomUUID(), Map.of());
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }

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
