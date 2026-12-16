package com.example.jobservice.job.dto;

import com.example.jobservice.job.domain.JobLevel;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobType;
import com.example.jobservice.job.domain.JobVisibility;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record JobListItemResponse(
        UUID id,
        String title,
        String position,
        JobLevel level,
        JobType type,
        Integer quantity,
        String city,
        LocalDate deadline,
        JobStatus status,
        String rejectedReason,
        int requiredSkillCount,
        OffsetDateTime updatedAt,
        JobVisibility visibility,
        UUID assignedMentorId,
        String assignedMentorName,
        String assignedMentorEmail,
        String iocBatchId,
        String iocBatchName,
        long enrolledCandidateCount,
        String iocSyncStatus
) {
    public JobListItemResponse(
            UUID id,
            String title,
            String position,
            JobLevel level,
            JobType type,
            Integer quantity,
            String city,
            LocalDate deadline,
            JobStatus status,
            String rejectedReason,
            int requiredSkillCount,
            OffsetDateTime updatedAt) {
        this(id, title, position, level, type, quantity, city, deadline, status, rejectedReason,
                requiredSkillCount, updatedAt, JobVisibility.PUBLIC, null, null, null, null, null, 0L, null);
    }
}
