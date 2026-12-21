package com.example.jobservice.common.audit;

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

class JobAuditClientTest {

    @Test
    void recordEvent_postsCanonicalAuditPayloadToAuditService() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UUID staffId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        server.expect(once(), requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.sourceService").value("job-service"))
                .andExpect(jsonPath("$.actorType").value("STAFF"))
                .andExpect(jsonPath("$.action").value("STAFF_APPROVE_JD"))
                .andExpect(jsonPath("$.targetType").value("JOB"))
                .andExpect(jsonPath("$.targetId").value(jobId.toString()))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        JobAuditClient client = new JobAuditClient(builder.build(), "secret-token", 1, 0L);
        client.recordEvent("STAFF", staffId, "STAFF_APPROVE_JD", "JOB", jobId, Map.of("title", "Java Intern"));
        server.verify();
    }
}
