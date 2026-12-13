package com.example.recruitment_service.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;

public record RecruitmentSummary(
        UUID id,
        UUID jobId,
        UUID cvId,
        String cvSnapshotUrl,
        String coverLetter,
        RecruitmentStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static RecruitmentSummary from(Recruitment recruitment) {
        return new RecruitmentSummary(
                recruitment.getId(),
                recruitment.getJob_id(),
                recruitment.getCv_id(),
                recruitment.getCv_snapshot_url(),
                recruitment.getCover_letter(),
                recruitment.getStatus(),
                recruitment.getCreated_at(),
                recruitment.getUpdated_at());
    }

    public static RecruitmentSummary fromJob(JobDetails job) {
        return new RecruitmentSummary(
                null, // id - null for job view
                null, // jobId - null for job view (will be set if needed)
                null, // cvId - not applicable
                null, // cvSnapshotUrl - not applicable
                null, // coverLetter - not applicable
                RecruitmentStatus.SUBMITTED, // status - placeholder
                null, // createdAt - not applicable
                null); // updatedAt - not applicable
    }
}
