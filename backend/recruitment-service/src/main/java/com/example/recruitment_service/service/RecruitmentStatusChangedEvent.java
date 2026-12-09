package com.example.recruitment_service.service;

import java.util.UUID;

import com.example.recruitment_service.enums.RecruitmentStatus;

public record RecruitmentStatusChangedEvent(
        UUID recruitmentId,
        UUID companyId,
        UUID candidateUserId,
        String candidateEmail,
        RecruitmentStatus fromStatus,
        RecruitmentStatus toStatus) {
    public RecruitmentStatusChangedEvent(
            UUID recruitmentId,
            String candidateEmail,
            RecruitmentStatus fromStatus,
            RecruitmentStatus toStatus) {
        this(recruitmentId, null, null, candidateEmail, fromStatus, toStatus);
    }

    public RecruitmentStatusChangedEvent(
            UUID recruitmentId,
            UUID candidateUserId,
            String candidateEmail,
            RecruitmentStatus fromStatus,
            RecruitmentStatus toStatus) {
        this(recruitmentId, null, candidateUserId, candidateEmail, fromStatus, toStatus);
    }
}
