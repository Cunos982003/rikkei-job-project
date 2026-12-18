package com.example.learningservice.client;

import com.example.learningservice.exception.BusinessException;
import com.example.learningservice.exception.ResourceNotFoundException;
import com.example.learningservice.model.dto.response.JobDetailResponse;
import com.example.learningservice.model.dto.response.ProfileSkillResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ProfileAndJobClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("ProfileServiceClient: HTTP 200 mảng rỗng [] trả về danh sách rỗng hợp lệ")
    void profileClient_http200EmptyArray_returnsEmptyList() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8084");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ProfileServiceClient client = new ProfileServiceClient(
                builder.build(), "http://localhost:8084", objectMapper, "internal-secret");

        UUID userId = UUID.randomUUID();
        server.expect(requestTo("http://localhost:8084/api/v1/profiles/internal/" + userId + "/skills"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Token", "internal-secret"))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        List<ProfileSkillResponse> skills = client.getCandidateSkills(userId, "Bearer token");

        assertNotNull(skills);
        assertTrue(skills.isEmpty());
        server.verify();
    }

    @Test
    @DisplayName("ProfileServiceClient: HTTP 500 ném BusinessException 503 SERVICE_UNAVAILABLE")
    void profileClient_http500_throwsServiceUnavailable() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8084");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ProfileServiceClient client = new ProfileServiceClient(
                builder.build(), "http://localhost:8084", objectMapper, "internal-secret");

        UUID userId = UUID.randomUUID();
        server.expect(requestTo("http://localhost:8084/api/v1/profiles/internal/" + userId + "/skills"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Token", "internal-secret"))
                .andRespond(withServerError());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> client.getCandidateSkills(userId, "Bearer token"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        server.verify();
    }

    @Test
    @DisplayName("JobServiceClient: Deserialize đúng skillCode và required=false từ job-service")
    void jobClient_deserializesSkillCodeAndRequiredFalse() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8085");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        JobServiceClient client = new JobServiceClient(builder.build(), "http://localhost:8085", objectMapper);

        String jobId = "11111111-1111-1111-1111-111111111111";
        String json = """
                {
                  "data": {
                    "id": "11111111-1111-1111-1111-111111111111",
                    "title": "Frontend React Dev",
                    "jobSkills": [
                      {
                        "skillId": "5382647b-987f-4854-9d9b-9a847facadfa",
                        "skillCode": "TYPESCRIPT",
                        "skillName": "TypeScript",
                        "required": false,
                        "minScore": 65
                      }
                    ]
                  }
                }
                """;

        server.expect(requestTo("http://localhost:8085/api/v1/jobs/" + jobId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        JobDetailResponse job = client.getJobById(jobId);

        assertNotNull(job);
        assertEquals(1, job.getJobSkills().size());
        assertEquals("TYPESCRIPT", job.getJobSkills().get(0).getSkillCode());
        assertFalse(job.getJobSkills().get(0).resolveMandatory());
        assertEquals(65, job.getJobSkills().get(0).getMinScore());
        server.verify();
    }

    @Test
    @DisplayName("JobServiceClient: HTTP 404 ném ResourceNotFoundException")
    void jobClient_http404_throwsResourceNotFound() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8085");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        JobServiceClient client = new JobServiceClient(builder.build(), "http://localhost:8085", objectMapper);

        server.expect(requestTo("http://localhost:8085/api/v1/jobs/missing-id"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThrows(ResourceNotFoundException.class, () -> client.getJobById("missing-id"));
        server.verify();
    }
}
