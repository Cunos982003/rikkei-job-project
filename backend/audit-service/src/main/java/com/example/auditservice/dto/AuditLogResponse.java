package com.example.auditservice.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        String actorType,
        UUID actorId,
        String action,
        String targetType,
        UUID targetId,
        String sourceService,
        String traceId,
        Map<String, Object> detail,
        OffsetDateTime createdAt
) {}
