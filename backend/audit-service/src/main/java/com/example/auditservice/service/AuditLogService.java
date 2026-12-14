package com.example.auditservice.service;

import com.example.auditservice.common.PageData;
import com.example.auditservice.dto.AuditEventRequest;
import com.example.auditservice.dto.AuditLogResponse;
import com.example.auditservice.entity.AuditLog;
import com.example.auditservice.metrics.AuditMetricsService;
import com.example.auditservice.repository.AuditLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_SIZE = 5000;

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private AuditMetricsService auditMetricsService;
    private Clock clock = Clock.systemUTC();

    @Autowired(required = false)
    public void setAuditMetricsService(AuditMetricsService auditMetricsService) {
        this.auditMetricsService = auditMetricsService;
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public AuditLogResponse recordEvent(AuditEventRequest request) {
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
                .actorType(request.actorType().trim().toUpperCase(Locale.ROOT))
                .actorId(request.actorId())
                .action(request.action().trim())
                .targetType(request.targetType().trim())
                .targetId(request.targetId())
                .detail(detailJson)
                .build();

        AuditLog saved = auditLogRepository.save(entity);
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

    @Transactional(readOnly = true)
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
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<AuditLog> spec = buildSpec(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to);
        Page<AuditLogResponse> mapped = auditLogRepository.findAll(spec, pageable).map(this::toResponse);
        return PageData.from(mapped);
    }

    @Transactional(readOnly = true)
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
        Pageable pageable = PageRequest.of(0, MAX_EXPORT_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
        Specification<AuditLog> spec = buildSpec(actorType, actorId, action, targetType, targetId, traceId, keyword, from, to);
        return auditLogRepository.findAll(spec, pageable).map(this::toResponse).getContent();
    }

    public byte[] exportCsvBytes(List<AuditLogResponse> logs) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("id,createdAt,actorType,actorId,action,targetType,targetId,sourceService,traceId,detail\n");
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

    private String csvCell(Object val) {
        if (val == null) return "";
        String text = val.toString().replace("\"", "\"\"");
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
                predicates.add(cb.equal(cb.upper(root.get("actorType")), actorType.trim().toUpperCase(Locale.ROOT)));
            }
            if (actorId != null) {
                predicates.add(cb.equal(root.get("actorId"), actorId));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.like(cb.upper(root.get("action")), "%" + action.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            if (targetType != null && !targetType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("targetType")), targetType.trim().toUpperCase(Locale.ROOT)));
            }
            if (targetId != null) {
                predicates.add(cb.equal(root.get("targetId"), targetId));
            }
            if (traceId != null && !traceId.isBlank()) {
                var detailText = ((org.hibernate.query.criteria.JpaExpression<String>) root.<String>get("detail")).cast(String.class);
                predicates.add(cb.like(detailText, "%" + traceId.trim() + "%"));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                var detailText = ((org.hibernate.query.criteria.JpaExpression<String>) root.<String>get("detail")).cast(String.class);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("action")), pattern),
                        cb.like(cb.lower(root.get("targetType")), pattern),
                        cb.like(cb.lower(detailText), pattern)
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

    private AuditLogResponse toResponse(AuditLog entity) {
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

        return new AuditLogResponse(
                entity.getId(),
                entity.getActorType(),
                entity.getActorId(),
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
