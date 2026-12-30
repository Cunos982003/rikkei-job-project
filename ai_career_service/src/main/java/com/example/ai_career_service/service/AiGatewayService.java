package com.example.ai_career_service.service;

import com.example.ai_career_service.client.AiNotificationClient;
import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.exception.AiDisabledException;
import com.example.ai_career_service.exception.PromptInjectionException;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.metrics.AiMetrics;
import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.model.AiLog;
import com.example.ai_career_service.provider.AIProvider;
import com.example.ai_career_service.provider.AIProviderRegistry;
import com.example.ai_career_service.provider.AiCallResult;
import com.example.ai_career_service.provider.AiExecutionOptions;
import com.example.ai_career_service.provider.ChatTurn;
import com.example.ai_career_service.repository.AiLogRepository;
import com.example.ai_career_service.utils.AiPiiMasker;
import com.example.ai_career_service.utils.PromptInjectionGuard;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Central AI execution gateway enforcing PII masking, enabled toggle,
 * per-user daily quota, dynamic provider/model/temperature config, and ai_logs auditing.
 */
@Service
@Slf4j
public class AiGatewayService {

    private final AiConfigService aiConfigService;
    private final AiUsageService aiUsageService;
    private final AiLogRepository aiLogRepository;
    private final AIProviderRegistry providerRegistry;
    private final TransactionTemplate requiresNewTx;
    private CandidateContextService candidateContextService;
    private AiMetrics aiMetrics;
    private AiNotificationClient notificationClient;

    @Autowired(required = false)
    public void setCandidateContextService(CandidateContextService candidateContextService) {
        this.candidateContextService = candidateContextService;
    }

    @Autowired(required = false)
    public void setAiMetrics(AiMetrics aiMetrics) {
        this.aiMetrics = aiMetrics;
    }

