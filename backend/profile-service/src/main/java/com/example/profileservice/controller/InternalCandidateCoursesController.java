package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Internal endpoint cung cấp classCode (khoá học) của ứng viên cho báo cáo UT-05.
 */
@RestController
public class InternalCandidateCoursesController {

    private final CandidateProfileRepository profileRepository;
    private final String internalServiceToken;

    public InternalCandidateCoursesController(
            CandidateProfileRepository profileRepository,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.profileRepository = profileRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @GetMapping("/api/v1/profiles/internal/candidate-courses")
    public ResponseEntity<ApiResponse<CandidateCoursesResponse>> getCandidateCourses(
            @RequestParam(required = false) List<UUID> userIds,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        return buildCandidateCoursesResponse(userIds, requestToken);
    }

    @PostMapping("/api/v1/profiles/internal/candidate-courses")
    public ResponseEntity<ApiResponse<CandidateCoursesResponse>> postCandidateCourses(
            @RequestBody(required = false) CandidateCoursesRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        List<UUID> userIds = request != null ? request.userIds() : List.of();
        return buildCandidateCoursesResponse(userIds, requestToken);
    }

    private ResponseEntity<ApiResponse<CandidateCoursesResponse>> buildCandidateCoursesResponse(
            List<UUID> userIds,
            String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }

        Map<UUID, String> userCourses = new LinkedHashMap<>();
        if (userIds != null && !userIds.isEmpty()) {
            for (CandidateProfile profile : profileRepository.findAllById(userIds)) {
                if (profile.getClassCode() != null && !profile.getClassCode().isBlank()) {
                    userCourses.put(profile.getUserId(), profile.getClassCode().trim());
                }
            }
        }

        List<String> courses = profileRepository.findDistinctClassCodes().stream()
                .filter(c -> c != null && !c.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();

        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách khoá học ứng viên thành công",
                new CandidateCoursesResponse(userCourses, courses)));
    }

    private boolean isAuthorized(String requestToken) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return true;
        }
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    public record CandidateCoursesRequest(List<UUID> userIds) {
    }

    public record CandidateCoursesResponse(
            Map<UUID, String> userCourses,
            List<String> courses) {
    }
}
