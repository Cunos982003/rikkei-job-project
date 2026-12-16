package com.example.recruitment_service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record CreateEvaluationLinkRequest(
        @NotBlank @Email String mentorEmail,
        @NotBlank String lmsUserId,
        @NotBlank String batchId
) {}