    @Autowired(required = false)
    public void setNotificationClient(AiNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired
    public AiGatewayService(
            AiConfigService aiConfigService,
            AiUsageService aiUsageService,
            AiLogRepository aiLogRepository,
            AIProviderRegistry providerRegistry,
            PlatformTransactionManager transactionManager) {
        this.aiConfigService = aiConfigService;
        this.aiUsageService = aiUsageService;
        this.aiLogRepository = aiLogRepository;
        this.providerRegistry = providerRegistry;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
    }

    AiGatewayService(
            AiConfigService aiConfigService,
            AiUsageService aiUsageService,
            AiLogRepository aiLogRepository,
            AIProviderRegistry providerRegistry) {
        this(aiConfigService, aiUsageService, aiLogRepository, providerRegistry, null);
    }

    public AiExecutionOutcome execute(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            String userPrompt) {
        return execute(userId, feature, systemPrompt, userPrompt, null, true);
    }

    public AiExecutionOutcome execute(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            String userPrompt,
            Integer maxTokensOverride,
            boolean consumeQuota) {
        return execute(userId, feature, systemPrompt, userPrompt, maxTokensOverride, consumeQuota, null);
    }

    public AiExecutionOutcome execute(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            String userPrompt,
            Integer maxTokensOverride,
            boolean consumeQuota,
            Integer timeoutSeconds) {
        return execute(userId, feature, systemPrompt, userPrompt, maxTokensOverride, consumeQuota, timeoutSeconds, userPrompt);
    }

    public AiExecutionOutcome execute(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            String userPrompt,
            Integer maxTokensOverride,
            boolean consumeQuota,
            Integer timeoutSeconds,
            String injectionScanInput) {
        return executeInternal(
                userId,
                feature,
                systemPrompt,
                userPrompt,
                null,
                maxTokensOverride,
                consumeQuota,
                timeoutSeconds,
                injectionScanInput);
    }

    public AiExecutionOutcome executeMessages(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            List<ChatTurn> messages,
            Integer maxTokensOverride,
            boolean consumeQuota,
            Integer timeoutSeconds,
            String injectionScanInput) {
        return executeInternal(
                userId,
                feature,
                systemPrompt,
                null,
                messages != null ? messages : List.of(),
                maxTokensOverride,
                consumeQuota,
                timeoutSeconds,
                injectionScanInput);
    }

    private AiExecutionOutcome executeInternal(
            UUID userId,
            AiFeature feature,
            String systemPrompt,
            String rawUserPrompt,
            List<ChatTurn> rawMessages,
            Integer maxTokensOverride,
            boolean consumeQuota,
            Integer timeoutSeconds,
            String injectionScanInput) {
        AiConfig config = aiConfigService.getCurrentConfig();
        String candidateName = (userId != null && candidateContextService != null)
                ? candidateContextService.fetchCandidateFullName(userId).orElse(null)
                : null;
        String maskedSystem = AiPiiMasker.mask(
                AiPiiMasker.pseudonymizeName(systemPrompt, candidateName, AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER));

        final String maskedUser;
        final List<ChatTurn> maskedTurns;
        if (rawMessages != null) {
            List<ChatTurn> sanitized = new ArrayList<>(rawMessages.size());
            for (ChatTurn turn : rawMessages) {
                if (turn == null) {
                    continue;
                }
                String maskedTurnContent = AiPiiMasker.mask(
                        AiPiiMasker.pseudonymizeName(
                                turn.content(), candidateName, AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER));
                sanitized.add(new ChatTurn(turn.role(), maskedTurnContent));
            }
            maskedTurns = List.copyOf(sanitized);
            maskedUser = AIProvider.flattenTurns(maskedTurns);
        } else {
            maskedTurns = null;
            maskedUser = AiPiiMasker.mask(
                    AiPiiMasker.pseudonymizeName(rawUserPrompt, candidateName, AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER));
        }
        String promptForLog = formatPromptForLog(maskedSystem, maskedUser);

        if (!config.isEnabled()) {
            throw new AiDisabledException(AiDisabledException.DEFAULT_MESSAGE);
        }

        long startNanos = System.nanoTime();
        boolean suspicious = PromptInjectionGuard.isSuspicious(
                injectionScanInput != null ? injectionScanInput : rawUserPrompt);
        if (!suspicious && rawMessages != null) {
            for (ChatTurn turn : rawMessages) {
                if (turn != null && "user".equals(turn.role()) && PromptInjectionGuard.isSuspicious(turn.content())) {
                    suspicious = true;
                    break;
                }
            }
        }
        if (suspicious) {
            long latencyMs = elapsedMs(startNanos);
            saveLog(
                    userId,
                    feature,
                    config,
                    promptForLog,
                    PromptInjectionException.DEFAULT_MESSAGE,
                    0,
                    0,
                    latencyMs,
                    AiLogStatus.BLOCKED);
            if (notificationClient != null) {
                long hourBucket = Instant.now().getEpochSecond() / 3600L;
                Map<String, String> meta = new LinkedHashMap<>();
                meta.put("kind", "AI_PROMPT_INJECTION_BLOCKED");
                meta.put("feature", feature != null ? feature.name() : "UNKNOWN");
                if (userId != null) {
                    meta.put("actorUserId", userId.toString());
                }
                String userLabel = userId != null ? userId.toString() : "ẩn danh";
                notificationClient.notifyAdminsAsync(
                        null,
                        "AI_ALERT",
                        "Phát hiện nghi vấn Prompt Injection bị chặn",
                        "Hệ thống AI vừa chặn một yêu cầu nghi vấn Prompt Injection ở tính năng "
                                + (feature != null ? feature.name() : "AI")
                                + " (tài khoản: " + userLabel + "). Vui lòng kiểm tra nhật ký AI.",
                        "/admin/ai-logs",
                        meta,
                        "ai-blocked:" + (userId != null ? userId : "anon") + ":"
                                + (feature != null ? feature.name() : "UNKNOWN") + ":" + hourBucket);
            }
            throw new PromptInjectionException();
        }

        AiQuotaResponse quota = null;
        if (consumeQuota && userId != null) {
            try {
                if (feature == AiFeature.CV) {
                    quota = aiUsageService.consumeDraftQuota(userId);
                } else if (feature == AiFeature.CHAT) {
                    quota = aiUsageService.consumeQuota(userId, config.getDailyLimitPerUser());
                }
            } catch (QuotaExceededException ex) {
                long latencyMs = elapsedMs(startNanos);
                saveLog(userId, feature, config, promptForLog, ex.getMessage(), 0, 0, latencyMs, AiLogStatus.BLOCKED);
                throw ex;
            }
        }

        int resolvedMaxTokens = maxTokensOverride != null && maxTokensOverride > 0
                ? Math.min(config.getMaxTokens(), maxTokensOverride)
                : config.getMaxTokens();
        AiExecutionOptions options = new AiExecutionOptions(
                config.getModel(),
                config.getTemperature(),
                resolvedMaxTokens,
                timeoutSeconds);

        String providerName = config.getProvider();
        long providerStartNanos = System.nanoTime();
        try {
            AIProvider provider = providerRegistry.get(providerName);
            AiCallResult result = maskedTurns != null
                    ? provider.executeMessages(maskedSystem, maskedTurns, options)
                    : provider.execute(maskedSystem, maskedUser, options);
            long latencyMs = elapsedMs(startNanos);
            if (aiMetrics != null) {
                aiMetrics.recordRequestDuration(providerName, System.nanoTime() - providerStartNanos);
                aiMetrics.recordUsage(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), result.tokensIn(), result.tokensOut());
            }
            saveLog(
                    userId,
                    feature,
                    config,
                    promptForLog,
                    result.content(),
                    result.tokensIn(),
                    result.tokensOut(),
                    latencyMs,
                    AiLogStatus.OK);
            String restoredContent = AiPiiMasker.depseudonymizeName(
                    result.content(), candidateName, AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER);
            AiCallResult finalResult = new AiCallResult(restoredContent, result.tokensIn(), result.tokensOut());
            return new AiExecutionOutcome(finalResult, quota);
        } catch (RuntimeException ex) {
            if (consumeQuota && userId != null && quota != null && aiUsageService != null) {
                try {
                    if (feature == AiFeature.CV) {
                        aiUsageService.refundDraftQuota(userId);
                    } else if (feature == AiFeature.CHAT) {
                        aiUsageService.refundQuota(userId);
                    }
                } catch (Exception refundEx) {
                    log.warn("Failed to refund quota for feature {} user {}: {}", feature, userId, refundEx.getMessage());
                }
            }
            long latencyMs = elapsedMs(startNanos);
            if (aiMetrics != null) {
                aiMetrics.recordRequestDuration(providerName, System.nanoTime() - providerStartNanos);
                aiMetrics.recordError(providerName, ex);
            }
            saveLog(userId, feature, config, promptForLog, ex.getMessage(), 0, 0, latencyMs, AiLogStatus.ERROR);
            throw ex;
        }
    }

