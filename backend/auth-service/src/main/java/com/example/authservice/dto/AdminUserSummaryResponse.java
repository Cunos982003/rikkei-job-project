package com.example.authservice.dto;

import java.util.Map;

public record AdminUserSummaryResponse(
        long totalUsers,
        long activeUsers,
        long lockedUsers,
        Map<String, Long> byRole) {
}
