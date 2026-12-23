package com.example.authservice.controller;

import com.example.authservice.dto.*;
import com.example.authservice.service.HrAccountAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/auth/internal/hr-accounts")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
public class HrAccountAdminController {

    private final HrAccountAdminService hrAccountAdminService;

    public HrAccountAdminController(HrAccountAdminService hrAccountAdminService) {
        this.hrAccountAdminService = hrAccountAdminService;
    }

    @Operation(summary = "Tạo mới HR tài khoản")
    @PostMapping
    public ResponseEntity<ApiResponse<HrAccountAdminResponse>> createHrAccount(
        @Valid @RequestBody CreateHrAccountAdminRequest request,
        Authentication authentication
    ) {
        HrAccountAdminResponse response = hrAccountAdminService.createHrAccount(request, resolveActorId(authentication));
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.created("Tạo tài khoản HR thành công", response));
    }

    @Operation(summary = "Khóa HR tài khoản")
    @PostMapping("/{id}/lock")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<HrAccountAdminResponse>> lockHrAccount(
        @PathVariable UUID id,
        @Valid @RequestBody LockHrAccountAdminRequest request,
        Authentication authentication
    ) {
        HrAccountAdminResponse response = hrAccountAdminService.lockHrAccount(id, request.reason(), resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Khóa tài khoản HR thành công", response));
    }

    @Operation(summary = "Mở khóa HR tài khoản")
    @PostMapping("/{id}/unlock")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<HrAccountAdminResponse>> unlockHrAccount(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        HrAccountAdminResponse response = hrAccountAdminService.unlockHrAccount(id, resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Mở khóa tài khoản HR thành công", response));
    }

    @Operation(summary = "Xóa HR tài khoản")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteHrAccount(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        hrAccountAdminService.deleteHrAccount(id, resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Xóa tài khoản HR thành công", null));
    }

    @Operation(summary = "Lấy chi tiết tài khoản HR theo ID")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<HrAccountAdminResponse>> getHrAccount(@PathVariable UUID id) {
        HrAccountAdminResponse response = hrAccountAdminService.getHrAccount(id);
        return ResponseEntity.ok(ApiResponse.ok("Thông tin tài khoản HR", response));
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<List<HrAccountAdminResponse>>> listHrAccounts(
        @RequestParam("companyId") UUID companyId
    ) {
        List<HrAccountAdminResponse> response = hrAccountAdminService.listHrAccounts(companyId);
        return ResponseEntity.ok(ApiResponse.ok("Danh sách tài khoản HR", response));
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/count")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<Map<String, Long>>> countHrAccounts(
        @RequestParam(value = "companyIds", required = false) List<UUID> companyIds
    ) {
        Map<String, Long> response = hrAccountAdminService.countHrAccounts(
            companyIds != null ? companyIds : Collections.emptyList()
        );
        return ResponseEntity.ok(ApiResponse.ok("Số lượng tài khoản HR", response));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        ApiResponse<Void> err = ApiResponse.error(
            status,
            ex.getStatusCode().toString(),
            ex.getReason() != null ? ex.getReason() : ex.getMessage()
        );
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

