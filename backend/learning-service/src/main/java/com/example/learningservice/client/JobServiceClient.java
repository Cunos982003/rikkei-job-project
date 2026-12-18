package com.example.learningservice.client;

import com.example.learningservice.exception.BusinessException;
import com.example.learningservice.exception.ResourceNotFoundException;
import com.example.learningservice.model.dto.response.JobDetailResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.UUID;

@Slf4j
@Component
public class JobServiceClient {

    private final RestClient restClient;
    private final String jobServiceUrl;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    @Autowired
    public JobServiceClient(
            RestClient.Builder restClientBuilder,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jobServiceUrl = jobServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = restClientBuilder
                .baseUrl(jobServiceUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    JobServiceClient(RestClient restClient, String jobServiceUrl, ObjectMapper objectMapper) {
        this(restClient, jobServiceUrl, objectMapper, "");
    }

    JobServiceClient(RestClient restClient, String jobServiceUrl, ObjectMapper objectMapper, String internalServiceToken) {
        this.restClient = restClient;
        this.jobServiceUrl = jobServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public JobDetailResponse getJobById(String jobId) {
        return getJobById(jobId, null);
    }

    public JobDetailResponse getJobById(String jobId, String authorizationHeader) {
        log.debug("Gọi dịch vụ việc làm tại {}/api/v1/jobs/{}", jobServiceUrl, jobId);
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/jobs/{jobId}", jobId);
            if (authorizationHeader != null && !authorizationHeader.isBlank()) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authorizationHeader);
            }
            String rawJson = spec
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (req, resp) -> {
                        throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng với mã: " + jobId);
                    })
                    .onStatus(HttpStatusCode::isError, (req, resp) -> {
                        log.error("Dịch vụ việc làm phản hồi mã lỗi {}", resp.getStatusCode());
                        throw new BusinessException(
                                "Dịch vụ việc làm đang tạm thời gián đoạn (" + resp.getStatusCode().value() + ")",
                                HttpStatus.SERVICE_UNAVAILABLE);
                    })
                    .body(String.class);

            if (rawJson == null || rawJson.isBlank()) {
                throw new BusinessException(
                        "Phản hồi rỗng từ dịch vụ việc làm cho mã: " + jobId,
                        HttpStatus.SERVICE_UNAVAILABLE);
            }

            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode dataNode = (root.has("data") && !root.get("data").isNull()) ? root.get("data") : root;
            return objectMapper.convertValue(dataNode, JobDetailResponse.class);
        } catch (ResourceNotFoundException | BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không thể kết nối đến dịch vụ việc làm tại {} cho jobId {}: {}", jobServiceUrl, jobId, e.getMessage());
            throw new BusinessException(
                    "Không thể kết nối đến dịch vụ việc làm. Vui lòng thử lại sau.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public boolean isMentorAssignedToCandidate(UUID mentorId, String mentorEmail, UUID candidateUserId) {
        if (mentorId == null || candidateUserId == null || internalServiceToken.isBlank()) {
            return false;
        }
        try {
            String raw = restClient.get()
                    .uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates");
                        if (mentorEmail != null && !mentorEmail.isBlank()) {
                            b.queryParam("mentorEmail", mentorEmail.trim());
                        }
                        return b.build(mentorId);
                    })
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return false;
            }
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") && !root.get("data").isNull() ? root.get("data") : root;
            if (data != null && data.isArray()) {
                String expectedId = candidateUserId.toString();
                for (JsonNode row : data) {
                    if (row.hasNonNull("userId") && expectedId.equalsIgnoreCase(row.get("userId").asText())) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception ex) {
            log.warn("Không thể kiểm tra phân công mentorId={} với candidateUserId={}: {}",
                    mentorId, candidateUserId, ex.getMessage());
            return false;
        }
    }
}
