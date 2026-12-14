package com.example.authservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LockUserRequest(
        @NotBlank(message = "Vui lòng nhập lý do khóa tài khoản")
        @Size(max = 500, message = "Lý do khóa tối đa 500 ký tự")
        String reason) {
}
