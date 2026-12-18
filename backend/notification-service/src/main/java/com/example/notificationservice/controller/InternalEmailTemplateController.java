package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import com.example.notificationservice.service.EmailTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/notifications/internal/email-templates")
@RequiredArgsConstructor
@PreAuthorize("hasRole('INTERNAL_SERVICE')")
public class InternalEmailTemplateController {

    private final EmailTemplateService emailTemplateService;

    @Operation(summary = "Tạo mới / gửi render mẫu")
    @PostMapping("/{code}/render")
    public ResponseEntity<ApiResponse<PreviewEmailTemplateResponse>> renderTemplate(
            @PathVariable String code,
            @RequestBody(required = false) Map<String, String> variables) {
        PreviewEmailTemplateResponse rendered = emailTemplateService.renderForSending(code, variables);
        return ResponseEntity.ok(ApiResponse.success("OK", rendered));
    }
}
