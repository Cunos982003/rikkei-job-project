package com.example.profileservice.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProfileAuditClientTest {

    @Test
    void emitProfileEvent_sendsCanonicalAuditEventRequestPayload() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://audit-service:8088");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ProfileAuditClient client = new ProfileAuditClient(builder.build(), "internal-secret", 1, 0L);

        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();

        server.expect(requestTo("http://audit-service:8088/internal/audit-logs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "internal-secret"))
                .andExpect(jsonPath("$.eventId", notNullValue()))
                .andExpect(jsonPath("$.sourceService").value("profile-service"))
                .andExpect(jsonPath("$.actorType").value("USER"))
                .andExpect(jsonPath("$.actorId").value(actorId.toString()))
                .andExpect(jsonPath("$.action").value("PROFILE_ERASURE"))
                .andExpect(jsonPath("$.targetType").value("CANDIDATE_PROFILE"))
                .andExpect(jsonPath("$.targetId").value(targetId.toString()))
                .andExpect(jsonPath("$.detail.reason").value("User requested right to erasure"))
                .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

        client.emitProfileEvent(
                "CANDIDATE",
                actorId,
                "PROFILE_ERASURE",
                "CANDIDATE_PROFILE",
                targetId,
                Map.of("reason", "User requested right to erasure")
        );

        server.verify();
    }
}
