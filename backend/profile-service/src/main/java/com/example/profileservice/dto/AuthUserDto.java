package com.example.profileservice.dto;

import java.util.UUID;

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