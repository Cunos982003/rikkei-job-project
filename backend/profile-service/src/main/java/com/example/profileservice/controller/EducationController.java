package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.EducationDto;
import com.example.profileservice.service.EducationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/profiles/me/educations")
@RequiredArgsConstructor
public class EducationController {

    private final EducationService educationService;

    @Operation(summary = "Tạo mới học vấn")
    @PostMapping
    public ResponseEntity<ApiResponse<EducationDto>> createEducation(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody EducationDto dto) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        EducationDto created = educationService.createEducation(userId, dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("Tạo học vấn thành công", created));
    }

    @Operation(summary = "Lấy học vấn")
    @GetMapping
    public ResponseEntity<ApiResponse<List<EducationDto>>> getEducations(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<EducationDto> educations = educationService.getEducations(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách học vấn thành công", educations));
    }

    @Operation(summary = "Lấy học vấn")
    @GetMapping("/{educationId}")
    public ResponseEntity<ApiResponse<EducationDto>> getEducation(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID educationId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        EducationDto education = educationService.getEducation(userId, educationId);
        return ResponseEntity.ok(ApiResponse.success("Lấy học vấn thành công", education));
    }

    @Operation(summary = "Cập nhật học vấn")
    @PutMapping("/{educationId}")
    public ResponseEntity<ApiResponse<EducationDto>> updateEducation(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID educationId,
            @Valid @RequestBody EducationDto dto) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        EducationDto updated = educationService.updateEducation(userId, educationId, dto);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật học vấn thành công", updated));
    }

    @Operation(summary = "Xóa học vấn")
    @DeleteMapping("/{educationId}")
    public ResponseEntity<ApiResponse<Void>> deleteEducation(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID educationId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        educationService.deleteEducation(userId, educationId);
        return ResponseEntity.ok(ApiResponse.success("Xóa học vấn thành công", null));
    }
}