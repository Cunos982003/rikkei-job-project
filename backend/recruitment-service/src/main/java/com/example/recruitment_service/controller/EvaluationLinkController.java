package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.dto.CreateEvaluationLinkRequest;
import com.example.recruitment_service.dto.EvaluationFormResponse;
import com.example.recruitment_service.dto.EvaluationLinkResponse;
import com.example.recruitment_service.exception.UnauthorizedException;
import com.example.recruitment_service.service.EvaluationLinkService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class EvaluationLinkController {

    private final EvaluationLinkService linkService;

    @Value("${app.pm.service-key}")
    private String expectedServiceKey;

    public EvaluationLinkController(EvaluationLinkService linkService) {
        this.linkService = linkService;
    }

    /**
     * POST /integrations/pm/evaluation-links
     */
    @Operation(summary = "Tạo mới phiếu đánh giá liên kết")
    @PostMapping("/integrations/pm/evaluation-links")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ApiResponse<EvaluationLinkResponse>> createEvaluationLink(
            @RequestHeader(value = "X-Service-Key", required = false) String serviceKey,
            @Valid @RequestBody CreateEvaluationLinkRequest request) {

        if (serviceKey == null || expectedServiceKey == null || expectedServiceKey.isBlank()
                || !MessageDigest.isEqual(
                        serviceKey.getBytes(StandardCharsets.UTF_8),
                        expectedServiceKey.getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("X-Service-Key không hợp lệ");
        }

        String url = linkService.createLink(
                request.mentorEmail(),
                request.lmsUserId(),
                request.batchId()
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo liên kết đánh giá thành công", new EvaluationLinkResponse(url)));
    }

    public record ExchangeEvaluationLinkRequest(@NotBlank(message = "Thiếu mã liên kết đánh giá") String token) {}

    /**
     * POST /evaluate/exchange (tránh tiêu thụ & lộ token trên GET/Access Log)
     */
    @Operation(summary = "Xác thực và quy đổi liên kết đánh giá Mentor")
    @PostMapping("/evaluate/exchange")
    public ResponseEntity<ApiResponse<EvaluationFormResponse>> exchangeEvaluationLink(
            @Valid @RequestBody ExchangeEvaluationLinkRequest request) {
        return ResponseEntity.ok(ApiResponse.success("OK", linkService.resolveAndBuildForm(request.token())));
    }
}