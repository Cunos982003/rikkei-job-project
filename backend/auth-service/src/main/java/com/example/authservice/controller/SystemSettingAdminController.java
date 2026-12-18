package com.example.authservice.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.dto.ApiResponse;
import com.example.authservice.dto.SystemSettingDto;
import com.example.authservice.dto.UpdateSystemSettingRequest;
import com.example.authservice.service.SystemSettingService;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/settings")
@PreAuthorize("hasRole('ADMIN')")
public class SystemSettingAdminController {

    private final SystemSettingService systemSettingService;

    public SystemSettingAdminController(SystemSettingService systemSettingService) {
        this.systemSettingService = systemSettingService;
    }

    @Operation(summary = "Lấy danh sách cấu hình hệ thống")
    @GetMapping
    public ResponseEntity<ApiResponse<List<SystemSettingDto>>> listSettings() {
        List<SystemSettingDto> result = systemSettingService.listAllSettings();
        return ResponseEntity.ok(ApiResponse.ok("Lấy danh sách cấu hình hệ thống thành công", result));
    }

    @Operation(summary = "Cập nhật cấu hình hệ thống")
    @PutMapping("/{key}")
    public ResponseEntity<ApiResponse<SystemSettingDto>> updateSetting(
            @PathVariable String key,
            @Valid @RequestBody UpdateSystemSettingRequest request,
            Authentication authentication) {
        SystemSettingDto updated = systemSettingService.updateSetting(
                key,
                request.value(),
                request.reason(),
                resolveActorId(authentication));
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật cấu hình thành công", updated));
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
