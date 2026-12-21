package com.example.authservice.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.dto.AdminUserResponse;
import com.example.authservice.dto.AdminUserSummaryResponse;
import com.example.authservice.dto.ApiResponse;
import com.example.authservice.dto.ChangeUserRoleRequest;
import com.example.authservice.dto.CreateInternalUserRequest;
import com.example.authservice.dto.LockUserRequest;
import com.example.authservice.dto.LoginHistoryItemResponse;
import com.example.authservice.dto.PageData;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.service.UserAccountAdminService;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAccountAdminController {

    private final UserAccountAdminService userAccountAdminService;

    public UserAccountAdminController(UserAccountAdminService userAccountAdminService) {
        this.userAccountAdminService = userAccountAdminService;
    }

    @Operation(summary = "Lấy tổng hợp")
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<AdminUserSummaryResponse>> getSummary() {
        AdminUserSummaryResponse summary = userAccountAdminService.getSummary();
        return ResponseEntity.ok(ApiResponse.ok("Lấy thống kê tài khoản thành công", summary));
    }

    @Operation(summary = "Lấy danh sách người dùng")
    @GetMapping
    public ResponseEntity<ApiResponse<PageData<AdminUserResponse>>> listUsers(
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<AdminUserResponse> result = userAccountAdminService.listUsers(role, status, q, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Lấy danh sách tài khoản thành công", PageData.from(result)));
    }

    @Operation(summary = "Lấy login lịch sử")
    @GetMapping("/{id}/login-history")
    public ResponseEntity<ApiResponse<List<LoginHistoryItemResponse>>> getLoginHistory(@PathVariable UUID id) {
        List<LoginHistoryItemResponse> result = userAccountAdminService.getLoginHistory(id);
        return ResponseEntity.ok(ApiResponse.ok("Lấy lịch sử đăng nhập thành công", result));
    }

    @Operation(summary = "Tạo mới nội bộ người dùng")
    @PostMapping
    public ResponseEntity<ApiResponse<AdminUserResponse>> createInternalUser(
            @Valid @RequestBody CreateInternalUserRequest request,
            Authentication authentication) {
        AdminUserResponse result = userAccountAdminService.createInternalUser(request, resolveActorId(authentication));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo tài khoản nội bộ thành công", result));
    }

    @Operation(summary = "Khóa người dùng")
    @PatchMapping("/{id}/lock")
    public ResponseEntity<ApiResponse<AdminUserResponse>> lockUser(
            @PathVariable UUID id,
            @Valid @RequestBody LockUserRequest request,
            Authentication authentication) {
        AdminUserResponse result = userAccountAdminService.lockUser(id, request.reason(), resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Khóa tài khoản thành công", result));
    }

    @Operation(summary = "Mở khóa người dùng")
    @PatchMapping("/{id}/unlock")
    public ResponseEntity<ApiResponse<AdminUserResponse>> unlockUser(
            @PathVariable UUID id,
            Authentication authentication) {
        AdminUserResponse result = userAccountAdminService.unlockUser(id, resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Mở khóa tài khoản thành công", result));
    }

    @Operation(summary = "Đặt lại mật khẩu")
    @PostMapping("/{id}/reset-password")
    public ResponseEntity<ApiResponse<AdminUserResponse>> resetPassword(
            @PathVariable UUID id,
            Authentication authentication) {
        AdminUserResponse result = userAccountAdminService.resetPassword(id, resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Cấp lại mật khẩu thành công", result));
    }

    @Operation(summary = "Thay đổi vai trò")
    @PatchMapping("/{id}/role")
    public ResponseEntity<ApiResponse<AdminUserResponse>> changeRole(
            @PathVariable UUID id,
            @Valid @RequestBody ChangeUserRoleRequest request,
            Authentication authentication) {
        AdminUserResponse result = userAccountAdminService.changeRole(
                id, request.role(), request.reason(), resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật vai trò thành công", result));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        ApiResponse<Void> err = ApiResponse.error(
                status,
                ex.getStatusCode().toString(),
                ex.getReason() != null ? ex.getReason() : ex.getMessage());
        return ResponseEntity.status(ex.getStatusCode()).body(err);
    }

    private UUID resolveActorId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(authentication.getName().trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
