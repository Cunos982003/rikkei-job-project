package com.example.recruitment_service.service;

import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService.ActiveInternshipInfo;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Serializes per-candidate internship write transitions across both JVM threads (H2/single-node)
 * and PostgreSQL transactions (multi-instance pods via pg_advisory_xact_lock).
 */
final class CandidateInternshipLockSupport {

    private static final int STRIPE_COUNT = 256;
    private static final ReentrantLock[] STRIPES = new ReentrantLock[STRIPE_COUNT];
    private static final Map<DataSource, Boolean> POSTGRES_CACHE = new ConcurrentHashMap<>();

    static {
        for (int i = 0; i < STRIPE_COUNT; i++) {
            STRIPES[i] = new ReentrantLock();
        }
    }

    private CandidateInternshipLockSupport() {
    }

    static <T> T withCandidateLock(UUID userId, Supplier<T> action) {
        if (userId == null) {
            return action.get();
        }
        ReentrantLock lock = STRIPES[(userId.hashCode() & 0x7fffffff) % STRIPE_COUNT];
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }

    static void acquirePgAdvisoryLock(JdbcTemplate jdbcTemplate, UUID userId) {
        if (jdbcTemplate == null || userId == null || !isPostgres(jdbcTemplate)) {
            return;
        }
        String lockKey = "internship_candidate:" + userId;
        jdbcTemplate.execute((Connection conn) -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")) {
                ps.setString(1, lockKey);
                ps.execute();
            }
            return null;
        });
    }

    static void ensureNoOtherActiveInternship(
            CandidateInternshipEligibilityService eligibilityService,
            UUID userId,
            UUID allowedApplicationId,
            String messageSuffix) {
        if (eligibilityService == null || userId == null) {
            return;
        }
        eligibilityService.getActiveInternship(userId).ifPresent(active -> {
            if (allowedApplicationId != null && allowedApplicationId.equals(active.applicationId())) {
                return;
            }
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    buildActiveInternshipMessage(active, messageSuffix),
                    "ACTIVE_INTERNSHIP_EXISTS");
        });
    }

    private static String buildActiveInternshipMessage(ActiveInternshipInfo active, String messageSuffix) {
        String label = StringUtils.hasText(active.jobTitle())
                ? active.jobTitle()
                : (StringUtils.hasText(active.batchId()) ? "đợt " + active.batchId() : "hiện tại");
        return "Bạn đang có vị trí thực tập đang hoạt động (" + label + "), " + messageSuffix;
    }

    private static boolean isPostgres(JdbcTemplate jdbcTemplate) {
        DataSource ds = jdbcTemplate.getDataSource();
        if (ds == null) {
            return false;
        }
        return POSTGRES_CACHE.computeIfAbsent(ds, dataSource -> {
            try (Connection conn = dataSource.getConnection()) {
                String product = conn.getMetaData().getDatabaseProductName();
                return product != null && product.toLowerCase(Locale.ROOT).contains("postgresql");
            } catch (Exception ignored) {
                return false;
            }
        });
    }
}