    private void saveLog(
            UUID userId,
            AiFeature feature,
            AiConfig config,
            String promptMasked,
            String response,
            int tokensIn,
            int tokensOut,
            long latencyMs,
            AiLogStatus status) {
        try {
            AiLog entry = new AiLog();
            entry.setUserId(userId);
            entry.setFeature(feature);
            entry.setProvider(config.getProvider());
            entry.setModel(config.getModel());
            entry.setPromptMasked(promptMasked);
            entry.setResponse(AiPiiMasker.mask(response));
            entry.setTokensIn(tokensIn);
            entry.setTokensOut(tokensOut);
            entry.setLatencyMs(latencyMs);
            entry.setStatus(status);
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(tx -> aiLogRepository.save(entry));
            } else {
                aiLogRepository.save(entry);
            }
        } catch (Exception logError) {
            log.warn("Failed to persist ai_logs entry for feature {} user {}: {}", feature, userId, logError.getMessage());
        }
    }

    private String formatPromptForLog(String maskedSystem, String maskedUser) {
        if (maskedSystem == null || maskedSystem.isBlank()) {
            return maskedUser != null ? maskedUser : "";
        }
        return "[SYSTEM]\n" + maskedSystem + "\n\n[USER]\n" + (maskedUser != null ? maskedUser : "");
    }

    private long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    public record AiExecutionOutcome(AiCallResult result, AiQuotaResponse quota) {
        public String content() {
            return result.content();
        }
    }
}
