package com.example.evidenceservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateEvidenceReportRequest(
        @NotNull(message = "evidenceId không được để trống") UUID evidenceId,
        UUID userId,
        @Size(max = 30, message = "targetType tối đa 30 ký tự") String targetType,
        @Size(max = 255, message = "targetLabel tối đa 255 ký tự") String targetLabel,
        @NotBlank(message = "Lý do báo sai không được để trống")
        @Size(max = 2000, message = "Lý do tối đa 2000 ký tự")
        String reason
) {}
