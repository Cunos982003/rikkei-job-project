package com.example.ai_career_service.dto.admin;

import java.util.List;

public record AiLogPageResponse(
        List<AiLogResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
