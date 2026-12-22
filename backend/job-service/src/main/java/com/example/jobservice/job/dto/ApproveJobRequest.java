package com.example.jobservice.job.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record ApproveJobRequest(
        @Size(max = 100)
        String iocBatchId,
        @Size(max = 200)
        String iocBatchName,
        @Min(value = 1, message = "Thời lượng thực tập phải lớn hơn hoặc bằng 1 tuần")
        Integer durationWeeks,
        UUID assignedMentorId,
        UUID evaluationTemplateId,
        @Size(max = 200)
        String evaluationTemplateName,
        List<UUID> enrolledCandidateIds
) {
}
