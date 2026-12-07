package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewConfirmationStatus;

public record InterviewConfirmationResponse(
        UUID scheduleId,
        InterviewConfirmationStatus confirmationStatus,
        String roundName,
        String jobTitle,
        Instant startAt,
        Instant endAt,
        String meetUrl,
        String message) {
}
