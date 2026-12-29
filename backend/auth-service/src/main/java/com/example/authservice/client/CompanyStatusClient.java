package com.example.authservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.UUID;

/**
 * Client nội bộ kiểm tra trạng thái hoạt động/khóa của doanh nghiệp bên job-service.
 */
@Component
public class CompanyStatusClient {

    private static final Logger log = LoggerFactory.getLogger(CompanyStatusClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;

    public CompanyStatusClient(
            @Value("${app.job.base-url:${JOB_SERVICE_URL:http://localhost:8085}}") String jobBaseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String resolved = StringUtils.hasText(jobBaseUrl)
                ? jobBaseUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8085";
        this.restClient = RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    /**
     * Trả về {@code true} khi doanh nghiệp đang ở trạng thái LOCKED.
     * Nếu thiếu cấu hình token hoặc job-service tạm thời không phản hồi sẽ trả về {@code false} (fail-open cho luồng khả dụng).
     */
    /**
     * Trả về {@code true} khi doanh nghiệp đang ở trạng thái LOCKED.
     * Nếu thiếu cấu hình token hoặc job-service tạm thời không phản hồi sẽ trả về {@code false} (fail-open cho luồng khả dụng).
     */
    public boolean isCompanyLocked(UUID companyId) {
        if (companyId == null || !StringUtils.hasText(internalServiceToken)) {
            return false;
        }
        try {
            CompanyStatusEnvelope envelope = restClient.get()
                    .uri("/api/v1/jobs/internal/companies/{id}/status", companyId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(CompanyStatusEnvelope.class);
            if (envelope != null && envelope.data() != null && envelope.data().status() != null) {
                return "LOCKED".equalsIgnoreCase(envelope.data().status().trim());
            }
            return false;
        } catch (HttpClientErrorException.NotFound ex) {
            return false;
        } catch (Exception ex) {
            log.warn("Không kiểm tra được trạng thái doanh nghiệp {} từ job-service: {}",
                    companyId, ex.getMessage());
            return false;
        }
    }

    private record CompanyStatusEnvelope(Boolean success, CompanyStatusData data) {}

    private record CompanyStatusData(UUID id, String status) {}
}
