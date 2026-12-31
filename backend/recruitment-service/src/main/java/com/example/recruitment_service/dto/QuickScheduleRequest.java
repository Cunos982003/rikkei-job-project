package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record QuickScheduleRequest(
        @NotNull UUID applicationId,
        UUID roundId,
        String roundName,
        String interviewerEmail,
        @NotEmpty List<InterviewSlotInput> slots,
        Instant responseDeadline) {
}
