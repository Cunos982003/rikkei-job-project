package com.example.evidenceservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveReportRequest(
        @NotBlank(message = "Ghi chú xử lý không được để trống")
        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String reason,
        Boolean closeTarget
) {}
