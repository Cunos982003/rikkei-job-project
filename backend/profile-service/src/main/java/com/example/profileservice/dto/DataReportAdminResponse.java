package com.example.profileservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DataReportAdminResponse(
        UUID id,
        UUID userId,
        String candidateName,
        String candidateEmail,
        UUID evidenceId,
        String evidenceTitle,
        String evidenceSource,
        String skillCode,
        String skillName,
        String skillGroup,
        String content,
        String status,
        String resolution,
        UUID resolvedBy,
        OffsetDateTime resolvedAt,
        OffsetDateTime createdAt
) {}