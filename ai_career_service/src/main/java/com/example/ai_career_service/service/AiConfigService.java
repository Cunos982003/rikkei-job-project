package com.example.ai_career_service.service;

import com.example.ai_career_service.client.AiNotificationClient;
import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.provider.GeminiProvider;
import com.example.ai_career_service.repository.AiConfigRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AiConfigService {

    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(30);

    private final AiConfigRepository repository;
    private final String defaultProvider;
    private final String defaultOpenAiModel;
    private final String defaultClaudeModel;
    private final String defaultGeminiModel;
    private final int defaultDailyLimit;
    private final int defaultPracticeQuestionSeconds;
    private final int defaultPracticeDailyLimit;
    private final int defaultDraftDailyLimit;
    private final int defaultDraftMaxPerCv;
    private final int defaultLogRetentionDays;

    private volatile CachedAiConfig cachedConfig;
    private AiNotificationClient notificationClient;

    @Autowired(required = false)
    public void setNotificationClient(AiNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired
    public AiConfigService(
            AiConfigRepository repository,
            @Value("${app.ai.provider:mock}") String defaultProvider,
            @Value("${app.ai.openai.model:gpt-4o-mini}") String defaultOpenAiModel,
            @Value("${app.ai.claude.model:claude-3-5-haiku-latest}") String defaultClaudeModel,
            @Value("${app.ai.gemini.model:gemini-2.0-flash}") String defaultGeminiModel,
            @Value("${app.ai.daily-limit:30}") int defaultDailyLimit,
            @Value("${app.ai.practice-question-seconds:300}") int defaultPracticeQuestionSeconds,
            @Value("${app.ai.practice-daily-limit:5}") int defaultPracticeDailyLimit,
            @Value("${app.ai.draft-daily-limit:30}") int defaultDraftDailyLimit,
            @Value("${app.ai.draft-max-per-cv:5}") int defaultDraftMaxPerCv,
            @Value("${app.ai.log-retention-days:90}") int defaultLogRetentionDays) {
        this.repository = repository;
        this.defaultProvider = normalizeProvider(defaultProvider);
        this.defaultOpenAiModel = defaultOpenAiModel;
        this.defaultClaudeModel = defaultClaudeModel;
        this.defaultGeminiModel = defaultGeminiModel;
        this.defaultDailyLimit = Math.max(1, defaultDailyLimit);
        this.defaultPracticeQuestionSeconds = Math.max(60, Math.min(900, defaultPracticeQuestionSeconds));
        this.defaultPracticeDailyLimit = Math.max(1, Math.min(50, defaultPracticeDailyLimit));
        this.defaultDraftDailyLimit = Math.max(1, Math.min(200, defaultDraftDailyLimit));
        this.defaultDraftMaxPerCv = Math.max(1, Math.min(20, defaultDraftMaxPerCv));
        this.defaultLogRetentionDays = Math.max(7, Math.min(365, defaultLogRetentionDays));
    }

    AiConfigService(
            AiConfigRepository repository,
            String defaultProvider,
            String defaultOpenAiModel,
            String defaultClaudeModel,
            String defaultGeminiModel,
            int defaultDailyLimit) {
        this(repository, defaultProvider, defaultOpenAiModel, defaultClaudeModel, defaultGeminiModel,
                defaultDailyLimit, 300, 5, 30, 5, 90);
    }

    public AiConfig getCurrentConfig() {
        CachedAiConfig cached = this.cachedConfig;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.config();
        }
        AiConfig loaded = repository.findById(AiConfig.DEFAULT_CONFIG_ID)
                .or(() -> repository.findFirstByOrderByUpdatedAtDesc())
                .orElseGet(this::buildDefaultConfig);
        this.cachedConfig = new CachedAiConfig(loaded, now + CACHE_TTL_NANOS);
        return loaded;
    }

    @Transactional
    public AiConfig updateConfig(
            String provider,
            String model,
            double temperature,
            int maxTokens,
            int dailyLimitPerUser,
            boolean enabled,
            UUID updatedBy) {
        return updateConfig(
                provider, model, temperature, maxTokens, dailyLimitPerUser, enabled,
                null, null, null, null, null, updatedBy);
    }

    @Transactional
    public AiConfig updateConfig(
            String provider,
            String model,
            double temperature,
            int maxTokens,
            int dailyLimitPerUser,
            boolean enabled,
            Integer practiceQuestionSeconds,
            Integer practiceDailyLimit,
            Integer draftDailyLimit,
            Integer draftMaxPerCv,
            Integer logRetentionDays,
            UUID updatedBy) {
        String normalizedProvider = normalizeProvider(provider);
        String resolvedModel = (model == null || model.isBlank())
                ? defaultModelFor(normalizedProvider)
                : model.trim();
        if (resolvedModel.contains("..") || !GeminiProvider.SAFE_MODEL_NAME_PATTERN.matcher(resolvedModel).matches()) {
            throw new IllegalArgumentException("Tên model chứa ký tự không hợp lệ");
        }

        AiConfig config = repository.findById(AiConfig.DEFAULT_CONFIG_ID)
                .or(() -> repository.findFirstByOrderByUpdatedAtDesc())
                .orElseGet(this::buildDefaultConfig);
        boolean prevEnabled = config.isEnabled();
        int prevDailyLimit = config.getDailyLimitPerUser();
        if (config.getId() == null) {
            config.setId(AiConfig.DEFAULT_CONFIG_ID);
        }
        config.setProvider(normalizedProvider);
        config.setModel(resolvedModel);
        config.setTemperature(Math.max(0.0, Math.min(2.0, temperature)));
        config.setMaxTokens(Math.max(64, maxTokens));
        config.setDailyLimitPerUser(Math.max(1, dailyLimitPerUser));
        config.setEnabled(enabled);
        if (practiceQuestionSeconds != null) {
            config.setPracticeQuestionSeconds(Math.max(60, Math.min(900, practiceQuestionSeconds)));
        }
        if (practiceDailyLimit != null) {
            config.setPracticeDailyLimit(Math.max(1, Math.min(50, practiceDailyLimit)));
        }
        if (draftDailyLimit != null) {
            config.setDraftDailyLimit(Math.max(1, Math.min(200, draftDailyLimit)));
        }
        if (draftMaxPerCv != null) {
            config.setDraftMaxPerCv(Math.max(1, Math.min(20, draftMaxPerCv)));
        }
        if (logRetentionDays != null) {
            config.setLogRetentionDays(Math.max(7, Math.min(365, logRetentionDays)));
        }
        config.setUpdatedBy(updatedBy);
        config.setUpdatedAt(Instant.now());

        AiConfig saved = repository.save(config);
        Runnable afterCommitTask = () -> {
            this.cachedConfig = new CachedAiConfig(saved, System.nanoTime() + CACHE_TTL_NANOS);
            notifyAdminsOnCriticalConfigChange(prevEnabled, prevDailyLimit, saved, updatedBy);
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    afterCommitTask.run();
                }
            });
        } else {
            afterCommitTask.run();
        }
        return saved;
    }

    private void notifyAdminsOnCriticalConfigChange(
            boolean prevEnabled,
            int prevDailyLimit,
            AiConfig saved,
            UUID updatedBy) {
        if (notificationClient == null) {
            return;
        }
        boolean enabledChanged = saved.isEnabled() != prevEnabled;
        boolean limitChanged = saved.getDailyLimitPerUser() != prevDailyLimit;
        if (!enabledChanged && !limitChanged) {
            return;
        }
        String title = enabledChanged
                ? (saved.isEnabled() ? "Dịch vụ AI đã được bật lại" : "Dịch vụ AI đã bị tạm tắt")
                : "Hạn mức sử dụng AI theo ngày đã thay đổi";
        StringBuilder body = new StringBuilder("Cấu hình AI toàn hệ thống vừa được cập nhật");
        if (enabledChanged) {
            body.append(": trạng thái ")
                    .append(prevEnabled ? "Đang bật" : "Đang tắt")
                    .append(" → ")
                    .append(saved.isEnabled() ? "Đang bật" : "Đang tắt");
        }
        if (limitChanged) {
            body.append(enabledChanged ? "; " : ": ")
                    .append("hạn mức/ngày ")
                    .append(prevDailyLimit)
                    .append(" → ")
                    .append(saved.getDailyLimitPerUser());
        }
        body.append(" (Provider: ").append(saved.getProvider())
                .append(", Model: ").append(saved.getModel()).append(").");

        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("kind", "AI_CONFIG_CHANGED");
        metadata.put("enabled", String.valueOf(saved.isEnabled()));
        metadata.put("dailyLimitPerUser", String.valueOf(saved.getDailyLimitPerUser()));
        metadata.put("provider", saved.getProvider());
        long stamp = saved.getUpdatedAt() != null ? saved.getUpdatedAt().toEpochMilli() : System.currentTimeMillis();
        notificationClient.notifyAdminsAsync(
                updatedBy,
                "AI_ALERT",
                title,
                body.toString(),
                "/admin/ai-config",
                metadata,
                "ai-config:" + stamp);
    }

    public void evictCache() {
        this.cachedConfig = null;
    }

    private AiConfig buildDefaultConfig() {
        AiConfig config = new AiConfig();
        config.setId(AiConfig.DEFAULT_CONFIG_ID);
        config.setProvider(defaultProvider);
        config.setModel(defaultModelFor(defaultProvider));
        config.setTemperature(0.7);
        config.setMaxTokens(4096);
        config.setDailyLimitPerUser(defaultDailyLimit);
        config.setPracticeQuestionSeconds(defaultPracticeQuestionSeconds);
        config.setPracticeDailyLimit(defaultPracticeDailyLimit);
        config.setDraftDailyLimit(defaultDraftDailyLimit);
        config.setDraftMaxPerCv(defaultDraftMaxPerCv);
        config.setLogRetentionDays(defaultLogRetentionDays);
        config.setEnabled(true);
        config.setUpdatedAt(Instant.now());
        return config;
    }

    private String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return "mock";
        }
        return provider.trim().toLowerCase(Locale.ROOT);
    }

    public String defaultModelFor(String provider) {
        return switch (normalizeProvider(provider)) {
            case "openai" -> defaultOpenAiModel;
            case "claude" -> defaultClaudeModel;
            case "gemini" -> defaultGeminiModel;
            default -> "mock-default";
        };
    }

    private record CachedAiConfig(AiConfig config, long expiresAtNanos) {
    }
}
