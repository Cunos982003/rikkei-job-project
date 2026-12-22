package com.example.assessmentservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class MentorTaskDto {

    @Schema(description = "Lựa chọn đợt thực tập để lọc danh sách")
    public record BatchOptionDto(
            String batchId,
            String batchName
    ) {}

    @Schema(description = "Đầu việc cần mentor đánh giá (thực tập sinh IOC hoặc vòng phỏng vấn)")
    public record MentorEvaluationTaskItem(
            String taskKey,
            UUID evaluationId,
            UUID templateId,
            UUID userId,
            String candidateName,
            String candidateEmail,
            String context,
            String batchId,
            String batchOrRoundName,
            String topicOrPosition,
            UUID interviewRoundId,
            String deadline,
            String status,
            String periodLabel,
            Double averageScore,
            boolean overdue,
            String internshipStatus
    ) {
        public MentorEvaluationTaskItem(
                String taskKey,
                UUID evaluationId,
                UUID templateId,
                UUID userId,
                String candidateName,
                String candidateEmail,
                String context,
                String batchId,
                String batchOrRoundName,
                String topicOrPosition,
                UUID interviewRoundId,
                String deadline,
                String status
        ) {
            this(taskKey, evaluationId, templateId, userId, candidateName, candidateEmail,
                    context, batchId, batchOrRoundName, topicOrPosition, interviewRoundId,
                    deadline, status, null, null, false, null);
        }

        public MentorEvaluationTaskItem(
                String taskKey,
                UUID evaluationId,
                UUID templateId,
                UUID userId,
                String candidateName,
                String candidateEmail,
                String context,
                String batchId,
                String batchOrRoundName,
                String topicOrPosition,
                UUID interviewRoundId,
                String deadline,
                String status,
                String periodLabel,
                Double averageScore,
                boolean overdue
        ) {
            this(taskKey, evaluationId, templateId, userId, candidateName, candidateEmail,
                    context, batchId, batchOrRoundName, topicOrPosition, interviewRoundId,
                    deadline, status, periodLabel, averageScore, overdue, null);
        }
    }

    @Schema(description = "Danh sách phiếu cần đánh giá và thống kê số phiếu còn lại của mentor")
    public record MentorEvaluationTasksResponse(
            List<MentorEvaluationTaskItem> items,
            List<BatchOptionDto> batches,
            long remainingCount,
            long totalCount
    ) {}

    @Schema(description = "Kỹ năng tóm tắt của ứng viên trên form chấm điểm")
    public record CandidateSkillBadgeDto(
            UUID skillId,
            String skillName,
            Short verifiedScore,
            String level
    ) {}

    @Schema(description = "Task thực tập đã nghiệm thu của ứng viên")
    public record AcceptedInternshipTaskDto(
            String title,
            BigDecimal acceptedScore,
            OffsetDateTime acceptedAt
    ) {}

    @Schema(description = "Tóm tắt năng lực và task thực tập của ứng viên để hỗ trợ mentor chấm điểm")
    public record CandidateEvaluationSummaryDto(
            UUID userId,
            String fullName,
            String email,
            String headline,
            List<CandidateSkillBadgeDto> skills,
            List<AcceptedInternshipTaskDto> internshipTasks,
            int totalTasksCount,
            int acceptedTasksCount
    ) {}

    @Schema(description = "Thông tin thực tập sinh IOC của mentor đang phụ trách")
    public record MentorStudentItemDto(
            UUID internshipId,
            UUID userId,
            String fullName,
            String email,
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            int totalTasks,
            int acceptedTasks,
            int progressPercent,
            UUID evaluationId,
            String evaluationStatus,
            BigDecimal finalScore,
            String startDate,
            String endDate,
            Double evaluationAverageScore,
            OffsetDateTime evaluationSubmittedAt,
            String evaluationPeriodLabel,
            int evaluationCount,
            int submittedCount,
            boolean overdue
    ) {
        public MentorStudentItemDto(
                UUID internshipId,
                UUID userId,
                String fullName,
                String email,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                int totalTasks,
                int acceptedTasks,
                int progressPercent,
                UUID evaluationId,
                String evaluationStatus
        ) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    totalTasks, acceptedTasks, progressPercent, evaluationId, evaluationStatus,
                    null, null, null, null, null, null, 0, 0, false);
        }

        public MentorStudentItemDto(
                UUID internshipId,
                UUID userId,
                String fullName,
                String email,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                int totalTasks,
                int acceptedTasks,
                int progressPercent,
                UUID evaluationId,
                String evaluationStatus,
                BigDecimal finalScore
        ) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    totalTasks, acceptedTasks, progressPercent, evaluationId, evaluationStatus,
                    finalScore, null, null, null, null, null, 0, 0, false);
        }
    }
}
