package com.example.authservice.dto;

import java.util.Map;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateSystemSettingRequest(
        @NotNull(message = "Giá trị cấu hình không được để trống")
        Map<String, Object> value,

        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String reason) {
}
