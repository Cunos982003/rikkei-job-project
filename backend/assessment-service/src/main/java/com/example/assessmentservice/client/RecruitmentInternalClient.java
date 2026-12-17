package com.example.assessmentservice.client;

import com.example.assessmentservice.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class RecruitmentInternalClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    public RecruitmentInternalClient(
            @Value("${RECRUITMENT_SERVICE_URL:http://localhost:8086}") String recruitmentServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.restClient = RestClient.builder()
                .baseUrl(recruitmentServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record MentorInterviewRoundItem(
            UUID interviewRoundId,
            Integer roundNo,
            String roundName,
            String interviewerEmail,
            LocalDateTime scheduledAt,
            Instant slotsResponseDeadline,
            UUID recruitmentId,
            UUID jobId,
            UUID candidateUserId,
            String candidateEmail
    ) {}

    public record CandidatePlacementSummary(
            UUID placementId,
            UUID jobId,
            String batchId,
            UUID mentorId,
            String mentorEmail,
            String source,
            Instant placedAt
    ) {}

    public List<MentorInterviewRoundItem> getMentorInterviewRounds(String mentorEmail) {
        if (!StringUtils.hasText(mentorEmail)) {
            return List.of();
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/recruitment/internal/mentor-rounds")
                            .queryParam("email", mentorEmail.trim())
                            .build())
                    .accept(MediaType.APPLICATION_JSON);

            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }

            List<MentorInterviewRoundItem> items = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return items != null ? items : List.of();
        } catch (Exception ex) {
            log.warn("Không thể lấy vòng phỏng vấn của mentor {} từ recruitment-service: {}",
                    mentorEmail, ex.getMessage());
            return List.of();
        }
    }

    public List<CandidatePlacementSummary> getCandidatePlacements(UUID candidateUserId) {
        if (candidateUserId == null) {
            return List.of();
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/recruitments/internal/candidates/{userId}/placements", candidateUserId)
                    .accept(MediaType.APPLICATION_JSON);

            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }

            ApiResponse<List<CandidatePlacementSummary>> res = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.debug("Không thể lấy danh sách placements của ứng viên {} từ recruitment-service: {}",
                    candidateUserId, ex.getMessage());
            return List.of();
        }
    }
}
