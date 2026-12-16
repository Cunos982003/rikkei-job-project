package com.example.auditservice.dto;

public record AuditLogSummaryResponse(
        long totalLogs,
        long last24Hours,
        long adminAndStaffActions,
        long systemActions
) {}
