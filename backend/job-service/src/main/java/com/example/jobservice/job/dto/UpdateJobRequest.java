package com.example.jobservice.job.dto;

import com.example.jobservice.job.domain.JobLevel;
import com.example.jobservice.job.domain.JobType;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.job.domain.WorkMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record UpdateJobRequest(
        @NotBlank(message = "Tiêu đề không được để trống")
        @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự")
        String title,

        @NotBlank(message = "Vị trí không được để trống")
        @Size(max = 255, message = "Vị trí không được vượt quá 255 ký tự")
        String position,

        @NotNull(message = "Cấp bậc không được để trống")
        JobLevel level,

        @NotNull(message = "Hình thức làm việc không được để trống")
        JobType type,

        @NotNull(message = "Số lượng tuyển không được để trống")
        @Min(value = 1, message = "Số lượng tuyển phải lớn hơn hoặc bằng 1")
        Integer quantity,

        String city,
        String address,

        @NotNull(message = "Chế độ làm việc không được để trống")
        WorkMode workMode,

        BigDecimal salaryMin,
        BigDecimal salaryMax,
        String description,
        String requirements,
        String benefits,

        @NotNull(message = "Hạn nộp hồ sơ không được để trống")
        LocalDate deadline,

        List<@Valid JobSkillItem> skills,

        @Size(max = 100, message = "Đợt thực tập ưu tiên không được vượt quá 100 ký tự")
        String preferredBatch,

        @Min(value = 1, message = "Thời lượng thực tập phải lớn hơn hoặc bằng 1 tuần")
        Integer durationWeeks,

        JobVisibility visibility,
        UUID assignedMentorId,
        String assignedMentorEmail,
        String assignedMentorName,
        @Size(max = 100)
        String iocBatchId,
        @Size(max = 200)
        String iocBatchName,
        List<UUID> enrolledCandidateIds,
        UUID evaluationTemplateId,
        @Size(max = 200)
        String evaluationTemplateName
) {
    public UpdateJobRequest(
            String title,
            String position,
            JobLevel level,
            JobType type,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline) {
        this(title, position, level, type, quantity, city, address, workMode,
                salaryMin, salaryMax, description, requirements, benefits, deadline,
                null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public UpdateJobRequest(
            String title,
            String position,
            JobLevel level,
            JobType type,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline,
            List<@Valid JobSkillItem> skills) {
        this(title, position, level, type, quantity, city, address, workMode,
                salaryMin, salaryMax, description, requirements, benefits, deadline,
                skills, null, null, null, null, null, null, null, null, null, null, null);
    }

    public UpdateJobRequest(
            String title,
            String position,
            JobLevel level,
            JobType type,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline,
            List<@Valid JobSkillItem> skills,
            String preferredBatch,
            Integer durationWeeks) {
        this(title, position, level, type, quantity, city, address, workMode,
                salaryMin, salaryMax, description, requirements, benefits, deadline,
                skills, preferredBatch, durationWeeks, null, null, null, null, null, null, null, null, null);
    }

    public UpdateJobRequest(
            String title,
            String position,
            JobLevel level,
            JobType type,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline,
            List<@Valid JobSkillItem> skills,
            String preferredBatch,
            Integer durationWeeks,
            JobVisibility visibility,
            UUID assignedMentorId,
            String assignedMentorEmail,
            String assignedMentorName,
            String iocBatchId,
            String iocBatchName,
            List<UUID> enrolledCandidateIds) {
        this(title, position, level, type, quantity, city, address, workMode,
                salaryMin, salaryMax, description, requirements, benefits, deadline,
                skills, preferredBatch, durationWeeks, visibility, assignedMentorId,
                assignedMentorEmail, assignedMentorName, iocBatchId, iocBatchName,
                enrolledCandidateIds, null, null);
    }
}
