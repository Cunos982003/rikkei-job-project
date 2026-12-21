package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.recommendation.JobRecommendationResponse;
import com.example.ai_career_service.service.CareerService;
import com.example.ai_career_service.utils.AuthenticatedCandidate;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping({"/me/job-recommendations", "/api/v1/me/job-recommendations"})
@RequiredArgsConstructor
@Validated
public class AICareerController {

    private final CareerService careerService;

    public ResponseEntity<ApiResponse<List<JobRecommendationResponse>>> getRecommendations(
            Principal principal,
            @RequestHeader(name = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(name = "X-User-Role", required = false) String headerRole,
            @RequestParam(name = "limit", defaultValue = "10") @Min(1) @Max(50) int limit) {
        return getRecommendations(principal, headerUserId, headerRole, limit, true);
    }

    @Operation(summary = "Lấy gợi ý việc làm AI")
    @GetMapping
    public ResponseEntity<ApiResponse<List<JobRecommendationResponse>>> getRecommendations(
            Principal principal,
            @RequestHeader(name = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(name = "X-User-Role", required = false) String headerRole,
            @RequestParam(name = "limit", defaultValue = "10") @Min(1) @Max(50) int limit,
            @RequestParam(name = "diverse", defaultValue = "true") boolean diverse) {
        UUID userId = AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole);
        List<JobRecommendationResponse> recommendations = diverse
                ? careerService.getRecommendations(userId, limit)
                : careerService.getRecommendations(userId, limit, false);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách gợi ý việc làm thành công", recommendations));
    }
}
