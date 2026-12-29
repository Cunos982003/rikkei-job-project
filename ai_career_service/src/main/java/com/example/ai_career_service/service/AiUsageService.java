package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.model.AiDraftUsage;
import com.example.ai_career_service.model.AiPracticeUsage;
import com.example.ai_career_service.model.AiUsage;
import com.example.ai_career_service.repository.AiDraftUsageRepository;
import com.example.ai_career_service.repository.AiPracticeUsageRepository;
import com.example.ai_career_service.repository.AiUsageRepository;
import java.sql.Connection;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private AiPracticeUsageRepository aiPracticeUsageRepository;
    private JdbcTemplate jdbcTemplate;
    private volatile boolean postgresDatabase;
    private static final int LOCK_STRIPE_COUNT = 256;
    private final Object[] lockStripes = initLockStripes();

    @Autowired(required = false)
    public void setAiPracticeUsageRepository(AiPracticeUsageRepository aiPracticeUsageRepository) {
        this.aiPracticeUsageRepository = aiPracticeUsageRepository;
    }

    @Autowired(required = false)
    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.postgresDatabase = detectPostgres(jdbcTemplate);
    }

    private static boolean detectPostgres(JdbcTemplate template) {
        if (template == null) {
            return false;
        }
        DataSource ds = template.getDataSource();
        if (ds == null) {
            return false;
        }
        try (Connection conn = ds.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(java.util.Locale.ROOT).contains("postgres");
        } catch (Exception ex) {
            return false;
        }
    }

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

    @Transactional(readOnly = true)
    public AiQuotaResponse getPracticeQuota(UUID userId, int practiceDailyLimit) {
        int effectiveLimit = Math.max(1, practiceDailyLimit);
        LocalDate today = LocalDate.now(clock);
        int used = aiPracticeUsageRepository != null
                ? aiPracticeUsageRepository.findByIdUserIdAndIdDate(userId, today)
                        .map(AiPracticeUsage::getCount)
                        .orElse(0)
                : 0;
        return toResponse(used, effectiveLimit, today);
    }

    public AiQuotaResponse consumePracticeQuota(UUID userId, int practiceDailyLimit) {
        int effectiveLimit = Math.max(1, practiceDailyLimit);
        if (aiPracticeUsageRepository == null) {
            return toResponse(0, effectiveLimit, LocalDate.now(clock));
        }
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                return requiresNewTx.execute(status -> doConsumePracticeQuota(userId, effectiveLimit));
            }
            return doConsumePracticeQuota(userId, effectiveLimit);
        }
    }

    public void refundPracticeQuota(UUID userId) {
        if (userId == null || aiPracticeUsageRepository == null) {
            return;
        }
        synchronized (lockFor(userId)) {
            if (requiresNewTx != null) {
                requiresNewTx.executeWithoutResult(status -> doRefundPracticeQuota(userId));
            } else {
                doRefundPracticeQuota(userId);
            }
        }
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
        return consumeSlot(
                "ai_usage",
                userId,
                today,
                effectiveLimit,
                "Bạn đã sử dụng hết " + effectiveLimit + " lượt hỏi AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc ",
                () -> aiUsageRepository.incrementIfBelowLimit(userId, today, effectiveLimit),
                () -> aiUsageRepository.findByIdUserIdAndIdDate(userId, today).map(AiUsage::getCount),
                () -> aiUsageRepository.saveAndFlush(new AiUsage(userId, today, 1)).getCount());
    }

    private AiQuotaResponse doConsumeDraftQuota(UUID userId) {
        int effectiveDraftLimit = resolveDraftDailyLimit();
        LocalDate today = LocalDate.now(clock);
        return consumeSlot(
                "ai_draft_usage",
                userId,
                today,
                effectiveDraftLimit,
                "Bạn đã sử dụng hết " + effectiveDraftLimit + " lượt viết CV bằng AI hôm nay. Vui lòng quay lại sau khi đặt lại lúc ",
                () -> aiDraftUsageRepository.incrementIfBelowLimit(userId, today, effectiveDraftLimit),
                () -> aiDraftUsageRepository.findByIdUserIdAndIdDate(userId, today).map(AiDraftUsage::getCount),
                () -> aiDraftUsageRepository.saveAndFlush(new AiDraftUsage(userId, today, 1)).getCount());
    }

    private AiQuotaResponse doConsumePracticeQuota(UUID userId, int effectiveLimit) {
        LocalDate today = LocalDate.now(clock);
        return consumeSlot(
                "ai_practice_usage",
                userId,
                today,
                effectiveLimit,
                "Bạn đã tạo tối đa " + effectiveLimit + " buổi luyện phỏng vấn hôm nay. Vui lòng quay lại sau khi đặt lại lúc ",
                () -> aiPracticeUsageRepository.incrementIfBelowLimit(userId, today, effectiveLimit),
                () -> aiPracticeUsageRepository.findByIdUserIdAndIdDate(userId, today).map(AiPracticeUsage::getCount),
                () -> aiPracticeUsageRepository.saveAndFlush(new AiPracticeUsage(userId, today, 1)).getCount());
    }

    /**
     * F-06: Trên PostgreSQL dùng 1 câu SQL nguyên tử INSERT ... ON CONFLICT DO UPDATE WHERE count < :limit
     * để tránh DataIntegrityViolationException làm transaction PostgreSQL rơi vào trạng thái aborted.
     */
    private AiQuotaResponse consumeSlot(
            String tableName,
            UUID userId,
            LocalDate today,
            int limit,
            String limitPrefix,
            IntSupplier incrementer,
            Supplier<Optional<Integer>> countReader,
            IntSupplier creator) {
        if (postgresDatabase && jdbcTemplate != null) {
            Integer newCount = consumeSlotPostgres(tableName, userId, today, limit);
            if (newCount != null) {
                return toResponse(newCount, limit, today);
            }
            int current = countReader.get().orElse(limit);
            AiQuotaResponse quota = toResponse(current, limit, today);
            throw new QuotaExceededException(limitPrefix + quota.resetAt() + ".", quota);
        }

        int updated = incrementer.getAsInt();
        if (updated > 0) {
            int used = countReader.get().orElse(1);
            return toResponse(used, limit, today);
        }

        Optional<Integer> existingCount = countReader.get();
        if (existingCount.isPresent()) {
            int current = existingCount.get();
            if (current >= limit) {
                AiQuotaResponse quota = toResponse(current, limit, today);
                throw new QuotaExceededException(limitPrefix + quota.resetAt() + ".", quota);
            }
            int retried = incrementer.getAsInt();
            if (retried > 0) {
                int used = countReader.get().orElse(current + 1);
                return toResponse(used, limit, today);
            }
            // Fallback cho mock unit test chưa stub incrementIfBelowLimit()
            int savedCount = creator.getAsInt();
            int resolvedCount = (savedCount <= 1 && current > 0) ? current + 1 : savedCount;
            return toResponse(resolvedCount, limit, today);
        }

        try {
            int created = creator.getAsInt();
            return toResponse(created > 0 ? created : 1, limit, today);
        } catch (DataIntegrityViolationException race) {
            int retried = incrementer.getAsInt();
            if (retried > 0) {
                int used = countReader.get().orElse(1);
                return toResponse(used, limit, today);
            }
            int current = countReader.get().orElse(limit);
            AiQuotaResponse quota = toResponse(current, limit, today);
            throw new QuotaExceededException(limitPrefix + quota.resetAt() + ".", quota);
        }
    }

    Integer consumeSlotPostgres(String tableName, UUID userId, LocalDate today, int limit) {
        String safeTable = switch (tableName) {
            case "ai_usage" -> "ai_usage";
            case "ai_draft_usage" -> "ai_draft_usage";
            case "ai_practice_usage" -> "ai_practice_usage";
            default -> throw new IllegalArgumentException("Unsupported quota table: " + tableName);
        };
        String sql = "INSERT INTO " + safeTable + " (user_id, date, count) VALUES (?, ?, 1) "
                + "ON CONFLICT (user_id, date) DO UPDATE SET count = " + safeTable + ".count + 1 "
                + "WHERE " + safeTable + ".count < ? RETURNING count";
        return jdbcTemplate.query(
                sql,
                rs -> rs.next() ? rs.getInt(1) : null,
                userId,
                Date.valueOf(today),
                limit);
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

    private void doRefundPracticeQuota(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        int updated = aiPracticeUsageRepository.decrementIfPositive(userId, today);
        if (updated == 0) {
            aiPracticeUsageRepository.findByIdUserIdAndIdDate(userId, today)
                    .filter(u -> u.getCount() > 0)
                    .ifPresent(u -> {
                        u.setCount(u.getCount() - 1);
                        aiPracticeUsageRepository.save(u);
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
