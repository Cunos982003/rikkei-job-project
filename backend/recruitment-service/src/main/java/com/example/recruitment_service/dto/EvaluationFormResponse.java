package com.example.recruitment_service.dto;

import java.util.UUID;

public record EvaluationFormResponse(
        UUID evaluationId,
        String status,       // DRAFT | SUBMITTED
        boolean readOnly,    // true nếu đã gửi
        String internName,
        String batchName,
        String accessToken,
        UUID mentorId,
        String mentorEmail,
        String mentorName,
        String role
) {
    public EvaluationFormResponse(
            UUID evaluationId,
            String status,
            boolean readOnly,
            String internName,
            String batchName) {
        this(evaluationId, status, readOnly, internName, batchName, null, null, null, null, null);
    }
}