package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.recommendation.RecruitmentMatchScoreResponse;
import com.example.ai_career_service.service.CareerService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class RecruitmentMatchScoreController {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final CareerService careerService;
    private final String internalServiceToken;

    public RecruitmentMatchScoreController(
            CareerService careerService,
            @Value("${internal.service.token:}") String internalServiceToken) {
        this.careerService = careerService;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Operation(summary = "Lấy điểm khớp điểm số")
    @GetMapping("/api/v1/recruitments/{userId}/jobs/{jobId}/match-score")
    public ResponseEntity<ApiResponse<RecruitmentMatchScoreResponse>> getMatchScore(
            @PathVariable("userId") UUID userId,
            @PathVariable("jobId") UUID jobId,
            @RequestHeader(name = INTERNAL_TOKEN_HEADER, required = false) String requestToken) {
        validateInternalToken(requestToken);
        RecruitmentMatchScoreResponse scoreResponse = new RecruitmentMatchScoreResponse(
                userId, jobId, careerService.getMatchScore(userId, jobId));
        return ResponseEntity.ok(ApiResponse.success("Lấy điểm phù hợp thành công", scoreResponse));
    }

    @Operation(summary = "Lấy nội bộ điểm khớp điểm số")
    @GetMapping("/internal/v1/recruitments/{userId}/jobs/{jobId}/match-score")
    public ResponseEntity<RecruitmentMatchScoreResponse> getInternalMatchScore(
            @PathVariable("userId") UUID userId,
            @PathVariable("jobId") UUID jobId,
            @RequestHeader(name = INTERNAL_TOKEN_HEADER, required = false) String requestToken) {
        validateInternalToken(requestToken);
        RecruitmentMatchScoreResponse scoreResponse = new RecruitmentMatchScoreResponse(
                userId, jobId, careerService.getMatchScore(userId, jobId));
        return ResponseEntity.ok(scoreResponse);
    }

    private void validateInternalToken(String requestToken) {
        if (internalServiceToken.isBlank()
                || requestToken == null
                || !MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service token");
        }
    }
}
