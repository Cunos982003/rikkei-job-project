package com.example.auditservice.service;

import com.example.auditservice.client.AuthUserClient;
import com.example.auditservice.common.PageData;
import com.example.auditservice.dto.AuditEventRequest;
import com.example.auditservice.dto.AuditLogResponse;
import com.example.auditservice.dto.AuditLogSummaryResponse;
import com.example.auditservice.entity.AuditLog;
import com.example.auditservice.metrics.AuditMetricsService;
import com.example.auditservice.repository.AuditLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_SIZE = 5000;

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService actorLookupExecutor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "audit-actor-lookup");
        thread.setDaemon(true);
        return thread;
    });
    private AuditMetricsService auditMetricsService;
    private AuthUserClient authUserClient;
    private PlatformTransactionManager transactionManager;
    private String internalServiceToken = "";
    private Clock clock = Clock.systemUTC();

    @PreDestroy
    void shutdownActorLookupExecutor() {
        actorLookupExecutor.shutdownNow();
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    @Autowired(required = false)
    public void setAuditMetricsService(AuditMetricsService auditMetricsService) {
        this.auditMetricsService = auditMetricsService;
    }

    @Autowired(required = false)
    public void setAuthUserClient(AuthUserClient authUserClient) {
        this.authUserClient = authUserClient;
    }

    @Value("${app.internal.service-token:}")
    public void setInternalServiceToken(String internalServiceToken) {
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken : "";
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public AuditLogResponse recordEvent(AuditEventRequest request) {
        if (request.eventId() != null) {
            Optional<AuditLog> existing = auditLogRepository.findByEventId(request.eventId());
            if (existing.isPresent()) {
                log.debug("Duplicate audit eventId={} ignored (idempotent)", request.eventId());
                return toResponse(existing.get());
            }
        }
        Instant receivedAt = Instant.now(clock);
        Map<String, Object> detailMap = new LinkedHashMap<>();
        if (request.detail() != null) {
            detailMap.putAll(request.detail());
        }
        if (request.eventId() != null) {
            detailMap.putIfAbsent("eventId", request.eventId().toString());
        }
        if (request.sourceService() != null && !request.sourceService().isBlank()) {
            detailMap.putIfAbsent("sourceService", request.sourceService().trim());
        }
        if (request.traceId() != null && !request.traceId().isBlank()) {
            detailMap.putIfAbsent("traceId", request.traceId().trim());
        }
        if (request.occurredAt() != null) {
            detailMap.putIfAbsent("occurredAt", request.occurredAt().toString());
        }

        String detailJson = null;
        if (!detailMap.isEmpty()) {
            try {
                detailJson = objectMapper.writeValueAsString(detailMap);
            } catch (Exception e) {
                throw new IllegalArgumentException("Không thể tuần tự hóa detail thành JSON: " + e.getMessage(), e);
            }
        }

        AuditLog entity = AuditLog.builder()
                .eventId(request.eventId())
                .actorType(request.actorType().trim().toUpperCase(Locale.ROOT))
                .actorId(request.actorId())
                .action(request.action().trim())
                .targetType(request.targetType().trim())
                .targetId(request.targetId())
                .detail(detailJson)
                .build();

        AuditLog saved;
        try {
            saved = persistAuditLogInTransaction(entity);
        } catch (DataIntegrityViolationException ex) {
            if (request.eventId() != null) {
                Optional<AuditLog> concurrent = auditLogRepository.findByEventId(request.eventId());
                if (concurrent.isPresent()) {
                    log.debug("Concurrent duplicate audit eventId={} recovered idempotently", request.eventId());
                    return toResponse(concurrent.get());
                }
            }
            throw ex;
        }
        Instant writtenAt = Instant.now(clock);
        Duration latency = null;
        if (auditMetricsService != null) {
            auditMetricsService.recordEventPersisted(request.sourceService());
            latency = auditMetricsService.recordWriteLatency(request.occurredAt(), receivedAt, writtenAt);
        }
        log.info("Recorded audit log id={} action={} targetType={} targetId={} writeLatencyMs={}",
                saved.getId(),
                saved.getAction(),
                saved.getTargetType(),
                saved.getTargetId(),
                latency != null ? latency.toMillis() : -1);
        return toResponse(saved);
    }

    private AuditLog persistAuditLogInTransaction(AuditLog entity) {
        if (transactionManager != null) {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                AuditLog persisted = auditLogRepository.save(entity);
                auditLogRepository.flush();
                return persisted;
            });
        }
        AuditLog persisted = auditLogRepository.save(entity);
        auditLogRepository.flush();
        return persisted;
    }

    @Transactional(readOnly = true)
    public AuditLogSummaryResponse getSummary() {
        long total = auditLogRepository.count();
        OffsetDateTime last24hCutoff = OffsetDateTime.now(clock).minusHours(24);
        long last24Hours = auditLogRepository.countByCreatedAtGreaterThanEqual(last24hCutoff);
        long adminAndStaff = auditLogRepository.countByActorTypeIn(List.of("ADMIN", "STAFF"));
        long system = auditLogRepository.countByActorType("SYSTEM");
        return new AuditLogSummaryResponse(total, last24Hours, adminAndStaff, system);
    }

    public PageData<AuditLogResponse> searchLogs(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            String keyword,
            OffsetDateTime from,
            OffsetDateTime to,
            int page,
            int size
    ) {
        return searchLogs(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to, page, size, null);
    }

    public PageData<AuditLogResponse> searchLogs(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            String keyword,
            OffsetDateTime from,
            OffsetDateTime to,
            int page,
            int size,
            String authorizationHeader
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<AuditLog> spec = buildSpec(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to);
        Page<AuditLog> rawPage = auditLogRepository.findAll(spec, pageable);
        Map<UUID, AuthUserClient.AuthUserSummary> actorMap = resolveActors(rawPage.getContent(), authorizationHeader);
        Page<AuditLogResponse> mapped = rawPage.map(entity -> toResponse(entity, lookupActor(actorMap, entity.getActorId())));
        return PageData.from(mapped);
    }

    public List<AuditLogResponse> exportLogs(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            String keyword,
            OffsetDateTime from,
            OffsetDateTime to
    ) {
        return exportLogs(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to, null);
    }

    public List<AuditLogResponse> exportLogs(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            String keyword,
            OffsetDateTime from,
            OffsetDateTime to,
            String authorizationHeader
    ) {
        Pageable pageable = PageRequest.of(0, MAX_EXPORT_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
        Specification<AuditLog> spec = buildSpec(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to);
        List<AuditLog> raw = auditLogRepository.findAll(spec, pageable).getContent();
        Map<UUID, AuthUserClient.AuthUserSummary> actorMap = resolveActors(raw, authorizationHeader);
        return raw.stream().map(entity -> toResponse(entity, lookupActor(actorMap, entity.getActorId()))).toList();
    }

    public byte[] exportCsvBytes(List<AuditLogResponse> logs) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("id,createdAt,actorType,actorId,actorName,actorEmail,action,targetType,targetId,sourceService,traceId,detail\n");
        for (AuditLogResponse item : logs) {
            String detailStr = "";
            if (item.detail() != null && !item.detail().isEmpty()) {
                try {
                    detailStr = objectMapper.writeValueAsString(item.detail());
                } catch (Exception ignored) {
                    detailStr = item.detail().toString();
                }
            }
            sb.append(csvCell(item.id()))
                    .append(',').append(csvCell(item.createdAt()))
                    .append(',').append(csvCell(item.actorType()))
                    .append(',').append(csvCell(item.actorId()))
                    .append(',').append(csvCell(item.actorName()))
                    .append(',').append(csvCell(item.actorEmail()))
                    .append(',').append(csvCell(item.action()))
                    .append(',').append(csvCell(item.targetType()))
                    .append(',').append(csvCell(item.targetId()))
                    .append(',').append(csvCell(item.sourceService()))
                    .append(',').append(csvCell(item.traceId()))
                    .append(',').append(csvCell(detailStr))
                    .append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String escapeLike(String raw) {
        return raw.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private String csvCell(Object val) {
        if (val == null) return "";
        String raw = val.toString();
        if (!raw.isEmpty()) {
            char first = raw.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                raw = "'" + raw;
            }
        }
        String text = raw.replace("\"", "\"\"");
        return "\"" + text + "\"";
    }

    private Specification<AuditLog> buildSpec(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            String keyword,
            OffsetDateTime from,
            OffsetDateTime to
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (actorType != null && !actorType.isBlank()) {
                predicates.add(cb.equal(root.get("actorType"), actorType.trim().toUpperCase(Locale.ROOT)));
            }
            if (actorId != null) {
                predicates.add(cb.equal(root.get("actorId"), actorId));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.like(cb.upper(root.get("action")), "%" + escapeLike(action.trim().toUpperCase(Locale.ROOT)) + "%", '\\'));
            }
            if (targetType != null && !targetType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("targetType")), targetType.trim().toUpperCase(Locale.ROOT)));
            }
            if (targetId != null) {
                predicates.add(cb.equal(root.get("targetId"), targetId));
            }
            if (traceId != null && !traceId.isBlank()) {
                var detailText = ((org.hibernate.query.criteria.JpaExpression<String>) root.<String>get("detail")).cast(String.class);
                predicates.add(cb.like(detailText, "%" + escapeLike(traceId.trim()) + "%", '\\'));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase(Locale.ROOT)) + "%";
                var detailText = ((org.hibernate.query.criteria.JpaExpression<String>) root.<String>get("detail")).cast(String.class);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("action")), pattern, '\\'),
                        cb.like(cb.lower(root.get("targetType")), pattern, '\\'),
                        cb.like(cb.lower(detailText), pattern, '\\')
                ));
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

    private Map<UUID, AuthUserClient.AuthUserSummary> resolveActors(List<AuditLog> logs, String authorizationHeader) {
        if (authUserClient == null || logs == null || logs.isEmpty()) {
            return Map.of();
        }
        List<UUID> actorIds = logs.stream()
                .map(AuditLog::getActorId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (actorIds.isEmpty()) {
            return Map.of();
        }
        try {
            return authUserClient.getUsersByIds(actorIds, internalServiceToken, authorizationHeader, actorLookupExecutor);
        } catch (Exception ex) {
            log.debug("Could not resolve actor batch info: {}", ex.getMessage());
            return Map.of();
        }
    }

    private AuthUserClient.AuthUserSummary lookupActor(Map<UUID, AuthUserClient.AuthUserSummary> actorMap, UUID actorId) {
        if (actorMap == null || actorId == null) {
            return null;
        }
        return actorMap.get(actorId);
    }

    private AuditLogResponse toResponse(AuditLog entity) {
        return toResponse(entity, null);
    }

    private AuditLogResponse toResponse(AuditLog entity, AuthUserClient.AuthUserSummary actorSummary) {
        Map<String, Object> detailMap = null;
        if (entity.getDetail() != null && !entity.getDetail().isBlank()) {
            try {
                detailMap = objectMapper.readValue(entity.getDetail(), new TypeReference<>() {});
            } catch (Exception e) {
                detailMap = Map.of("raw", entity.getDetail());
            }
        }
        String sourceService = detailMap != null && detailMap.get("sourceService") != null
                ? String.valueOf(detailMap.get("sourceService")) : null;
        String traceId = detailMap != null && detailMap.get("traceId") != null
                ? String.valueOf(detailMap.get("traceId")) : null;

        String actorName = null;
        String actorEmail = null;
        if (actorSummary != null) {
            actorName = (actorSummary.fullName() != null && !actorSummary.fullName().isBlank())
                    ? actorSummary.fullName().trim()
                    : actorSummary.email();
            actorEmail = actorSummary.email();
        }

        return new AuditLogResponse(
                entity.getId(),
                entity.getActorType(),
                entity.getActorId(),
                actorName,
                actorEmail,
                entity.getAction(),
                entity.getTargetType(),
                entity.getTargetId(),
                sourceService,
                traceId,
                detailMap,
                entity.getCreatedAt()
        );
    }
}
