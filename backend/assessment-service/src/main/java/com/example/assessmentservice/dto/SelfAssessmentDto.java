package com.example.assessmentservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class SelfAssessmentDto {

    private SelfAssessmentDto() {
    }

    public record SelfAssessmentTemplateSkillDto(
            UUID skillId,
            String skillName,
            String description
    ) {
    }

    public record SelfAssessmentTemplateResponse(
            UUID templateId,
            String name,
            List<SelfAssessmentTemplateSkillDto> skills
    ) {
    }

    public record SelfAssessmentScoreInput(
            @NotNull(message = "Mã kỹ năng không được để trống")
            UUID skillId,

            @NotNull(message = "Điểm tự đánh giá không được để trống")
            @Min(value = 0, message = "Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100")
            @Max(value = 100, message = "Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100")
            Integer score,

            String note
    ) {
    }

    public record SubmitSelfAssessmentRequest(
            @NotNull(message = "Mã khung tự đánh giá không được để trống")
            UUID templateId,

            @NotEmpty(message = "Danh sách điểm tự đánh giá không được để trống")
            @Valid
            List<SelfAssessmentScoreInput> scores
    ) {
    }

    public record SelfAssessmentScoreResponse(
            UUID skillId,
            String skillName,
            Integer score,
            String note
    ) {
    }

    public record SelfAssessmentSubmitResponse(
            UUID id,
            UUID templateId,
            String templateName,
            OffsetDateTime submittedAt,
            OffsetDateTime nextAllowedAt,
            List<SelfAssessmentScoreResponse> scores
    ) {
    }

    public enum ComparisonFlag {
        OVER,
        UNDER,
        MATCH,
        NO_DATA
    }

    public record SkillComparisonItem(
            UUID skillId,
            String skillName,
            Integer measured,
            Integer self,
            Integer gap,
            ComparisonFlag flag,
            String note
    ) {
    }
}
