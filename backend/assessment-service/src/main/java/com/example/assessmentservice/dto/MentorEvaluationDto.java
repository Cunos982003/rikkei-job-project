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

    @Schema(description = "Điểm và nhận xét cho từng tiêu chí trong phiếu đánh giá theo mẫu (TEMPLATE)")
    public record ScoreInput(
            @NotNull(message = "criterionId không được để trống")
            UUID criterionId,
            @NotNull(message = "Điểm không được để trống")
            @Min(value = 0, message = "Điểm tối thiểu là 0")
            @Max(value = 100, message = "Điểm tối đa là 100")
            Short score,
            String comment
    ) {}

    @Schema(description = "Điểm và nhận xét cho từng kỹ năng của JD trong chế độ đánh giá JD_SKILL")
    public record JdSkillScoreInput(
            @NotBlank(message = "jobSkillRef không được để trống")
            String jobSkillRef,
            UUID skillId,
            String skillCode,
            String skillName,
            Boolean required,
            Short minScore,
            BigDecimal weight,
            @NotNull(message = "Điểm không được để trống")
            @Min(value = 0, message = "Điểm tối thiểu là 0")
            @Max(value = 100, message = "Điểm tối đa là 100")
            Short score,
            String comment
    ) {}

    @Schema(description = "Yêu cầu tạo phiếu đánh giá nháp (DRAFT) - hỗ trợ cả TEMPLATE và JD_SKILL")
    public record CreateEvaluationRequest(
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
            Boolean allowDuplicate,
            String evaluationMode,
            UUID jobId,
            @Valid
            List<JdSkillScoreInput> jdSkillScores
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
            this(templateId, userId, context, batchId, interviewRoundId, overallComment, scores, null, false,
                    "TEMPLATE", null, null);
        }

        public CreateEvaluationRequest(
                UUID templateId,
                UUID userId,
                String context,
                String batchId,
                UUID interviewRoundId,
                String overallComment,
                List<ScoreInput> scores,
                String periodLabel,
                Boolean allowDuplicate
        ) {
            this(templateId, userId, context, batchId, interviewRoundId, overallComment, scores, periodLabel, allowDuplicate,
                    "TEMPLATE", null, null);
        }
    }

    @Schema(description = "Yêu cầu cập nhật phiếu đánh giá ở trạng thái DRAFT")
    public record UpdateEvaluationRequest(
            UUID templateId,
            String overallComment,
            @Valid
            List<ScoreInput> scores,
            String periodLabel,
            @Valid
            List<JdSkillScoreInput> jdSkillScores
    ) {
        public UpdateEvaluationRequest(String overallComment, List<ScoreInput> scores) {
            this(null, overallComment, scores, null, null);
        }

        public UpdateEvaluationRequest(String overallComment, List<ScoreInput> scores, String periodLabel) {
            this(null, overallComment, scores, periodLabel, null);
        }

        public UpdateEvaluationRequest(UUID templateId, String overallComment, List<ScoreInput> scores, String periodLabel) {
            this(templateId, overallComment, scores, periodLabel, null);
        }
    }

    @Schema(description = "Chi tiết điểm của một tiêu chí đã chấm (TEMPLATE)")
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

    @Schema(description = "Chi tiết điểm của một kỹ năng JD đã chấm (JD_SKILL)")
    public record JdSkillScoreResponse(
            UUID id,
            String jobSkillRef,
            UUID skillId,
            String skillCode,
            String skillName,
            boolean required,
            Short minScore,
            BigDecimal weight,
            Short score,
            String comment
    ) {}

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
            Double averageScore,
            String evaluationMode,
            UUID jobId,
            String jobTitle,
            String companyName,
            String jobVisibility,
            List<JdSkillScoreResponse> jdSkillScores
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
                    batchId, interviewRoundId, status, overallComment, submittedAt, createdAt, scores, null, null,
                    "TEMPLATE", null, null, null, null, List.of());
        }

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
                List<EvaluationScoreResponse> scores,
                String periodLabel,
                Double averageScore
        ) {
            this(id, templateId, templateName, userId, mentorId, mentorName, context,
                    batchId, interviewRoundId, status, overallComment, submittedAt, createdAt, scores, periodLabel, averageScore,
                    "TEMPLATE", null, null, null, null, List.of());
        }
    }
}
