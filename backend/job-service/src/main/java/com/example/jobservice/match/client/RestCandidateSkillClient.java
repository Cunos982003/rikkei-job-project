package com.example.jobservice.match.client;

import com.example.jobservice.common.exception.BadGatewayException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "candidate.skills.stub", havingValue = "false", matchIfMissing = true)
public class RestCandidateSkillClient implements CandidateSkillClient {

    private static final Logger log = LoggerFactory.getLogger(RestCandidateSkillClient.class);

    private final RestClient restClient;
    private final RestClient assessmentRestClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    public RestCandidateSkillClient(
            String baseUrl,
            ObjectMapper objectMapper) {
        this(baseUrl, baseUrl, objectMapper, "");
    }

    @Autowired
    public RestCandidateSkillClient(
            @Value("${candidate.skills.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String baseUrl,
            @Value("${candidate.skills.assessment-base-url:${ASSESSMENT_SERVICE_URL:${candidate.skills.base-url:${PROFILE_SERVICE_URL:http://localhost:8084}}}}") String assessmentBaseUrl,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.assessmentRestClient = RestClient.builder()
                .baseUrl(assessmentBaseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    private String getAuthorizationHeader() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && !header.isBlank()) {
                return header;
            }
        }
        return null;
    }

    @Override
    public List<CandidateSkillScore> getSkills(UUID candidateUserId) {
        try {
            RestClient.RequestHeadersSpec<?> spec = assessmentRestClient.get()
                    .uri("/api/v1/profiles/internal/{userId}/skill-scores", candidateUserId)
                    .accept(MediaType.APPLICATION_JSON);

            if (!internalServiceToken.isBlank()) {
                spec = spec
                        .header("X-Internal-Service-Token", internalServiceToken)
                        .header("X-User-Id", candidateUserId.toString())
                        .header("X-User-Role", "CANDIDATE");
            }

            String authHeader = getAuthorizationHeader();
            if (authHeader != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authHeader);
            } else {
                spec = spec.header("X-User-Id", candidateUserId.toString());
            }

            String responseBody = spec.retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        int statusCode = res.getStatusCode().value();
                        if (statusCode == 404) {
                            throw new ResourceNotFoundException("Không tìm thấy hồ sơ ứng viên");
                        }
                        log.warn("profile-service returned HTTP {} for userId={}", statusCode, candidateUserId);
                        throw new BadGatewayException("Dịch vụ hồ sơ ứng viên tạm thời không khả dụng");
                    })
                    .body(String.class);

            return parseCandidateSkills(responseBody);
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (Exception ex) {
            log.error("Failed to fetch candidate skills from profile-service for userId={}: {}", candidateUserId, ex.getMessage(), ex);
            throw new BadGatewayException("Dịch vụ hồ sơ ứng viên tạm thời không khả dụng");
        }
    }

    private List<CandidateSkillScore> parseCandidateSkills(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode targetArrayNode = root;
            if (root.isObject() && root.has("data")) {
                targetArrayNode = root.get("data");
            }
            if (targetArrayNode == null || !targetArrayNode.isArray()) {
                return List.of();
            }
            List<CandidateSkillScore> list = new ArrayList<>();
            for (JsonNode item : targetArrayNode) {
                String skillId = item.hasNonNull("skillId") ? item.get("skillId").asText() : null;
                String skillCode = item.hasNonNull("skillCode") ? item.get("skillCode").asText() : null;
                String skillName = item.hasNonNull("skillName") ? item.get("skillName").asText() : null;
                Integer verifiedScore = item.hasNonNull("verifiedScore") ? item.get("verifiedScore").asInt() : null;
                Integer selfScore = item.hasNonNull("selfScore") ? item.get("selfScore").asInt() : null;
                list.add(new CandidateSkillScore(skillId, skillCode, skillName, verifiedScore, selfScore));
            }
            return list;
        } catch (Exception e) {
            log.error("Failed to parse candidate skill response: {}", e.getMessage(), e);
            throw new BadGatewayException("Dịch vụ hồ sơ ứng viên tạm thời không khả dụng");
        }
    }

    @Override
    public List<UUID> getPublicCandidateUserIds() {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/profiles/internal/public-user-ids")
                    .accept(MediaType.APPLICATION_JSON);

            if (!internalServiceToken.isBlank()) {
                spec = spec
                        .header("X-Internal-Service-Token", internalServiceToken)
                        .header("X-User-Id", "job-service")
                        .header("X-User-Role", "STAFF");
            }

            String authHeader = getAuthorizationHeader();
            if (authHeader != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authHeader);
            }

            String responseBody = spec.retrieve()
                    .body(String.class);

            if (responseBody == null || responseBody.isBlank()) return List.of();
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode dataNode = root.has("data") ? root.get("data") : root;
            if (dataNode == null || !dataNode.isArray()) return List.of();

            List<UUID> ids = new ArrayList<>();
            for (JsonNode item : dataNode) {
                ids.add(UUID.fromString(item.asText()));
            }
            return ids;
        } catch (Exception ex) {
            log.error("Failed to fetch public candidate user IDs from profile-service: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<com.example.jobservice.match.dto.CandidateSummaryDto> getBatchSummaries(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) return List.of();
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/api/v1/profiles/internal/batch-summary")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);

            if (!internalServiceToken.isBlank()) {
                spec = spec
                        .header("X-Internal-Service-Token", internalServiceToken)
                        .header("X-User-Id", "job-service")
                        .header("X-User-Role", "STAFF");
            }

            String authHeader = getAuthorizationHeader();
            if (authHeader != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authHeader);
            }

            String responseBody = spec.body(userIds)
                    .retrieve()
                    .body(String.class);

            if (responseBody == null || responseBody.isBlank()) return List.of();
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode dataNode = root.has("data") ? root.get("data") : root;
            if (dataNode == null || !dataNode.isArray()) return List.of();

            List<com.example.jobservice.match.dto.CandidateSummaryDto> dtos = new ArrayList<>();
            for (JsonNode item : dataNode) {
                UUID uid = item.hasNonNull("userId") ? UUID.fromString(item.get("userId").asText()) : null;
                String fn = item.hasNonNull("fullName") ? item.get("fullName").asText() : "";
                String hl = item.hasNonNull("headline") ? item.get("headline").asText() : null;
                String av = item.hasNonNull("avatarUrl") ? item.get("avatarUrl").asText() : null;
                String pr = item.hasNonNull("program") ? item.get("program").asText() : null;
                Integer sc = item.hasNonNull("overallScore") ? item.get("overallScore").asInt() : 0;

                List<com.example.jobservice.match.dto.CandidateSummaryDto.SkillItemDto> skills = new ArrayList<>();
                if (item.has("skills") && item.get("skills").isArray()) {
                    for (JsonNode sk : item.get("skills")) {
                        skills.add(new com.example.jobservice.match.dto.CandidateSummaryDto.SkillItemDto(
                                sk.hasNonNull("name") ? sk.get("name").asText() : "",
                                sk.hasNonNull("score") ? sk.get("score").asInt() : 0,
                                sk.hasNonNull("level") ? sk.get("level").asText() : null,
                                sk.hasNonNull("verified") && sk.get("verified").asBoolean()
                        ));
                    }
                }
                dtos.add(new com.example.jobservice.match.dto.CandidateSummaryDto(uid, fn, hl, av, pr, sc, skills));
            }
            return dtos;
        } catch (Exception ex) {
            log.error("Failed to fetch batch summaries from profile-service: {}", ex.getMessage());
            return List.of();
        }
    }
}

