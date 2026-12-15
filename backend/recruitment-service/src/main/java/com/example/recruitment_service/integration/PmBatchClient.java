package com.example.recruitment_service.integration;

import com.example.recruitment_service.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class PmBatchClient {

    private static final Logger log = LoggerFactory.getLogger(PmBatchClient.class);

    private final RestClient restClient;
    private final String serviceKey;

    @Autowired
    public PmBatchClient(
            @Value("${app.integrations.pm-base-url:${MOCK_SERVER_URL:${app.integrations.meet-service-url:http://localhost:9000}}}") String pmBaseUrl,
            @Value("${app.integrations.pm-service-key:${LMS_SERVICE_KEY:${app.integrations.meet-service-key:}}}") String serviceKey) {
        this(createRestClient(pmBaseUrl), serviceKey);
    }

    PmBatchClient(RestClient restClient, String serviceKey) {
        this.restClient = restClient;
        this.serviceKey = serviceKey != null ? serviceKey.trim() : "";
    }

    private static RestClient createRestClient(String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String resolved = StringUtils.hasText(baseUrl) ? baseUrl.trim().replaceAll("/+$", "") : "http://localhost:9000";
        return RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .build();
    }

    public void addBatchMember(String batchId, String lmsUserId) {
        if (!StringUtils.hasText(batchId) || !StringUtils.hasText(lmsUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thiếu thông tin batchId hoặc lmsUserId");
        }
        try {
            var requestSpec = restClient.post()
                    .uri("/pm/batches/{batchId}/members", batchId.trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("lmsUserId", lmsUserId.trim()));
            if (StringUtils.hasText(serviceKey)) {
                requestSpec = requestSpec.header("X-Service-Key", serviceKey);
            }
            requestSpec.retrieve().toBodilessEntity();
            log.info("Synced placement to lms-pm batch={} lmsUserId={}", batchId, lmsUserId);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to sync placement to lms-pm batch={} lmsUserId={}: {}", batchId, lmsUserId, ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể kết nối hệ thống thực tập lms-pm để ghép đợt. Vui lòng thử lại sau.");
        }
    }
}
