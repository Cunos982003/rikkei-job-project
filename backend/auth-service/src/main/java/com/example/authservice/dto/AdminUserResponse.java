package com.example.authservice.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;

public record AdminUserResponse(
        UUID id,
        String email,
        String fullName,
        UserRole role,
        UserStatus status,
        UUID companyId,
        String lmsUserId,
        boolean mustChangePassword,
        String lockedReason,
        Instant lockedAt,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt,
        String temporaryPassword,
        boolean emailSent) {
}
