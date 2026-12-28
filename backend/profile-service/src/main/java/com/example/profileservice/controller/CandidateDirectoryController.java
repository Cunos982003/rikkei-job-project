package com.example.profileservice.controller;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.SkillScoreSummaryItem;
import com.example.profileservice.client.AssessmentServiceClient.UserAssessmentSummary;
import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.api.PageData;
import com.example.profileservice.common.domain.Level;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.service.ContactAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CandidateDirectoryController {

    private final CandidateProfileRepository profileRepository;
    private final AssessmentServiceClient assessmentServiceClient;
    private final ContactAccessService contactAccessService;

    @Operation(summary = "Lấy danh sách kỹ năng")
    @GetMapping("/candidate-directory/skills")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listSkills() {
        List<Map<String, Object>> result = assessmentServiceClient.getSkillCatalog().stream()
                .sorted(Comparator.comparing(s -> s.getName() != null ? s.getName() : "", String.CASE_INSENSITIVE_ORDER))
                .map(skill -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", skill.getId());
                    item.put("code", skill.getCode());
                    item.put("name", skill.getName());
                    item.put("group", skill.getGroup());
                    return item;
                })
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách kỹ năng thành công", result));
    }

    @Operation(summary = "Lấy danh sách ứng viên")
    @GetMapping("/candidates")
    public ResponseEntity<ApiResponse<PageData<Map<String, Object>>>> listCandidates(
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Company-Id", required = false) UUID companyId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 200);

        List<CandidateProfile> visibleProfiles = profileRepository.findByVisibilityInOrderByCreatedAtDesc(
                List.of(Visibility.PUBLIC, Visibility.RECRUITER));

        boolean isPrivileged = isStaffOrAdmin(role);
        java.util.Set<UUID> batchVisibleContacts = (!isPrivileged && (companyId != null || requesterId != null) && !visibleProfiles.isEmpty())
                ? contactAccessService.resolveVisibleContactUserIds(
                        companyId,
                        requesterId,
                        visibleProfiles.stream().map(CandidateProfile::getUserId).toList())
                : java.util.Set.of();

        List<CandidateProfile> allProfiles = visibleProfiles.stream()
                .filter(p -> matchesKeyword(p, keyword,
                        isPrivileged
                                || (requesterId != null && requesterId.equals(p.getUserId()))
                                || batchVisibleContacts.contains(p.getUserId())))
                .sorted(Comparator.comparing(
                        CandidateProfile::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int total = allProfiles.size();
        int fromIndex = Math.min(safePage * safeSize, total);
        int toIndex = Math.min(fromIndex + safeSize, total);
        List<CandidateProfile> pageProfiles = allProfiles.subList(fromIndex, toIndex);
        Map<UUID, UserAssessmentSummary> assessments = assessmentServiceClient.getBatchUserAssessments(
                pageProfiles.stream().map(CandidateProfile::getUserId).toList());

        List<Map<String, Object>> items = new ArrayList<>();
        for (CandidateProfile profile : pageProfiles) {
            boolean canSee = isPrivileged
                    || (requesterId != null && requesterId.equals(profile.getUserId()))
                    || batchVisibleContacts.contains(profile.getUserId());
            items.add(toCandidatePayload(profile, assessments.get(profile.getUserId()), canSee));
        }

        Page<Map<String, Object>> pageResult = new PageImpl<>(items, PageRequest.of(safePage, safeSize), total);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên thành công", PageData.from(pageResult)));
    }

    @Operation(summary = "Lấy ứng viên theo ID")
    @GetMapping("/candidates/{userId}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCandidateById(
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Company-Id", required = false) UUID companyId,
            @PathVariable UUID userId) {
        CandidateProfile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy ứng viên"));

        boolean isOwner = requesterId != null && requesterId.equals(profile.getUserId());
        boolean isPrivileged = isStaffOrAdmin(role);
        boolean isVisible = profile.getVisibility() == Visibility.PUBLIC
                || profile.getVisibility() == Visibility.RECRUITER;
        if (!isOwner && !isPrivileged && !isVisible) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ứng viên");
        }

        UserAssessmentSummary summary = assessmentServiceClient
                .getBatchUserAssessments(List.of(userId))
                .get(userId);

        boolean canSee = canSeeContactForProfile(requesterId, role, companyId, profile);
        boolean isExternalHr = !isOwner && !isPrivileged && companyId != null && requesterId != null;
        boolean hasPendingRequest = !canSee && isExternalHr && contactAccessService != null
                && contactAccessService.hasPendingRequest(companyId, requesterId, userId);
        if (canSee && isExternalHr && contactAccessService != null) {
            try {
                com.example.profileservice.entity.ContactAccessLog.ViaType via =
                        contactAccessService.resolveAccessVia(companyId, requesterId, userId)
                                .orElse(com.example.profileservice.entity.ContactAccessLog.ViaType.APPROVED_REQUEST);
                contactAccessService.logAccess(companyId, requesterId, userId, via);
            } catch (Exception ignored) {
            }
        }
        Map<String, Object> payload = toCandidatePayload(profile, summary, canSee);
        payload.put("contactAccessStatus", canSee ? "UNLOCKED" : (hasPendingRequest ? "PENDING" : "LOCKED"));
        return ResponseEntity
                .ok(ApiResponse.success("Lấy thông tin ứng viên thành công", payload));
    }

    private boolean isStaffOrAdmin(String role) {
        if (!StringUtils.hasText(role)) {
            return false;
        }
        String normalized = role.trim().toUpperCase();
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        return "STAFF".equals(normalized) || "ADMIN".equals(normalized);
    }

    private boolean canSeeContactForProfile(UUID requesterId, String role, UUID companyId, CandidateProfile profile) {
        if (requesterId != null && requesterId.equals(profile.getUserId())) {
            return true;
        }
        if (isStaffOrAdmin(role)) {
            return true;
        }
        if ((companyId != null || requesterId != null) && contactAccessService != null) {
            return contactAccessService.canSeeContact(companyId, requesterId, profile.getUserId());
        }
        return false;
    }

    private boolean matchesKeyword(CandidateProfile p, String keyword, boolean canSeeContact) {
        if (!StringUtils.hasText(keyword)) {
            return true;
        }
        String kw = keyword.trim().toLowerCase();
        return contains(p.getFullName(), kw)
                || (canSeeContact && contains(p.getEmail(), kw))
                || contains(p.getHeadline(), kw)
                || contains(p.getProgram(), kw)
                || contains(p.getCourseName(), kw);
    }

    private boolean contains(String field, String kw) {
        return field != null && field.toLowerCase().contains(kw);
    }

    private Map<String, Object> toCandidatePayload(CandidateProfile profile, UserAssessmentSummary summary, boolean canSeeContact) {
        List<SkillScoreSummaryItem> scoreItems = summary != null && summary.skills() != null
                ? summary.skills()
                : List.of();
        List<Map<String, Object>> skills = new ArrayList<>(scoreItems.size());

        for (SkillScoreSummaryItem item : scoreItems) {
            Short effectiveScore = item.verifiedScore();
            int numericScore = effectiveScore != null ? effectiveScore.intValue() : 0;
            Map<String, Object> skillItem = new LinkedHashMap<>();
            skillItem.put("name", item.name());
            skillItem.put("score", numericScore);
            skillItem.put("level", item.level());
            skillItem.put("verified", item.verifiedScore() != null);
            skills.add(skillItem);
        }

        int overallScore = summary != null ? summary.overallScore() : 0;

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", profile.getUserId());
        item.put("fullName", profile.getFullName());
        if (canSeeContact) {
            item.put("email", profile.getEmail());
            item.put("phone", profile.getPhone());
            item.put("contactLocked", false);
        } else {
            item.put("email", null);
            item.put("phone", null);
            item.put("contactLocked", true);
        }
        item.put("avatarUrl", profile.getAvatarUrl());
        item.put("title", profile.getHeadline() != null ? profile.getHeadline() : profile.getProgram());
        item.put("headline", profile.getHeadline());
        item.put("program", profile.getProgram());
        item.put("overallScore", overallScore);
        item.put("level", resolveLevel(overallScore));
        item.put("skills", skills);
        item.put("isPublic", profile.getVisibility() == Visibility.PUBLIC);
        item.put("createdAt", profile.getCreatedAt());
        return item;
    }

    private String resolveLevel(int score) {
        return Level.fromScore((short) score).name();
    }
}
