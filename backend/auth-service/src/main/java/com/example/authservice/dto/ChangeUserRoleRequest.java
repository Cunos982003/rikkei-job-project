package com.example.authservice.dto;

import com.example.authservice.entity.UserRole;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeUserRoleRequest(
        @NotNull(message = "Vai trò mới không được để trống")
        UserRole role,

        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String reason) {
}
