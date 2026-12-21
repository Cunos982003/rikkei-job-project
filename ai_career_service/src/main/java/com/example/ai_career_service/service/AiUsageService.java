package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.model.AiDraftUsage;
import com.example.ai_career_service.model.AiUsage;
import com.example.ai_career_service.repository.AiDraftUsageRepository;
import com.example.ai_career_service.repository.AiUsageRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AiUsageService {

    private final AiUsageRepository aiUsageRepository;
    private final AiDraftUsageRepository aiDraftUsageRepository;
    private final AiConfigService aiConfigService;
    private final int defaultDailyLimit;
    private final int draftDailyLimit;
    private final ZoneId zoneId;
    private final Clock clock;
    private final TransactionTemplate requiresNewTx;
    private static final int LOCK_STRIPE_COUNT = 256;
    private final Object[] lockStripes = initLockStripes();

    private static Object[] initLockStripes() {
        Object[] stripes = new Object[LOCK_STRIPE_COUNT];
        for (int i = 0; i < LOCK_STRIPE_COUNT; i++) {
            stripes[i] = new Object();
        }
        return stripes;
    }

    private Object lockFor(UUID userId) {
        int idx = Math.floorMod(userId.hashCode(), LOCK_STRIPE_COUNT);
        return lockStripes[idx];
    }

    @Autowired
    public AiUsageService(
            AiUsageRepository aiUsageRepository,
            AiDraftUsageRepository aiDraftUsageRepository,
            AiConfigService aiConfigService,
            PlatformTransactionManager transactionManager,
            @Value("${app.ai.daily-limit:30}") int dailyLimit,
            @Value("${app.ai.draft-daily-limit:30}") int draftDailyLimit,
            @Value("${app.ai.timezone:Asia/Ho_Chi_Minh}") String timezone) {
        this(
                aiUsageRepository,
                aiDraftUsageRepository,
                aiConfigService,
                transactionManager,
                dailyLimit,
                draftDailyLimit,
                ZoneId.of(timezone),
                Clock.system(ZoneId.of(timezone)));
    }

    AiUsageService(AiUsageRepository aiUsageRepository, int dailyLimit, ZoneId zoneId, Clock clock) {
        this(aiUsageRepository, null, null, null, dailyLimit, dailyLimit, zoneId, clock);
    }

    AiUsageService(
            AiUsageRepository aiUsageRepository,
            AiDraftUsageRepository aiDraftUsageRepository,
            AiConfigService aiConfigService,
            PlatformTransactionManager transactionManager,
            int dailyLimit,
            int draftDailyLimit,
            ZoneId zoneId,
            Clock clock) {
        this.aiUsageRepository = aiUsageRepository;
        this.aiDraftUsageRepository = aiDraftUsageRepository;
        this.aiConfigService = aiConfigService;
        this.defaultDailyLimit = Math.max(1, dailyLimit);
        this.draftDailyLimit = Math.max(1, draftDailyLimit);
        this.zoneId = zoneId;
        this.clock = clock;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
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

    @Transactional(readOnly = true)
    public AiQuotaResponse getDraftQuota(UUID userId) {
        int effectiveDraftLimit = resolveDraftDailyLimit();
        LocalDate today = LocalDate.now(clock);
        int used = aiDraftUsageRepository != null
                ? aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                        .map(AiDraftUsage::getCount)
                        .orElse(0)
                : 0;
        return toResponse(used, effectiveDraftLimit, today);
    }

    public AiQuotaResponse consumeQuota(UUID userId) {
        return consumeQuota(userId, null);
    }

    public AiQuotaResponse consumeQuota(UUID userId, Integer limitOverride) {
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                return requiresNewTx.execute(status -> doConsumeQuota(userId, limitOverride));
            }
            return doConsumeQuota(userId, limitOverride);
        }
    }

    public AiQuotaResponse consumeDraftQuota(UUID userId) {
        if (aiDraftUsageRepository == null) {
            return toResponse(0, resolveDraftDailyLimit(), LocalDate.now(clock));
        }
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                return requiresNewTx.execute(status -> doConsumeDraftQuota(userId));
            }
            return doConsumeDraftQuota(userId);
        }
    }

    public void refundQuota(UUID userId) {
        if (userId == null) {
            return;
        }
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(status -> doRefundQuota(userId));
            } else {
                doRefundQuota(userId);
            }
        }
    }

    public void refundDraftQuota(UUID userId) {
        if (userId == null || aiDraftUsageRepository == null) {
            return;
        }
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(status -> doRefundDraftQuota(userId));
            } else {
                doRefundDraftQuota(userId);
            }
        }
    }

    private AiQuotaResponse doConsumeQuota(UUID userId, Integer limitOverride) {
        int effectiveLimit = resolveDailyLimit(limitOverride);
        LocalDate today = LocalDate.now(clock);

        int updated = aiUsageRepository.incrementIfBelowLimit(userId, today, effectiveLimit);
        if (updated > 0) {
            int used = aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .map(AiUsage::getCount)
                    .orElse(1);
            return toResponse(used, effectiveLimit, today);
        }

        AiUsage existing = aiUsageRepository.findByIdUserIdAndIdDate(userId, today).orElse(null);
        if (existing != null) {
            if (existing.getCount() >= effectiveLimit) {
                AiQuotaResponse quota = toResponse(existing.getCount(), effectiveLimit, today);
                throw new QuotaExceededException(
                        "Bạn đã sử dụng hết " + effectiveLimit + " lượt hỏi AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                                + quota.resetAt() + ".",
                        quota);
            }
            existing.setCount(existing.getCount() + 1);
            aiUsageRepository.save(existing);
            return toResponse(existing.getCount(), effectiveLimit, today);
        }

        try {
            AiUsage created = aiUsageRepository.save(new AiUsage(userId, today, 1));
            return toResponse(created.getCount(), effectiveLimit, today);
        } catch (DataIntegrityViolationException race) {
            int retried = aiUsageRepository.incrementIfBelowLimit(userId, today, effectiveLimit);
            if (retried > 0) {
                int used = aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                        .map(AiUsage::getCount)
                        .orElse(1);
                return toResponse(used, effectiveLimit, today);
            }
            int current = aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .map(AiUsage::getCount)
                    .orElse(effectiveLimit);
            AiQuotaResponse quota = toResponse(current, effectiveLimit, today);
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết " + effectiveLimit + " lượt hỏi AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                            + quota.resetAt() + ".",
                    quota);
        }
    }

    private AiQuotaResponse doConsumeDraftQuota(UUID userId) {
        int effectiveDraftLimit = resolveDraftDailyLimit();
        LocalDate today = LocalDate.now(clock);

        int updated = aiDraftUsageRepository.incrementIfBelowLimit(userId, today, effectiveDraftLimit);
        if (updated > 0) {
            int used = aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .map(AiDraftUsage::getCount)
                    .orElse(1);
            return toResponse(used, effectiveDraftLimit, today);
        }

        AiDraftUsage existing = aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today).orElse(null);
        if (existing != null) {
            if (existing.getCount() >= effectiveDraftLimit) {
                AiQuotaResponse quota = toResponse(existing.getCount(), effectiveDraftLimit, today);
                throw new QuotaExceededException(
                        "Bạn đã sử dụng hết " + effectiveDraftLimit + " lượt viết CV bằng AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                                + quota.resetAt() + ".",
                        quota);
            }
            existing.setCount(existing.getCount() + 1);
            aiDraftUsageRepository.save(existing);
            return toResponse(existing.getCount(), effectiveDraftLimit, today);
        }

        try {
            AiDraftUsage created = aiDraftUsageRepository.save(new AiDraftUsage(userId, today, 1));
            return toResponse(created.getCount(), effectiveDraftLimit, today);
        } catch (DataIntegrityViolationException race) {
            int retried = aiDraftUsageRepository.incrementIfBelowLimit(userId, today, effectiveDraftLimit);
            if (retried > 0) {
                int used = aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                        .map(AiDraftUsage::getCount)
                        .orElse(1);
                return toResponse(used, effectiveDraftLimit, today);
            }
            int current = aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .map(AiDraftUsage::getCount)
                    .orElse(effectiveDraftLimit);
            AiQuotaResponse quota = toResponse(current, effectiveDraftLimit, today);
            throw new QuotaExceededException(
                    "Bạn đã sử dụng hết " + effectiveDraftLimit + " lượt viết CV bằng AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                            + quota.resetAt() + ".",
                    quota);
        }
    }

    private void doRefundQuota(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        int updated = aiUsageRepository.decrementIfPositive(userId, today);
        if (updated == 0) {
            aiUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .filter(u -> u.getCount() > 0)
                    .ifPresent(u -> {
                        u.setCount(u.getCount() - 1);
                        aiUsageRepository.save(u);
                    });
        }
    }

    private void doRefundDraftQuota(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        int updated = aiDraftUsageRepository.decrementIfPositive(userId, today);
        if (updated == 0) {
            aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .filter(u -> u.getCount() > 0)
                    .ifPresent(u -> {
                        u.setCount(u.getCount() - 1);
                        aiDraftUsageRepository.save(u);
                    });
        }
    }

    private int resolveDraftDailyLimit() {
        if (aiConfigService != null) {
            return Math.max(1, aiConfigService.getCurrentConfig().getDraftDailyLimit());
        }
        return draftDailyLimit;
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
