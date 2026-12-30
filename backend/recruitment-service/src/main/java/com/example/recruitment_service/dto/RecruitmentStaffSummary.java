package com.example.recruitment_service.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;

public record RecruitmentStaffSummary(
        UUID id,
        UUID jobId,
        UUID candidateId,
        String candidateEmail,
        RecruitmentStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        String jobStatus) {

    public RecruitmentStaffSummary(
            UUID id,
            UUID jobId,
            UUID candidateId,
            String candidateEmail,
            RecruitmentStatus status,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
        this(id, jobId, candidateId, candidateEmail, status, createdAt, updatedAt, null);
    }

    public static RecruitmentStaffSummary from(Recruitment recruitment) {
        return from(recruitment, null);
    }

    public static RecruitmentStaffSummary from(Recruitment recruitment, String jobStatus) {
        return new RecruitmentStaffSummary(
                recruitment.getId(),
                recruitment.getJob_id(),
                recruitment.getUser_id(),
                recruitment.getCandidate_email(),
                recruitment.getStatus(),
                recruitment.getCreated_at(),
                recruitment.getUpdated_at(),
                jobStatus);
    }
}
