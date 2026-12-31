package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record QuickScheduleRequest(
        @NotNull UUID applicationId,
        UUID roundId,
        @Size(max = 255) String roundName,
        @Email @Size(max = 255) String interviewerEmail,
        @NotEmpty List<InterviewSlotInput> slots,
        Instant responseDeadline) {
}
