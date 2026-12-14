package com.example.evidenceservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateViolationReportRequest(
        @NotBlank(message = "targetType không được để trống")
        @Pattern(regexp = "JOB_POSTING|COMPANY|USER", message = "targetType phải thuộc JOB_POSTING, COMPANY, USER")
        String targetType,
        @NotNull(message = "targetId không được để trống") UUID targetId,
        @Size(max = 255) String targetLabel,
        @NotBlank(message = "category không được để trống") @Size(max = 50) String category,
        @NotBlank(message = "reason không được để trống") @Size(max = 2000) String reason
) {}
