package com.example.jobservice.invitation.dto;

import com.example.jobservice.invitation.domain.InvitationStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record InvitationResponse(UUID id, UUID jobId, UUID candidateUserId, InvitationStatus status, String message,
                                 OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                 String jobTitle, String companyName, String jobStatus) {
    public InvitationResponse(UUID id, UUID jobId, UUID candidateUserId, InvitationStatus status, String message,
                              OffsetDateTime createdAt, OffsetDateTime updatedAt,
                              String jobTitle, String companyName) {
        this(id, jobId, candidateUserId, status, message, createdAt, updatedAt, jobTitle, companyName, null);
    }
}

