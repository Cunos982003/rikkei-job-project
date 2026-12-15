package com.example.profileservice.skill.api;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillScore;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.repository.SkillScoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalCandidateSearchController {

    private final CandidateProfileRepository profiles;
    private final SkillRepository skills;
    private final SkillScoreRepository scores;

    @org.springframework.beans.factory.annotation.Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken;

    private boolean isAuthorizedRequest(String authHeader) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return (a != null && a.isAuthenticated() && !"anonymousUser".equals(a.getPrincipal()))
                || (authHeader != null && authHeader.startsWith("Bearer "));
    }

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

        // Dùng index candidate_profiles(visibility) thay vì findAll() toàn bảng
        List<CandidateProfile> publicProfiles = profiles.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC);
        Map<UUID, Skill> byId = skills.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (x, y) -> x));

        // Tải toàn bộ verified scores chỉ với 1 truy vấn batch IN (...), loại bỏ N+1
        List<UUID> publicIds = publicProfiles.stream().map(CandidateProfile::getUserId).toList();
        Map<UUID, List<SkillScore>> scoresByUser = publicIds.isEmpty()
                ? Collections.emptyMap()
                : scores.findByUserIdIn(publicIds).stream()
                        .filter(sc -> sc.getVerifiedScore() != null)
                        .collect(Collectors.groupingBy(SkillScore::getUserId));

        List<CandidateProfile> filtered = wanted.isEmpty()
                ? publicProfiles
                : publicProfiles.stream().filter(p -> hasAllSkillCodes(scoresByUser.get(p.getUserId()), byId, wanted)).toList();

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 1500);
        int total = filtered.size();
        int from = Math.min(safePage * safeSize, total);
        int to = Math.min(from + safeSize, total);

        List<Map<String, Object>> items = new ArrayList<>(to - from);
        for (CandidateProfile p : filtered.subList(from, to)) {
            items.add(toPublicCandidateItem(p, scoresByUser.getOrDefault(p.getUserId(), Collections.emptyList()), byId));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", safePage);
        data.put("size", safeSize);
        data.put("totalElements", total);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên PUBLIC thành công", data));
    }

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

        Map<UUID, Skill> byId = skills.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (x, y) -> x));
        Map<UUID, List<SkillScore>> scoresByUser = scores.findByUserIdIn(new ArrayList<>(profileMap.keySet())).stream()
                .filter(sc -> sc.getVerifiedScore() != null)
                .collect(Collectors.groupingBy(SkillScore::getUserId));

        List<Map<String, Object>> items = new ArrayList<>(limitedIds.size());
        for (UUID uid : limitedIds) {
            CandidateProfile p = profileMap.get(uid);
            if (p != null) {
                items.add(toPublicCandidateItem(p, scoresByUser.getOrDefault(uid, Collections.emptyList()), byId));
            }
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên thành công", items));
    }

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

    private boolean hasAllSkillCodes(List<SkillScore> userScores, Map<UUID, Skill> byId, Set<String> wanted) {
        if (userScores == null || userScores.isEmpty()) return false;
        Set<String> codes = new HashSet<>();
        for (SkillScore sc : userScores) {
            Skill sk = byId.get(sc.getSkillId());
            if (sk != null && sk.getCode() != null) {
                codes.add(sk.getCode().toUpperCase());
            }
        }
        return codes.containsAll(wanted);
    }

    private Map<String, Object> toPublicCandidateItem(
            CandidateProfile p,
            List<SkillScore> userScores,
            Map<UUID, Skill> byId) {
        List<Map<String, Object>> skillItems = new ArrayList<>(userScores.size());
        for (SkillScore sc : userScores) {
            Skill sk = byId.get(sc.getSkillId());
            if (sk != null) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("id", sk.getId().toString());
                x.put("code", sk.getCode());
                x.put("name", sk.getName());
                x.put("verifiedScore", sc.getVerifiedScore().intValue());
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
