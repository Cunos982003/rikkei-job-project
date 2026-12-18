package com.example.recruitment_service.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RecruitmentAuditClientTest {

    @Test
    void recordEvent_postsCanonicalAuditPayloadToAuditService() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UUID staffId = UUID.randomUUID();
        UUID placementId = UUID.randomUUID();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.sourceService").value("recruitment-service"))
                .andExpect(jsonPath("$.actorType").value("STAFF"))
                .andExpect(jsonPath("$.action").value("STAFF_COMPLETE_INTERNSHIP_PLACEMENT"))
                .andExpect(jsonPath("$.targetType").value("INTERNSHIP_PLACEMENT"))
                .andExpect(jsonPath("$.targetId").value(placementId.toString()))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        RecruitmentAuditClient client = new RecruitmentAuditClient(builder.build(), "secret-token", 1, 0L);
        client.recordEvent("STAFF", staffId, "STAFF_COMPLETE_INTERNSHIP_PLACEMENT", "INTERNSHIP_PLACEMENT", placementId, Map.of("batchId", "IOC-B1"));
        server.verify();
    }
}
