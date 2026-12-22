package com.example.profileservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

/**
 * Client nội bộ truy vấn trạng thái phân công thực tập IOC mới nhất từ recruitment-service
 * để tự đồng bộ (pull-reconcile) khi dữ liệu trạng thái tại profile-service chưa cập nhật.
 */
@Slf4j
@Component
public class RecruitmentPlacementClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    public RecruitmentPlacementClient(
            @Value("${app.integrations.recruitment-service-url:${RECRUITMENT_SERVICE_URL:http://localhost:8086}}") String recruitmentServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String baseUrl = StringUtils.hasText(recruitmentServiceUrl)
                ? recruitmentServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8086";
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public List<PlacementStatusItem> getCandidatePlacementStatuses(UUID userId) {
        if (userId == null || !StringUtils.hasText(internalServiceToken)) {
            return List.of();
        }
        try {
            PlacementStatusEnvelope envelope = restClient.get()
                    .uri("/api/v1/recruitments/internal/candidates/{userId}/placement-statuses", userId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(PlacementStatusEnvelope.class);
            return envelope != null && envelope.data() != null ? envelope.data() : List.of();
        } catch (Exception ex) {
            log.debug("Không đối chiếu được trạng thái placement từ recruitment-service cho userId={}: {}",
                    userId, ex.getMessage());
            return List.of();
        }
    }

    public record PlacementStatusItem(
            UUID id,
            UUID jobId,
            String batchId,
            String status
    ) {}

    private record PlacementStatusEnvelope(
            Boolean success,
            List<PlacementStatusItem> data
    ) {}
}
