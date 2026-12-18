package com.example.profileservice.skill.api;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.BatchAssessmentResult;
import com.example.profileservice.client.AssessmentServiceClient.SkillScoreSummaryItem;
import com.example.profileservice.client.AssessmentServiceClient.UserAssessmentSummary;
import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalCandidateSearchController {

    private final CandidateProfileRepository profiles;
    private final AssessmentServiceClient assessmentServiceClient;

    @org.springframework.beans.factory.annotation.Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken;

    private boolean isAuthorizedRequest(String authHeader) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return (a != null && a.isAuthenticated() && !"anonymousUser".equals(a.getPrincipal()))
                || (authHeader != null && authHeader.startsWith("Bearer "));
    }

    @Operation(summary = "Tìm kiếm ứng viên search (nội bộ)")
    @GetMapping("/public-candidates")
    public ResponseEntity<ApiResponse<Map<String, Object>>> search(
            @RequestParam(required = false) String skillCodes,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestHeader(value = "Authorization", required = false) String auth) {

        if (!isAuthorizedRequest(auth)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập"));
        }

        Set<String> wanted = new HashSet<>();
        if (skillCodes != null && !skillCodes.isBlank()) {
            for (String s : skillCodes.split(",")) {
                String trimmed = s.trim();
                if (!trimmed.isEmpty()) {
                    wanted.add(trimmed.toUpperCase());
                }
            }
        }

        // Tải toàn bộ verified scores qua assessment-service batch API, loại bỏ N+1
        List<CandidateProfile> publicProfiles = profiles.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC);
        List<UUID> publicIds = publicProfiles.stream().map(CandidateProfile::getUserId).toList();
        BatchAssessmentResult batchResult = publicIds.isEmpty()
                ? new BatchAssessmentResult(Collections.emptyMap(), false)
                : assessmentServiceClient.getBatchUserAssessmentsWithStatus(publicIds);
        if (batchResult.degraded() && !wanted.isEmpty()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(HttpStatus.SERVICE_UNAVAILABLE,
                            "Dịch vụ đánh giá năng lực tạm thời không khả dụng, không thể lọc ứng viên theo kỹ năng"));
        }
        Map<UUID, UserAssessmentSummary> assessments = batchResult.summaries();

        List<CandidateProfile> filtered = wanted.isEmpty()
                ? publicProfiles
                : publicProfiles.stream().filter(p -> hasAllSkillCodes(assessments.get(p.getUserId()), wanted)).toList();

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 1500);
        int total = filtered.size();
        int from = Math.min(safePage * safeSize, total);
        int to = Math.min(from + safeSize, total);

        List<Map<String, Object>> items = new ArrayList<>(to - from);
        for (CandidateProfile p : filtered.subList(from, to)) {
            items.add(toPublicCandidateItem(p, assessments.get(p.getUserId())));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", safePage);
        data.put("size", safeSize);
        data.put("totalElements", total);
        if (batchResult.degraded()) {
            data.put("assessmentsDegraded", true);
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên PUBLIC thành công", data));
    }

    @Operation(summary = "Xử lý hàng loạt theo người dùng danh sách ID (nội bộ)")
    @PostMapping("/batch-public-candidates")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> batchByUserIds(
            @RequestBody List<UUID> userIds,
            @RequestHeader(value = "Authorization", required = false) String auth) {

        if (!isAuthorizedRequest(auth)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập"));
        }
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên thành công", Collections.emptyList()));
        }

        List<UUID> limitedIds = userIds.stream().limit(500).toList();
        Map<UUID, CandidateProfile> profileMap = profiles.findAllById(limitedIds).stream()
                .filter(p -> p.getVisibility() == Visibility.PUBLIC)
                .collect(Collectors.toMap(CandidateProfile::getUserId, Function.identity(), (a, b) -> a));

        if (profileMap.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên thành công", Collections.emptyList()));
        }

        BatchAssessmentResult batchResult = assessmentServiceClient.getBatchUserAssessmentsWithStatus(
                new ArrayList<>(profileMap.keySet()));
        Map<UUID, UserAssessmentSummary> assessments = batchResult.summaries();

        List<Map<String, Object>> items = new ArrayList<>(limitedIds.size());
        for (UUID uid : limitedIds) {
            CandidateProfile p = profileMap.get(uid);
            if (p != null) {
                items.add(toPublicCandidateItem(p, assessments.get(uid)));
            }
        }
        var responseBuilder = ResponseEntity.ok();
        if (batchResult.degraded()) {
            responseBuilder.header("X-Assessments-Degraded", "true");
        }
        return responseBuilder.body(ApiResponse.success("Lấy danh sách ứng viên thành công", items));
    }

    @Operation(summary = "Xử lý hàng loạt ứng viên names (nội bộ)")
    @PostMapping("/batch-candidate-names")
    public ResponseEntity<ApiResponse<Map<String, String>>> batchCandidateNames(
            @RequestBody List<UUID> userIds,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        boolean validInternal = internalServiceToken != null && !internalServiceToken.isBlank()
                && requestToken != null
                && java.security.MessageDigest.isEqual(
                        internalServiceToken.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!validInternal && !isAuthorizedRequest(auth)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("OK", Collections.emptyMap()));
        }
        List<UUID> limitedIds = userIds.stream().filter(Objects::nonNull).distinct().limit(500).toList();
        Map<String, String> names = new LinkedHashMap<>();
        for (CandidateProfile profile : profiles.findAllById(limitedIds)) {
            if (profile.getUserId() != null && profile.getFullName() != null && !profile.getFullName().isBlank()) {
                names.put(profile.getUserId().toString(), profile.getFullName().trim());
            }
        }
        return ResponseEntity.ok(ApiResponse.success("OK", names));
    }

    private boolean hasAllSkillCodes(UserAssessmentSummary summary, Set<String> wanted) {
        if (summary == null || summary.skills() == null || summary.skills().isEmpty()) return false;
        Set<String> codes = new HashSet<>();
        for (SkillScoreSummaryItem sc : summary.skills()) {
            if (sc.verifiedScore() != null && sc.code() != null) {
                codes.add(sc.code().toUpperCase());
            }
        }
        return codes.containsAll(wanted);
    }

    private Map<String, Object> toPublicCandidateItem(CandidateProfile p, UserAssessmentSummary summary) {
        List<SkillScoreSummaryItem> userScores = summary != null && summary.skills() != null
                ? summary.skills()
                : List.of();
        List<Map<String, Object>> skillItems = new ArrayList<>(userScores.size());
        for (SkillScoreSummaryItem sc : userScores) {
            if (sc.verifiedScore() != null) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("id", sc.skillId() != null ? sc.skillId().toString() : null);
                x.put("code", sc.code());
                x.put("name", sc.name());
                x.put("verifiedScore", sc.verifiedScore().intValue());
                skillItems.add(x);
            }
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("userId", p.getUserId());
        item.put("fullName", p.getFullName());
        item.put("avatarUrl", p.getAvatarUrl());
        item.put("title", p.getHeadline() != null ? p.getHeadline() : p.getProgram());
        item.put("program", p.getProgram());
        item.put("skills", skillItems);
        return item;
    }
}
