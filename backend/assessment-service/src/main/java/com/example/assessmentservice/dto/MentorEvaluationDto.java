package com.example.assessmentservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class MentorEvaluationDto {

    @Schema(description = "Điểm và nhận xét cho từng tiêu chí trong phiếu đánh giá")
    public record ScoreInput(
            @NotNull(message = "criterionId không được để trống")
            UUID criterionId,
            @NotNull(message = "Điểm không được để trống")
            @Min(value = 0, message = "Điểm tối thiểu là 0")
            @Max(value = 100, message = "Điểm tối đa là 100")
            Short score,
            String comment
    ) {}

    @Schema(description = "Yêu cầu tạo phiếu đánh giá nháp (DRAFT)")
    public record CreateEvaluationRequest(
            @NotNull(message = "templateId không được để trống")
            UUID templateId,
            @NotNull(message = "userId ứng viên không được để trống")
            UUID userId,
            @NotBlank(message = "context không được để trống (INTERNSHIP hoặc INTERVIEW)")
            String context,
            String batchId,
            UUID interviewRoundId,
            String overallComment,
            @Valid
            List<ScoreInput> scores,
            String periodLabel,
            Boolean allowDuplicate
    ) {
        public CreateEvaluationRequest(
                UUID templateId,
                UUID userId,
                String context,
                String batchId,
                UUID interviewRoundId,
                String overallComment,
                List<ScoreInput> scores
        ) {
            this(templateId, userId, context, batchId, interviewRoundId, overallComment, scores, null, false);
        }
    }

    @Schema(description = "Yêu cầu cập nhật phiếu đánh giá ở trạng thái DRAFT")
    public record UpdateEvaluationRequest(
            UUID templateId,
            String overallComment,
            @Valid
            List<ScoreInput> scores,
            String periodLabel
    ) {
        public UpdateEvaluationRequest(String overallComment, List<ScoreInput> scores) {
            this(null, overallComment, scores, null);
        }

        public UpdateEvaluationRequest(String overallComment, List<ScoreInput> scores, String periodLabel) {
            this(null, overallComment, scores, periodLabel);
        }
    }

    @Schema(description = "Yêu cầu tạo mẫu khung đánh giá mới cho Mentor")
    public record CreateTemplateRequest(
            @NotBlank(message = "Tên mẫu khung đánh giá không được để trống")
            String name,
            String description,
            String position,
            String context
    ) {}

    @Schema(description = "Yêu cầu thêm tiêu chí vào mẫu khung đánh giá")
    public record AddCriterionRequest(
            UUID skillId,
            String skillName,
            String category,
            String description,
            BigDecimal weight,
            @Min(0) @Max(100)
            Short minScore,
            Boolean required
    ) {}

    @Schema(description = "Chi tiết điểm của một tiêu chí đã chấm")
    public record EvaluationScoreResponse(
            UUID criterionId,
            UUID skillId,
            String skillCode,
            String skillName,
            String category,
            String description,
            BigDecimal weight,
            Short score,
            String comment
    ) {
        public EvaluationScoreResponse(
                UUID criterionId,
                UUID skillId,
                String skillCode,
                String skillName,
                String description,
                BigDecimal weight,
                Short score,
                String comment
        ) {
            this(criterionId, skillId, skillCode, skillName, null, description, weight, score, comment);
        }
    }

    @Schema(description = "Thông tin chi tiết phiếu đánh giá của mentor")
    public record EvaluationDetailResponse(
            UUID id,
            UUID templateId,
            String templateName,
            UUID userId,
            UUID mentorId,
            String mentorName,
            String context,
            String batchId,
            UUID interviewRoundId,
            String status,
            String overallComment,
            OffsetDateTime submittedAt,
            OffsetDateTime createdAt,
            List<EvaluationScoreResponse> scores,
            String periodLabel,
            Double averageScore
    ) {
        public EvaluationDetailResponse(
                UUID id,
                UUID templateId,
                String templateName,
                UUID userId,
                UUID mentorId,
                String mentorName,
                String context,
                String batchId,
                UUID interviewRoundId,
                String status,
                String overallComment,
                OffsetDateTime submittedAt,
                OffsetDateTime createdAt,
                List<EvaluationScoreResponse> scores
        ) {
            this(id, templateId, templateName, userId, mentorId, mentorName, context,
                    batchId, interviewRoundId, status, overallComment, submittedAt, createdAt, scores, null, null);
        }
    }
}
