package com.example.auditservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record AuditEventRequest(
        UUID eventId,
        @Size(max = 80) String sourceService,
        @NotBlank(message = "actorType không được để trống")
        @Pattern(regexp = "USER|PARTNER|SYSTEM|STAFF|ADMIN", message = "actorType phải thuộc USER, PARTNER, SYSTEM, STAFF, ADMIN")
        String actorType,
        UUID actorId,
        @NotBlank(message = "action không được để trống")
        @Size(max = 100, message = "action tối đa 100 ký tự")
        String action,
        @NotBlank(message = "targetType không được để trống")
        @Size(max = 50, message = "targetType tối đa 50 ký tự")
        String targetType,
        UUID targetId,
        @Size(max = 128) String traceId,
        OffsetDateTime occurredAt,
        Map<String, Object> detail
) {}
