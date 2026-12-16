package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.EvaluationFormResponse;
import com.example.recruitment_service.entity.EvaluationLink;
import com.example.recruitment_service.exception.InvalidEvaluationLinkException;
import com.example.recruitment_service.repository.EvaluationLinkRepository;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

@Service
public class EvaluationLinkService {

    private final EvaluationLinkRepository linkRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final RestClient authRestClient;
    private final RestClient assessmentRestClient;
    private final String internalServiceToken;

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    public EvaluationLinkService(EvaluationLinkRepository linkRepository) {
        this(linkRepository, "http://localhost:8081", "http://localhost:8084", "");
    }

    @Autowired
    public EvaluationLinkService(
            EvaluationLinkRepository linkRepository,
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authServiceUrl,
            @Value("${app.integrations.assessment-service-url:${ASSESSMENT_SERVICE_URL:http://localhost:8084}}") String assessmentServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.linkRepository = linkRepository;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(6000);
        this.authRestClient = RestClient.builder().baseUrl(authServiceUrl).requestFactory(factory).build();
        this.assessmentRestClient = RestClient.builder().baseUrl(assessmentServiceUrl).requestFactory(factory).build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Transactional
    public String createLink(String mentorEmail, String lmsUserId, String batchId) {
        String cleanEmail = mentorEmail.trim().toLowerCase();
        String cleanLmsUserId = lmsUserId.trim();
        String cleanBatchId = batchId.trim();
        UUID candidateUserId = resolveCandidateUserId(cleanLmsUserId);

        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String tokenHash = sha256Hex(rawToken);

        EvaluationLink link = new EvaluationLink();
        link.setTokenHash(tokenHash);
        link.setMentorEmail(cleanEmail);
        link.setUserId(candidateUserId);
        link.setLmsUserId(cleanLmsUserId);
        link.setBatchId(cleanBatchId);
        link.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));

        linkRepository.save(link);

        return frontendBaseUrl + "/evaluate/" + rawToken;
    }

    @Transactional(readOnly = true)
    public EvaluationLink resolveToken(String rawToken) {
        String hash = sha256Hex(rawToken);
        EvaluationLink link = linkRepository.findByTokenHash(hash)
                .orElseThrow(() -> new InvalidEvaluationLinkException("Link không hợp lệ hoặc đã bị thay đổi"));

        if (link.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidEvaluationLinkException("Link đã hết hạn. Vui lòng liên hệ cán bộ quản lý thực tập.");
        }
        return link;
    }

    @Transactional
    public EvaluationFormResponse resolveAndBuildForm(String rawToken) {
        EvaluationLink link = resolveToken(rawToken);

        MentorSessionResult mentorSession = issueMentorSession(link.getMentorEmail());
        EnsureEvaluationResult evalResult = ensureEvaluation(
                link.getUserId(),
                link.getBatchId(),
                mentorSession.userId(),
                link.getEvaluationId()
        );

        link.setEvaluationId(evalResult.evaluationId());
        if (link.getUsedAt() == null) {
            link.setUsedAt(Instant.now());
        }
        linkRepository.save(link);

        String internName = resolveCandidateName(link.getUserId());

        return new EvaluationFormResponse(
                evalResult.evaluationId(),
                evalResult.status(),
                evalResult.readOnly(),
                internName,
                link.getBatchId(),
                mentorSession.accessToken(),
                mentorSession.userId(),
                mentorSession.email(),
                mentorSession.fullName(),
                mentorSession.role()
        );
    }

    private UUID resolveCandidateUserId(String lmsUserId) {
        try {
            var spec = authRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/auth/internal/users/by-lms-id")
                            .queryParam("lmsUserId", lmsUserId)
                            .build())
                    .accept(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            JsonNode root = spec.retrieve().body(JsonNode.class);
            String idText = root != null ? root.path("data").path("id").asText("") : "";
            if (StringUtils.hasText(idText)) {
                return UUID.fromString(idText);
            }
        } catch (HttpClientErrorException.NotFound ex) {
            throw new IllegalArgumentException("Không tìm thấy thực tập sinh với lmsUserId: " + lmsUserId);
        } catch (Exception ignored) {
            // Fall back to UUID parsing if caller passed UUID directly or auth-service is unavailable in unit tests
        }
        try {
            return UUID.fromString(lmsUserId);
        } catch (IllegalArgumentException ex) {
            return UUID.nameUUIDFromBytes(("lms-user:" + lmsUserId).getBytes(StandardCharsets.UTF_8));
        }
    }

    private String resolveCandidateName(UUID userId) {
        try {
            var spec = authRestClient.get()
                    .uri("/api/v1/auth/internal/users/{userId}", userId)
                    .accept(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            JsonNode root = spec.retrieve().body(JsonNode.class);
            String fullName = root != null ? root.path("data").path("fullName").asText("") : "";
            if (StringUtils.hasText(fullName)) {
                return fullName;
            }
        } catch (Exception ignored) {
            // Fallback label below
        }
        return "Thực tập sinh";
    }

    private MentorSessionResult issueMentorSession(String mentorEmail) {
        var spec = authRestClient.post()
                .uri("/api/v1/auth/internal/users/mentor-session")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON);
        if (StringUtils.hasText(internalServiceToken)) {
            spec = spec.header("X-Internal-Service-Token", internalServiceToken);
        }
        JsonNode root = spec.body(Map.of("email", mentorEmail)).retrieve().body(JsonNode.class);
        JsonNode data = root != null ? root.path("data") : null;
        if (data == null || data.isMissingNode() || !StringUtils.hasText(data.path("accessToken").asText(""))) {
            throw new IllegalStateException("Không thể cấp phiên đăng nhập cho Mentor");
        }
        return new MentorSessionResult(
                UUID.fromString(data.path("userId").asText()),
                data.path("email").asText(mentorEmail),
                data.path("fullName").asText(mentorEmail),
                data.path("role").asText("MENTOR"),
                data.path("accessToken").asText()
        );
    }

    private EnsureEvaluationResult ensureEvaluation(UUID userId, String batchId, UUID mentorId, UUID evaluationId) {
        var spec = assessmentRestClient.post()
                .uri("/api/v1/profiles/internal/evaluations/ensure-for-link")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON);
        if (StringUtils.hasText(internalServiceToken)) {
            spec = spec.header("X-Internal-Service-Token", internalServiceToken);
        }
        java.util.HashMap<String, Object> body = new java.util.HashMap<>();
        body.put("userId", userId);
        body.put("batchId", batchId);
        body.put("mentorId", mentorId);
        if (evaluationId != null) {
            body.put("evaluationId", evaluationId);
        }
        JsonNode root = spec.body(body).retrieve().body(JsonNode.class);
        JsonNode data = root != null ? root.path("data") : null;
        if (data == null || data.isMissingNode() || !StringUtils.hasText(data.path("evaluationId").asText(""))) {
            throw new IllegalStateException("Không thể khởi tạo phiếu đánh giá cho thực tập sinh");
        }
        return new EnsureEvaluationResult(
                UUID.fromString(data.path("evaluationId").asText()),
                data.path("status").asText("DRAFT"),
                data.path("readOnly").asBoolean(false)
        );
    }

    private record MentorSessionResult(UUID userId, String email, String fullName, String role, String accessToken) {}

    private record EnsureEvaluationResult(UUID evaluationId, String status, boolean readOnly) {}

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Không thể băm token", e);
        }
    }
}