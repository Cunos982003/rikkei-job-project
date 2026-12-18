package com.example.auditservice.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AuthUserClientTest {

    @Test
    void getUserById_cachesPositiveLookupWithinTtl() {
        UUID userId = UUID.randomUUID();
        RestClient.Builder builder = RestClient.builder().baseUrl("http://auth-service:8081");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo("http://auth-service:8081/api/v1/auth/internal/users/" + userId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"success\":true,\"statusCode\":200,\"message\":\"OK\",\"data\":{\"id\":\"" + userId + "\",\"email\":\"admin@rikkei.vn\",\"fullName\":\"Admin\",\"role\":\"ADMIN\"},\"timestamp\":\"2026-12-18T10:00:00\"}",
                        MediaType.APPLICATION_JSON));

        AuthUserClient client = new AuthUserClient(builder.build());
        AuthUserClient.AuthUserSummary first = client.getUserById(userId, "internal-token", null);
        AuthUserClient.AuthUserSummary second = client.getUserById(userId, "internal-token", null);

        assertThat(first).isNotNull();
        assertThat(first.email()).isEqualTo("admin@rikkei.vn");
        assertThat(second).isEqualTo(first);
        server.verify();
    }
}
