package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.dto.EmailTemplateDto;
import com.example.notificationservice.dto.PreviewEmailTemplateRequest;
import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import com.example.notificationservice.dto.UpdateEmailTemplateRequest;
import com.example.notificationservice.service.EmailTemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping({"/api/v1/admin/email-templates", "/admin/email-templates"})
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminEmailTemplateController {

    private final EmailTemplateService templateService;

    @Operation(summary = "Lấy tất cả mẫu")
    @GetMapping
    public ResponseEntity<ApiResponse<List<EmailTemplateDto>>> getAllTemplates() {
        List<EmailTemplateDto> templates = templateService.getAllTemplates();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách template thành công", templates));
    }

    @Operation(summary = "Lấy mẫu")
    @GetMapping("/{code}")
    public ResponseEntity<ApiResponse<EmailTemplateDto>> getTemplate(@PathVariable String code) {
        return templateService.getTemplate(code)
                .map(dto -> ResponseEntity.ok(ApiResponse.success("Lấy template thành công", dto)))
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Template không tồn tại: " + code)));
    }

    @Operation(summary = "Cập nhật mẫu")
    @PutMapping("/{code}")
    public ResponseEntity<ApiResponse<EmailTemplateDto>> updateTemplate(
            @PathVariable String code,
            @Valid @RequestBody UpdateEmailTemplateRequest request,
            Authentication authentication) {
        UUID actorId = resolveActorId(authentication);
        EmailTemplateDto updated = templateService.updateTemplate(code, request, actorId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật template thành công", updated));
    }

    @Operation(summary = "Xem trước mẫu")
    @PostMapping("/{code}/preview")
    public ResponseEntity<ApiResponse<PreviewEmailTemplateResponse>> previewTemplate(
            @PathVariable String code,
            @Valid @RequestBody PreviewEmailTemplateRequest request) {
        PreviewEmailTemplateResponse preview = templateService.previewTemplate(code, request);
        return ResponseEntity.ok(ApiResponse.success("Xem trước template thành công", preview));
    }

    @Operation(summary = "Đặt lại mẫu")
    @PostMapping("/{code}/reset")
    public ResponseEntity<ApiResponse<EmailTemplateDto>> resetTemplate(
            @PathVariable String code,
            Authentication authentication) {
        UUID actorId = resolveActorId(authentication);
        EmailTemplateDto reset = templateService.resetTemplate(code, actorId);
        return ResponseEntity.ok(ApiResponse.success("Khôi phục template mặc định thành công", reset));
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