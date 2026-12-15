package com.example.evidenceservice.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveReportRequest(
        @NotBlank(message = "Ghi chú xử lý không được để trống")
        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String reason,
        Boolean closeTarget,
        @Min(value = 0, message = "Điểm cập nhật tối thiểu là 0")
        @Max(value = 100, message = "Điểm cập nhật tối đa là 100")
        Short updatedScore,
        @Size(max = 255, message = "Tiêu đề bằng chứng tối đa 255 ký tự")
        String updatedTitle,
        Boolean verified,
        Boolean resyncInternship
) {
    public ResolveReportRequest(String reason, Boolean closeTarget) {
        this(reason, closeTarget, null, null, null, null);
    }
}
