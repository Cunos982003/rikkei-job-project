package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.admin.AiLogPageResponse;
import com.example.ai_career_service.dto.admin.AiLogResponse;
import com.example.ai_career_service.dto.admin.AiUsageSummaryResponse;
import com.example.ai_career_service.dto.admin.AiUsageSummaryResponse.DailyUsageItem;
import com.example.ai_career_service.dto.admin.AiUsageSummaryResponse.FeatureUsageItem;
import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.model.AiLog;
import com.example.ai_career_service.repository.AiLogRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
public class AdminAiService {

    private final AiLogRepository aiLogRepository;
    private final ZoneId zoneId;
    private final Clock clock;
    private final int logRetentionDays;
    private AiConfigService aiConfigService;

    @Autowired(required = false)
    public void setAiConfigService(AiConfigService aiConfigService) {
        this.aiConfigService = aiConfigService;
    }

    @Autowired
    public AdminAiService(
            AiLogRepository aiLogRepository,
            @Value("${app.ai.timezone:Asia/Ho_Chi_Minh}") String timezone,
            @Value("${app.ai.log-retention-days:90}") int logRetentionDays) {
        this(aiLogRepository, ZoneId.of(timezone), Clock.system(ZoneId.of(timezone)), logRetentionDays);
    }

    AdminAiService(AiLogRepository aiLogRepository, ZoneId zoneId, Clock clock) {
        this(aiLogRepository, zoneId, clock, 90);
    }

    AdminAiService(AiLogRepository aiLogRepository, ZoneId zoneId, Clock clock, int logRetentionDays) {
        this.aiLogRepository = aiLogRepository;
        this.zoneId = zoneId;
        this.clock = clock;
        this.logRetentionDays = Math.max(1, logRetentionDays);
    }

    @Scheduled(cron = "${app.ai.log-cleanup-cron:0 0 3 * * *}", zone = "${app.ai.timezone:Asia/Ho_Chi_Minh}")
    @Transactional
    public long cleanupExpiredLogs() {
        int retention = aiConfigService != null
                ? Math.max(7, aiConfigService.getCurrentConfig().getLogRetentionDays())
                : logRetentionDays;
        Instant cutoff = Instant.now(clock).minus(retention, ChronoUnit.DAYS);
        long deleted = aiLogRepository.deleteByCreatedAtBefore(cutoff);
        if (deleted > 0) {
            log.info("Cleaned up {} ai_logs older than {} days (before {})", deleted, retention, cutoff);
        }
        return deleted;
    }

    @Transactional(readOnly = true)
    public AiLogPageResponse getLogs(
            String featureRaw,
            String userIdRaw,
            String statusRaw,
            String fromRaw,
            String toRaw,
            int page,
            int size) {
        AiFeature feature = parseEnum(AiFeature.class, featureRaw, "feature");
        AiLogStatus status = parseEnum(AiLogStatus.class, statusRaw, "status");
        UUID userId = parseUuid(userIdRaw);
        Instant from = parseInstant(fromRaw, true, "from");
        Instant to = parseInstant(toRaw, false, "to");

        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));

        Specification<AiLog> spec = buildSpec(feature, userId, status, from, to);
        Page<AiLog> result = aiLogRepository.findAll(
                spec,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));

        List<AiLogResponse> items = result.getContent().stream()
                .map(AiLogResponse::from)
                .toList();

        return new AiLogPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AiUsageSummaryResponse getUsageSummary(String fromRaw, String toRaw) {
        LocalDate today = LocalDate.now(clock);
        LocalDate toDate = (toRaw != null && !toRaw.isBlank()) ? parseDate(toRaw, "to") : today;
        LocalDate fromDate = (fromRaw != null && !fromRaw.isBlank()) ? parseDate(fromRaw, "from") : toDate.minusDays(13);

        if (fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số 'from' không được lớn hơn 'to'");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) + 1 > 90) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khoảng thời gian thống kê tối đa 90 ngày");
        }

        Instant start = fromDate.atStartOfDay(zoneId).toInstant();
        Instant endExclusive = toDate.plusDays(1).atStartOfDay(zoneId).toInstant();

        long totalRequests = 0;
        long okCount = 0;
        long errorCount = 0;
        long blockedCount = 0;
        long totalTokensIn = 0;
        long totalTokensOut = 0;

        Map<AiFeature, long[]> featureBuckets = new EnumMap<>(AiFeature.class);
        for (AiFeature f : AiFeature.values()) {
            featureBuckets.put(f, new long[3]);
        }

        // F-10: Tổng hợp theo nhóm feature/status trực tiếp tại DB thay vì tải toàn bộ 90 ngày lên heap
        List<Object[]> grouped = aiLogRepository.aggregateByFeatureAndStatus(start, endExclusive);
        if (grouped != null) {
            for (Object[] row : grouped) {
                AiFeature feature = (AiFeature) row[0];
                AiLogStatus status = (AiLogStatus) row[1];
                long cnt = ((Number) row[2]).longValue();
                long inTokens = ((Number) row[3]).longValue();
                long outTokens = ((Number) row[4]).longValue();

                totalRequests += cnt;
                totalTokensIn += inTokens;
                totalTokensOut += outTokens;
                if (status != null) {
                    switch (status) {
                        case OK -> okCount += cnt;
                        case ERROR -> errorCount += cnt;
                        case BLOCKED -> blockedCount += cnt;
                    }
                }
                if (feature != null) {
                    long[] featAgg = featureBuckets.computeIfAbsent(feature, k -> new long[3]);
                    featAgg[0] += cnt;
                    featAgg[1] += inTokens;
                    featAgg[2] += outTokens;
                }
            }
        }

        Map<LocalDate, long[]> dailyBuckets = new TreeMap<>();
        for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
            dailyBuckets.put(d, new long[3]);
        }

        try (Stream<AiLogRepository.AiLogDailyBucketProjection> stream =
                aiLogRepository.streamDailyBucketsBetween(start, endExclusive)) {
            stream.forEach(entry -> {
                LocalDate logDate = entry.getCreatedAt().atZone(zoneId).toLocalDate();
                long[] dayAgg = dailyBuckets.computeIfAbsent(logDate, k -> new long[3]);
                dayAgg[0]++;
                dayAgg[1] += entry.getTokensIn();
                dayAgg[2] += entry.getTokensOut();
            });
        }

        List<DailyUsageItem> byDate = dailyBuckets.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .map(e -> new DailyUsageItem(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();

        List<FeatureUsageItem> byFeature = featureBuckets.entrySet().stream()
                .map(e -> new FeatureUsageItem(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();

        return new AiUsageSummaryResponse(
                totalRequests,
                okCount,
                errorCount,
                blockedCount,
                totalTokensIn,
                totalTokensOut,
                byDate,
                byFeature);
    }

    private Specification<AiLog> buildSpec(
            AiFeature feature,
            UUID userId,
            AiLogStatus status,
            Instant from,
            Instant to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (feature != null) {
                predicates.add(cb.equal(root.get("feature"), feature));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("userId"), userId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá trị '" + field + "' không hợp lệ: " + raw);
        }
    }

    private UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId không đúng định dạng UUID: " + raw);
        }
    }

    private Instant parseInstant(String raw, boolean startOfDay, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            LocalDate date = parseDate(trimmed, field);
            return startOfDay
                    ? date.atStartOfDay(zoneId).toInstant()
                    : date.plusDays(1).atStartOfDay(zoneId).minusNanos(1).toInstant();
        }
    }

    private LocalDate parseDate(String raw, String field) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Định dạng ngày '" + field + "' không hợp lệ: " + raw);
        }
    }
}
