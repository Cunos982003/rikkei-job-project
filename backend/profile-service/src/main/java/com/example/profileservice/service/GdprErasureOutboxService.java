package com.example.profileservice.service;

import com.example.profileservice.client.GdprErasureClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * M2-04: Outbox & scheduler tự động thử lại khi đồng bộ xóa dữ liệu GDPR (eraseProfile)
 * xuống các microservice downstream bị gián đoạn tạm thời.
 */
@Slf4j
@Service
public class GdprErasureOutboxService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_RETRY_PENDING = "RETRY_PENDING";
    public static final String STATUS_COMPLETED = "COMPLETED";

    private static final int MAX_ATTEMPTS = 20;

    private final JdbcTemplate jdbcTemplate;
    private final GdprErasureClient gdprErasureClient;

    @Autowired
    public GdprErasureOutboxService(
            @Autowired(required = false) JdbcTemplate jdbcTemplate,
            @Autowired(required = false) GdprErasureClient gdprErasureClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.gdprErasureClient = gdprErasureClient;
    }

    public void enqueueInitialJob(UUID userId, List<String> serviceNames) {
        if (jdbcTemplate == null || userId == null || !isOutboxTableAvailable()) {
            return;
        }
        String joined = String.join(",", serviceNames);
        int updated = jdbcTemplate.update(
                "UPDATE gdpr_erasure_jobs SET status = ?, pending_services = ?, last_error = NULL, "
                        + "attempts = 0, next_retry_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP "
                        + "WHERE user_id = ?",
                STATUS_PENDING, joined, userId);
        if (updated == 0) {
            try {
                jdbcTemplate.update(
                        "INSERT INTO gdpr_erasure_jobs "
                                + "(user_id, status, pending_services, attempts, next_retry_at, created_at, updated_at) "
                                + "VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        userId, STATUS_PENDING, joined);
            } catch (org.springframework.dao.DuplicateKeyException ignored) {
                jdbcTemplate.update(
                        "UPDATE gdpr_erasure_jobs SET status = ?, pending_services = ?, last_error = NULL, "
                                + "attempts = 0, next_retry_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP "
                                + "WHERE user_id = ?",
                        STATUS_PENDING, joined, userId);
            }
        }
    }

    public void markOutcome(UUID userId, List<String> failedServices, String errorMessage) {
        if (jdbcTemplate == null || userId == null || !isOutboxTableAvailable()) {
            return;
        }
        if (failedServices == null || failedServices.isEmpty()) {
            jdbcTemplate.update(
                    "UPDATE gdpr_erasure_jobs SET status = ?, pending_services = NULL, last_error = NULL, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                    STATUS_COMPLETED, userId);
            return;
        }
        Instant nextRetry = Instant.now().plus(2, ChronoUnit.MINUTES);
        jdbcTemplate.update(
                "UPDATE gdpr_erasure_jobs SET status = ?, pending_services = ?, last_error = ?, "
                        + "attempts = attempts + 1, next_retry_at = ?, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                STATUS_RETRY_PENDING,
                String.join(",", failedServices),
                truncate(errorMessage, 500),
                Timestamp.from(nextRetry),
                userId);
    }

    @Scheduled(fixedDelayString = "${app.gdpr.erasure-retry-ms:60000}")
    public void retryPendingErasureJobs() {
        if (jdbcTemplate == null || gdprErasureClient == null || !isOutboxTableAvailable()) {
            return;
        }
        List<OutboxRow> dueJobs = jdbcTemplate.query(
                "SELECT user_id, pending_services, attempts FROM gdpr_erasure_jobs "
                        + "WHERE status IN ('PENDING', 'RETRY_PENDING') AND next_retry_at <= CURRENT_TIMESTAMP AND attempts < ? "
                        + "ORDER BY next_retry_at ASC LIMIT 20",
                (rs, rowNum) -> new OutboxRow(
                        UUID.fromString(rs.getString("user_id")),
                        rs.getString("pending_services"),
                        rs.getInt("attempts")),
                MAX_ATTEMPTS);
        for (OutboxRow job : dueJobs) {
            List<String> pending = parseServices(job.pendingServices());
            List<String> remaining = new ArrayList<>();
            for (String svc : pending) {
                boolean ok = "auth-service".equals(svc)
                        ? gdprErasureClient.eraseAuthAccount(job.userId())
                        : gdprErasureClient.eraseDownstreamService(svc, job.userId());
                if (!ok) {
                    remaining.add(svc);
                }
            }
            if (remaining.isEmpty()) {
                markOutcome(job.userId(), List.of(), null);
                log.info("GDPR outbox retry succeeded for userId={}", job.userId());
            } else {
                long backoffMinutes = Math.min(60L, (long) Math.pow(2, Math.min(6, job.attempts() + 1)));
                Instant nextRetry = Instant.now().plus(backoffMinutes, ChronoUnit.MINUTES);
                jdbcTemplate.update(
                        "UPDATE gdpr_erasure_jobs SET status = ?, pending_services = ?, attempts = attempts + 1, "
                                + "last_error = ?, next_retry_at = ?, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                        STATUS_RETRY_PENDING,
                        String.join(",", remaining),
                        "Retry failed for: " + String.join(", ", remaining),
                        Timestamp.from(nextRetry),
                        job.userId());
            }
        }
    }

    private boolean isOutboxTableAvailable() {
        try {
            jdbcTemplate.queryForObject("SELECT COUNT(*) FROM gdpr_erasure_jobs", Integer.class);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static List<String> parseServices(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    private record OutboxRow(UUID userId, String pendingServices, int attempts) {}
}
