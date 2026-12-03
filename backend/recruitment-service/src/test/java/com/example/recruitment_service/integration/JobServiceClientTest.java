package com.example.recruitment_service.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.example.recruitment_service.exception.ApiException;

class JobServiceClientTest {
    private static final String BASE_URL = "http://job-service.test";
    private static final String JOB_PATH = "/jobs/{jobId}";
    private static final UUID JOB_ID = UUID.randomUUID();
    private static final UUID COMPANY_ID = UUID.randomUUID();

    @Test
    void returnsJobDetailsWhenUpstreamRespondsOk() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .andRespond(withSuccess(
                        "{\"success\":true,\"statusCode\":200,\"message\":\"OK\",\"data\":{\"status\":\"APPROVED\",\"companyId\":\"" + COMPANY_ID + "\",\"hrEmails\":[]},\"timestamp\":\"2026-01-01T00:00:00Z\"}",
                        MediaType.APPLICATION_JSON));
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, new UpstreamResilienceSupport());

        var details = client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token");

        assertEquals("APPROVED", details.status());
        assertEquals(COMPANY_ID, details.companyId());
        server.verify();
    }

    @Test
    void unwrapsApiResponseEnvelopeFromJobService() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .andRespond(withSuccess(
                        "{\"success\":true,\"statusCode\":200,\"message\":\"OK\",\"data\":{"
                                + "\"id\":\"" + JOB_ID + "\","
                                + "\"companyId\":\"" + COMPANY_ID + "\","
                                + "\"companyName\":\"Rikkeisoft\","
                                + "\"status\":\"APPROVED\","
                                + "\"hrEmails\":[\"hr@rikkei.test\"]"
                                + "}}",
                        MediaType.APPLICATION_JSON));
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, new UpstreamResilienceSupport());

        var details = client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token");

        assertEquals("APPROVED", details.status());
        assertEquals(COMPANY_ID, details.companyId());
        assertEquals("Rikkeisoft", details.companyName());
        assertEquals(java.util.List.of("hr@rikkei.test"), details.hrEmails());
        server.verify();
    }

    @Test
    void returns503WhenApiResponseDataIsNull() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andRespond(withSuccess("{\"success\":true,\"statusCode\":200,\"message\":\"OK\",\"data\":null,\"timestamp\":\"2026-01-01T00:00:00Z\"}", MediaType.APPLICATION_JSON));

        UpstreamResilienceSupport resilience = UpstreamResilienceSupport.forTesting(4, 2, 50.0f, 30L, 1, 0L);
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, resilience);

        ApiException ex = assertThrows(ApiException.class, () -> client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        server.verify();
    }

    @Test
    void passesThrough404WithoutRetryingOrTrippingCircuit() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        UpstreamResilienceSupport resilience = UpstreamResilienceSupport.forTesting(2, 1, 50.0f, 30L, 3, 0L);
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, resilience);

        ApiException ex = assertThrows(ApiException.class, () -> client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token"));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        server.verify();
    }

    @Test
    void retriesTransientErrorAndRecovers() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                .andRespond(withSuccess(
                        "{\"success\":true,\"statusCode\":200,\"message\":\"OK\",\"data\":{\"status\":\"APPROVED\",\"companyId\":\"" + COMPANY_ID + "\",\"hrEmails\":[]},\"timestamp\":\"2026-01-01T00:00:00Z\"}",
                        MediaType.APPLICATION_JSON));

        UpstreamResilienceSupport resilience = UpstreamResilienceSupport.forTesting(4, 2, 50.0f, 30L, 2, 0L);
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, resilience);

        var details = client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token");

        assertEquals(COMPANY_ID, details.companyId());
        server.verify();
    }

    @Test
    void returns503AndOpensCircuitWhenJobServiceIsDown() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        // Two logical calls with 2 retry attempts each = 4 attempts total, then circuit opens
        for (int i = 0; i < 4; i++) {
            server.expect(requestTo(BASE_URL + "/jobs/" + JOB_ID))
                    .andRespond(request -> {
                        throw new ResourceAccessException("Connection refused");
                    });
        }

        UpstreamResilienceSupport resilience = UpstreamResilienceSupport.forTesting(2, 2, 50.0f, 30L, 2, 0L);
        JobServiceClient client = new JobServiceClient(BASE_URL, JOB_PATH, builder, resilience);

        ApiException first = assertThrows(ApiException.class, () -> client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token"));
        ApiException second = assertThrows(ApiException.class, () -> client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token"));
        // Third call must fail fast with 503 because the circuit breaker is OPEN (no HTTP call hit server)
        ApiException third = assertThrows(ApiException.class, () -> client.getJob(JOB_ID, "user-id", "USER_ROLE", "Bearer token"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, first.getStatus());
        assertEquals("SERVICE_UNAVAILABLE", first.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, second.getStatus());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, third.getStatus());
        server.verify();
    }
}
