package com.example.ai_career_service.service;

import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.repository.AiConfigRepository;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConfigService {

    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(30);

    private final AiConfigRepository repository;
    private final String defaultProvider;
    private final String defaultOpenAiModel;
    private final String defaultClaudeModel;
    private final String defaultGeminiModel;
    private final int defaultDailyLimit;

    private volatile CachedAiConfig cachedConfig;

    @Autowired
    public AiConfigService(
            AiConfigRepository repository,
            @Value("${app.ai.provider:mock}") String defaultProvider,
            @Value("${app.ai.openai.model:gpt-4o-mini}") String defaultOpenAiModel,
            @Value("${app.ai.claude.model:claude-3-5-haiku-latest}") String defaultClaudeModel,
            @Value("${app.ai.gemini.model:gemini-3.8-flash}") String defaultGeminiModel,
            @Value("${app.ai.daily-limit:30}") int defaultDailyLimit) {
        this.repository = repository;
        this.defaultProvider = normalizeProvider(defaultProvider);
        this.defaultOpenAiModel = defaultOpenAiModel;
        this.defaultClaudeModel = defaultClaudeModel;
        this.defaultGeminiModel = defaultGeminiModel;
        this.defaultDailyLimit = Math.max(1, defaultDailyLimit);
    }

    @Transactional(readOnly = true)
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
        String normalizedProvider = normalizeProvider(provider);
        String resolvedModel = (model == null || model.isBlank())
                ? defaultModelFor(normalizedProvider)
                : model.trim();

        AiConfig config = repository.findById(AiConfig.DEFAULT_CONFIG_ID)
                .or(() -> repository.findFirstByOrderByUpdatedAtDesc())
                .orElseGet(this::buildDefaultConfig);
        if (config.getId() == null) {
            config.setId(AiConfig.DEFAULT_CONFIG_ID);
        }
        config.setProvider(normalizedProvider);
        config.setModel(resolvedModel);
        config.setTemperature(Math.max(0.0, Math.min(2.0, temperature)));
        config.setMaxTokens(Math.max(64, maxTokens));
        config.setDailyLimitPerUser(Math.max(1, dailyLimitPerUser));
        config.setEnabled(enabled);
        config.setUpdatedBy(updatedBy);
        config.setUpdatedAt(Instant.now());

        AiConfig saved = repository.save(config);
        this.cachedConfig = new CachedAiConfig(saved, System.nanoTime() + CACHE_TTL_NANOS);
        return saved;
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
        config.setMaxTokens(1024);
        config.setDailyLimitPerUser(defaultDailyLimit);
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
