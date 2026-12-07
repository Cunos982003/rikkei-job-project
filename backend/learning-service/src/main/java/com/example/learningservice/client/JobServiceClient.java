package com.example.learningservice.client;

import com.example.learningservice.exception.BusinessException;
import com.example.learningservice.exception.ResourceNotFoundException;
import com.example.learningservice.model.dto.response.JobDetailResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Slf4j
@Component
public class JobServiceClient {

    private final RestClient restClient;
    private final String jobServiceUrl;
    private final ObjectMapper objectMapper;

    @Autowired
    public JobServiceClient(
            RestClient.Builder restClientBuilder,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl) {
        this.jobServiceUrl = jobServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = restClientBuilder
                .baseUrl(jobServiceUrl)
                .requestFactory(requestFactory)
                .build();
    }

    JobServiceClient(RestClient restClient, String jobServiceUrl, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.jobServiceUrl = jobServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public JobDetailResponse getJobById(String jobId) {
        log.debug("Gọi dịch vụ việc làm tại {}/api/v1/jobs/{}", jobServiceUrl, jobId);
        try {
            String rawJson = restClient.get()
                    .uri("/api/v1/jobs/{jobId}", jobId)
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
            // Bóc tách linh hoạt: nếu bọc trong ApiResponse thì lấy trường "data", nếu là đối tượng phẳng thì lấy root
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
}
