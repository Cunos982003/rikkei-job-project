package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.model.AiDraftUsage;
import com.example.ai_career_service.repository.AiDraftUsageRepository;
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
public class AiDraftUsageService {

    private final AiDraftUsageRepository aiDraftUsageRepository;
    private final int dailyLimit;
    private final ZoneId zoneId;
    private final Clock clock;

    @Autowired
    public AiDraftUsageService(
            AiDraftUsageRepository aiDraftUsageRepository,
            @Value("${app.ai.draft-daily-limit:30}") int dailyLimit,
            @Value("${app.ai.timezone:Asia/Ho_Chi_Minh}") String timezone) {
        this(aiDraftUsageRepository, dailyLimit, ZoneId.of(timezone), Clock.system(ZoneId.of(timezone)));
    }

    AiDraftUsageService(AiDraftUsageRepository aiDraftUsageRepository, int dailyLimit, ZoneId zoneId, Clock clock) {
        this.aiDraftUsageRepository = aiDraftUsageRepository;
        this.dailyLimit = Math.max(1, dailyLimit);
        this.zoneId = zoneId;
        this.clock = clock;
    }

    @Transactional
    public AiQuotaResponse consumeQuota(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        AiDraftUsage usage = aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                .orElseGet(() -> new AiDraftUsage(userId, today, 0));

        if (usage.getCount() >= dailyLimit) {
            AiQuotaResponse quota = toResponse(usage.getCount(), today);
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết " + dailyLimit + " lượt viết CV bằng AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                            + quota.resetAt() + ".",
                    quota);
        }

        usage.setCount(usage.getCount() + 1);
        aiDraftUsageRepository.save(usage);
        return toResponse(usage.getCount(), today);
    }

    private AiQuotaResponse toResponse(int used, LocalDate today) {
        int remaining = Math.max(0, dailyLimit - used);
        ZonedDateTime resetTime = today.plusDays(1).atStartOfDay(zoneId);
        return new AiQuotaResponse(used, dailyLimit, remaining, resetTime.toOffsetDateTime().toString());
    }
}
