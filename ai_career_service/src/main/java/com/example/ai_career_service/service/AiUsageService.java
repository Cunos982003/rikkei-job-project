package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.model.AiUsage;
import com.example.ai_career_service.repository.AiUsageRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiUsageService {

    private final AiUsageRepository aiUsageRepository;
    private final AiConfigService aiConfigService;
    private final int defaultDailyLimit;
    private final ZoneId zoneId;
    private final Clock clock;

    @Autowired
    public AiUsageService(
            AiUsageRepository aiUsageRepository,
            AiConfigService aiConfigService,
            @Value("${app.ai.daily-limit:30}") int dailyLimit,
            @Value("${app.ai.timezone:Asia/Ho_Chi_Minh}") String timezone) {
        this(aiUsageRepository, aiConfigService, dailyLimit, ZoneId.of(timezone), Clock.system(ZoneId.of(timezone)));
    }

    AiUsageService(AiUsageRepository aiUsageRepository, int dailyLimit, ZoneId zoneId, Clock clock) {
        this(aiUsageRepository, null, dailyLimit, zoneId, clock);
    }

    AiUsageService(
            AiUsageRepository aiUsageRepository,
            AiConfigService aiConfigService,
            int dailyLimit,
            ZoneId zoneId,
            Clock clock) {
        this.aiUsageRepository = aiUsageRepository;
        this.aiConfigService = aiConfigService;
        this.defaultDailyLimit = Math.max(1, dailyLimit);
        this.zoneId = zoneId;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AiQuotaResponse getQuota(UUID userId) {
        int effectiveLimit = resolveDailyLimit(null);
        LocalDate today = LocalDate.now(clock);
        int used = aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                .map(AiUsage::getCount)
                .orElse(0);
        return toResponse(used, effectiveLimit, today);
    }

    @Transactional
    public AiQuotaResponse consumeQuota(UUID userId) {
        return consumeQuota(userId, null);
    }

    @Transactional
    public AiQuotaResponse consumeQuota(UUID userId, Integer limitOverride) {
        int effectiveLimit = resolveDailyLimit(limitOverride);
        LocalDate today = LocalDate.now(clock);
        AiUsage usage = aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                .orElseGet(() -> new AiUsage(userId, today, 0));

        if (usage.getCount() >= effectiveLimit) {
            AiQuotaResponse quota = toResponse(usage.getCount(), effectiveLimit, today);
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết " + effectiveLimit + " lượt hỏi AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                            + quota.resetAt() + ".",
                    quota);
        }

        usage.setCount(usage.getCount() + 1);
        aiUsageRepository.save(usage);
        return toResponse(usage.getCount(), effectiveLimit, today);
    }

    private int resolveDailyLimit(Integer limitOverride) {
        if (limitOverride != null && limitOverride > 0) {
            return limitOverride;
        }
        if (aiConfigService != null) {
            return Math.max(1, aiConfigService.getCurrentConfig().getDailyLimitPerUser());
        }
        return defaultDailyLimit;
    }

    private AiQuotaResponse toResponse(int used, int effectiveLimit, LocalDate today) {
        int remaining = Math.max(0, effectiveLimit - used);
        ZonedDateTime resetTime = today.plusDays(1).atStartOfDay(zoneId);
        return new AiQuotaResponse(used, effectiveLimit, remaining, resetTime.toOffsetDateTime().toString());
    }
}
