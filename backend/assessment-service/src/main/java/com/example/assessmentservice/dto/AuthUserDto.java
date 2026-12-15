package com.example.assessmentservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AuthUserDto(
    UUID id,
    String lmsUserId,
    String email,
    String fullName,
    String role,
    UUID companyId,
    boolean mustChangePassword,
    String status
) {
}