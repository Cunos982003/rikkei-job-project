package com.example.assessmentservice.dto;

import com.example.assessmentservice.dto.MentorEvaluationDto.EvaluationDetailResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class MentorJdEvaluationDtos {

    private MentorJdEvaluationDtos() {}

    public record AssignedCandidateItemDto(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            List<String> batchIds,
            int jdCount,
            int iocBatchCount,
            int pendingEvalCount,
            int submittedEvalCount
    ) {}

    public record CandidateJobEvaluationOptionDto(
            UUID jobId,
            String jobTitle,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            UUID assignedMentorId,
            boolean assignedToCurrentMentor,
            String iocBatchId,
            String iocBatchName,
            String groupName,
            String topicName,
            long acceptedTasksCount,
            BigDecimal finalScore,
            int jdSkillCount,
            UUID latestEvaluationId,
            String latestEvaluationStatus,
            int submittedCount,
            Double latestAverageScore
    ) {}

    public record JdInfoDto(
            UUID jobId,
            String title,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            String iocBatchId,
            String iocBatchName,
            UUID assignedMentorId,
            String assignedMentorName
    ) {}

    public record CandidateBasicDto(
            UUID userId,
            String fullName,
            String email,
            String classCode
    ) {}

    public record IocTaskItemDto(
            UUID taskId,
            String title,
            BigDecimal acceptedScore,
            OffsetDateTime acceptedAt,
            String batchName
    ) {}

    public record IocInternshipSummaryDto(
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal finalScore,
            long taskCount,
            BigDecimal avgTaskScore,
            List<IocTaskItemDto> tasks
    ) {}

    public record JdSkillEvaluationItemDto(
            String jobSkillRef,
            UUID catalogSkillId,
            String skillCode,
            String skillName,
            boolean required,
            int minScore,
            boolean mappedToCatalog,
            Short candidateCurrentScore,
            String candidateCurrentLevel
    ) {}

    public record JdEvaluationContextResponse(
            JdInfoDto job,
            CandidateBasicDto candidate,
            IocInternshipSummaryDto iocSummary,
            List<JdSkillEvaluationItemDto> jdSkills,
            EvaluationDetailResponse existingDraft,
            List<EvaluationDetailResponse> submittedEvaluations
    ) {}
}
