package com.example.recruitment_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WithdrawRequest(
        @NotBlank(message = "Vui lòng nhập lý do rút đơn")
        @Size(max = 1000, message = "Lý do rút đơn không được vượt quá 1000 ký tự")
        String reason) {
}
