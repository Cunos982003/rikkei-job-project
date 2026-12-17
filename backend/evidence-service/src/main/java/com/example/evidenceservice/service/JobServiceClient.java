package com.example.evidenceservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class JobServiceClient {

    private final RestClient restClient;
    private final String serviceToken;

    public JobServiceClient(
            @Value("${app.job.base-url:http://localhost:8085}") String jobBaseUrl,
            @Value("${app.internal.service-token:rikkei-internal-dev-token}") String serviceToken
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).baseUrl(jobBaseUrl).build();
        this.serviceToken = serviceToken;
    }

    public boolean closeViolatingJob(UUID jobId, String reason) {
        try {
            restClient.post()
                    .uri("/api/v1/jobs/internal/{id}/close", jobId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Service-Token", serviceToken)
                    .body(Map.of("reason", reason != null ? reason : "Đóng do vi phạm"))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Không thể tự động đóng tin tuyển dụng jobId={}: {}", jobId, ex.getMessage());
            return false;
        }
    }

    public boolean lockViolatingCompany(UUID companyId, String reason, UUID actorId) {
        if (companyId == null) return false;
        try {
            Map<String, String> body = new LinkedHashMap<>();
            body.put("reason", reason != null && !reason.isBlank() ? reason.trim() : "Khóa doanh nghiệp do vi phạm");
            if (actorId != null) {
                body.put("actorId", actorId.toString());
            }
            restClient.post()
                    .uri("/api/v1/jobs/internal/companies/{id}/lock", companyId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Service-Token", serviceToken)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Không thể tự động khóa doanh nghiệp vi phạm companyId={}: {}", companyId, ex.getMessage());
            return false;
        }
    }
}
