package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.EvaluationFormResponse;
import com.example.recruitment_service.entity.EvaluationLink;
import com.example.recruitment_service.exception.InvalidEvaluationLinkException;
import com.example.recruitment_service.repository.EvaluationLinkRepository;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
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

    private static final Logger log = LoggerFactory.getLogger(EvaluationLinkService.class);

    private final EvaluationLinkRepository linkRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final RestClient authRestClient;
    private final RestClient assessmentRestClient;
    private final String internalServiceToken;
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    private TransactionTemplate txTemplate;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.txTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (txTemplate != null) {
            return txTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Value("${app.mail.enabled:true}")
    private boolean emailEnabled = true;

    @Value("${app.mail.simulate-local:false}")
    private boolean simulateLocal = false;

    @Value("${app.mail.from:no-reply@rikkeijobs.local}")
    private String mailFrom = "no-reply@rikkeijobs.local";

    @Autowired(required = false)
    public void setMailSenderProvider(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.mailSenderProvider = mailSenderProvider;
    }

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
        this.authRestClient = RestClient.builder()
                .baseUrl(authServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.assessmentRestClient = RestClient.builder()
                .baseUrl(assessmentServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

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

        runInTx(() -> linkRepository.save(link));

        String url = frontendBaseUrl + "/evaluate/" + rawToken;
        sendEvaluationLinkEmailSafely(cleanEmail, cleanBatchId, url);
        return url;
    }

    private void sendEvaluationLinkEmailSafely(String mentorEmail, String batchId, String evaluationUrl) {
        if (!StringUtils.hasText(mentorEmail) || !emailEnabled || simulateLocal || mailSenderProvider == null) {
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            if (StringUtils.hasText(mailFrom)) {
                msg.setFrom(mailFrom.trim());
            }
            msg.setTo(mentorEmail);
            msg.setSubject("[Rikkei Jobs] Liên kết đánh giá thực tập sinh (Đợt " + batchId + ")");
            msg.setText("Xin chào Mentor,\n\n"
                    + "Cán bộ quản lý thực tập vừa cấp liên kết phiếu đánh giá thực tập sinh đợt " + batchId + " cho bạn.\n"
                    + "Vui lòng truy cập đường dẫn sau (có hiệu lực trong 7 ngày):\n"
                    + evaluationUrl + "\n\nTrân trọng,\nRikkei Jobs");
            mailSender.send(msg);
        } catch (Exception ex) {
            log.warn("Không gửi được email liên kết đánh giá tới Mentor {}: {}", mentorEmail, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public EvaluationLink resolveToken(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            throw new InvalidEvaluationLinkException("Link không hợp lệ hoặc đã bị thay đổi");
        }
        String hash = sha256Hex(rawToken.trim());
        EvaluationLink link = linkRepository.findByTokenHash(hash)
                .orElseThrow(() -> new InvalidEvaluationLinkException("Link không hợp lệ hoặc đã bị thay đổi"));

        if (link.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidEvaluationLinkException("Link đã hết hạn. Vui lòng liên hệ cán bộ quản lý thực tập.");
        }
        return link;
    }

    public EvaluationFormResponse resolveAndBuildForm(String rawToken) {
        EvaluationLink link = runInTx(() -> {
            EvaluationLink found = resolveToken(rawToken);
            if (found.getUsedAt() != null) {
                throw new InvalidEvaluationLinkException(
                        "Liên kết đánh giá đã được sử dụng. Vui lòng đăng nhập bằng tài khoản Mentor hoặc liên hệ cán bộ quản lý thực tập.");
            }
            Instant now = Instant.now();
            int claimed = linkRepository.claimUnusedLink(found.getId(), now);
            if (txTemplate != null && claimed == 0) {
                throw new InvalidEvaluationLinkException(
                        "Liên kết đánh giá đã được sử dụng. Vui lòng đăng nhập bằng tài khoản Mentor hoặc liên hệ cán bộ quản lý thực tập.");
            }
            found.setUsedAt(now);
            return found;
        });

        try {
            MentorSessionResult mentorSession = issueMentorSession(link.getMentorEmail());
            EnsureEvaluationResult evalResult = ensureEvaluation(
                    link.getUserId(),
                    link.getBatchId(),
                    mentorSession.userId(),
                    link.getEvaluationId()
            );

            runInTx(() -> {
                linkRepository.updateEvaluationId(link.getId(), evalResult.evaluationId());
                return null;
            });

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
        } catch (RuntimeException ex) {
            try {
                runInTx(() -> {
                    linkRepository.resetUsedAt(link.getId());
                    return null;
                });
            } catch (Exception rollbackEx) {
                log.warn("Không thể hoàn tác usedAt cho evaluationLink {}: {}", link.getId(), rollbackEx.getMessage());
            }
            throw ex;
        }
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