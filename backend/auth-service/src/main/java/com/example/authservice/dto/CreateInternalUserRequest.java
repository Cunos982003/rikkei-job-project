package com.example.authservice.dto;

import com.example.authservice.entity.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInternalUserRequest(
        @NotBlank(message = "Email không được để trống")
        @Email(message = "Email không hợp lệ")
        String email,

        @NotBlank(message = "Họ và tên không được để trống")
        @Size(max = 255, message = "Họ và tên tối đa 255 ký tự")
        String fullName,

        @NotNull(message = "Vai trò không được để trống")
        UserRole role) {
}
