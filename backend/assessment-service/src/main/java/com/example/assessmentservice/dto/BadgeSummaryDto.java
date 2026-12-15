package com.example.assessmentservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record BadgeSummaryDto(
        UUID id,
        String code,
        String name,
        String icon,
        String ruleDescription,
        String ruleJson,
        boolean granted,
        String grantedType,
        OffsetDateTime grantedAt,
        OffsetDateTime revokedAt,
        String grantReason,
        String revokeReason
) {}
