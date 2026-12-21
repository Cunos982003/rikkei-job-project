package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.admin.AiConfigResponse;
import com.example.ai_career_service.dto.admin.AiLogPageResponse;
import com.example.ai_career_service.dto.admin.AiUsageSummaryResponse;
import com.example.ai_career_service.dto.admin.UpdateAiConfigRequest;
import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.service.AdminAiService;
import com.example.ai_career_service.service.AiConfigService;
import com.example.ai_career_service.utils.AuthenticatedAdmin;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping({"/admin", "/api/v1/admin"})
@RequiredArgsConstructor
@Validated
public class AdminAiController {

    private final AiConfigService aiConfigService;
    private final AdminAiService adminAiService;

    @Operation(summary = "Lấy cấu hình")
    @GetMapping("/ai-config")
    public ResponseEntity<ApiResponse<AiConfigResponse>> getConfig(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole) {
        AuthenticatedAdmin.requireAdminId(principal, headerUserId, headerRole);
        AiConfig config = aiConfigService.getCurrentConfig();
        return ResponseEntity.ok(ApiResponse.success("Lấy cấu hình AI thành công", AiConfigResponse.from(config)));
    }

    @Operation(summary = "Cập nhật cấu hình")
    @PutMapping("/ai-config")
    public ResponseEntity<ApiResponse<AiConfigResponse>> updateConfig(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @Valid @RequestBody UpdateAiConfigRequest request) {
        UUID adminId = AuthenticatedAdmin.requireAdminId(principal, headerUserId, headerRole);
        AiConfig updated = aiConfigService.updateConfig(
                request.provider(),
                request.model(),
                request.temperature(),
                request.maxTokens(),
                request.dailyLimitPerUser(),
                request.enabled(),
                request.practiceQuestionSeconds(),
                request.practiceDailyLimit(),
                request.draftDailyLimit(),
                request.draftMaxPerCv(),
                request.logRetentionDays(),
                adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật cấu hình AI thành công", AiConfigResponse.from(updated)));
    }

    @Operation(summary = "Lấy nhật ký")
    @GetMapping("/ai-logs")
    public ResponseEntity<ApiResponse<AiLogPageResponse>> getLogs(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @RequestParam(value = "feature", required = false) String feature,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        AuthenticatedAdmin.requireAdminId(principal, headerUserId, headerRole);
        AiLogPageResponse logs = adminAiService.getLogs(feature, userId, status, from, to, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký AI thành công", logs));
    }

    @Operation(summary = "Lấy lượt sử dụng tổng hợp")
    @GetMapping("/ai-usage/summary")
    public ResponseEntity<ApiResponse<AiUsageSummaryResponse>> getUsageSummary(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to) {
        AuthenticatedAdmin.requireAdminId(principal, headerUserId, headerRole);
        AiUsageSummaryResponse summary = adminAiService.getUsageSummary(from, to);
        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê sử dụng AI thành công", summary));
    }
}
