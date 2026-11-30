package com.example.recruitment_service.integration;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.example.recruitment_service.dto.RecruitmentMatchScoreResponse;
import com.example.recruitment_service.exception.ApiException;

@Component
public class AiCareerServiceClient {
    private static final String MATCH_SCORE_PATH =
            "/internal/v1/recruitments/{userId}/jobs/{jobId}/match-score";
    private static final String BATCH_MATCH_SCORE_PATH =
            "/internal/v1/recruitments/batch-match-scores";

    private final RestClient restClient;
    private final String internalServiceToken;

    @Autowired
    public AiCareerServiceClient(
            @Value("${app.integrations.ai-career-service-url}") String baseUrl,
            @Value("${app.integrations.internal-service-token:}") String internalServiceToken) {
        this(baseUrl, internalServiceToken, RestClient.builder().requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor()));
    }

    AiCareerServiceClient(String baseUrl, String internalServiceToken, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.internalServiceToken = internalServiceToken;
    }

    public RecruitmentMatchScoreResponse getMatchScore(UUID userId, UUID jobId) {
        RecruitmentMatchScoreResponse response;
        try {
            response = restClient.get()
                    .uri(MATCH_SCORE_PATH, userId, jobId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(RecruitmentMatchScoreResponse.class);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Match score not found", "NOT_FOUND");
            }
            throw upstreamFailure();
        } catch (RestClientException exception) {
            throw upstreamFailure();
        }

        if (response == null
                || !userId.equals(response.userId())
                || !jobId.equals(response.jobId())
                || !Double.isFinite(response.score())
                || response.score() < 0
                || response.score() > 100) {
            throw upstreamFailure();
        }
        return response;
    }

    public Map<UUID, Double> getMatchScoresBatch(List<UUID> userIds, UUID jobId) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        try {
            var request = new BatchMatchScoreRequest(userIds, jobId);
            var response = restClient.post()
                    .uri(BATCH_MATCH_SCORE_PATH)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .body(request)
                    .retrieve()
                    .body(BatchMatchScoreResponse.class);

            if (response == null || response.scores() == null) {
                return Map.of();
            }

            return response.scores().stream()
                    .filter(s -> s.userId() != null && Double.isFinite(s.score()) && s.score() >= 0 && s.score() <= 100)
                    .collect(Collectors.toMap(
                            BatchMatchScoreResponse.Score::userId,
                            BatchMatchScoreResponse.Score::score
                    ));
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return Map.of();
            }
            throw upstreamFailure();
        } catch (RestClientException exception) {
            throw upstreamFailure();
        }
    }

    private ApiException upstreamFailure() {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                "AI Career service returned an invalid or unavailable response",
                "UPSTREAM_ERROR");
    }

    private record BatchMatchScoreRequest(List<UUID> userIds, UUID jobId) {}

    private record BatchMatchScoreResponse(List<Score> scores) {
        private record Score(UUID userId, double score) {}
    }
}
