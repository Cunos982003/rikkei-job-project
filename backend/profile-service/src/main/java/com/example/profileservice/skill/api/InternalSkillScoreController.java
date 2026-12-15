package com.example.profileservice.skill.api;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.SkillScoreSummaryItem;
import com.example.profileservice.client.AssessmentServiceClient.UserAssessmentSummary;
import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.CandidateSummaryDto;
import com.example.profileservice.dto.SkillProfileResponse;
import com.example.profileservice.dto.SkillScoreInternalResponse;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalSkillScoreController {

    private final CandidateProfileRepository profileRepo;
    private final AssessmentServiceClient assessmentServiceClient;

    @GetMapping("/public-user-ids")
    public ResponseEntity<ApiResponse<List<UUID>>> getPublicUserIds() {
        log.info("Lấy danh sách ID ứng viên công khai nội bộ");
        List<UUID> ids = profileRepo.findUserIdsByVisibility(Visibility.PUBLIC);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ID ứng viên công khai thành công", ids));
    }

    @PostMapping("/batch-summary")
    public ResponseEntity<ApiResponse<List<CandidateSummaryDto>>> getBatchCandidateSummaries(
            @RequestBody List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy tóm tắt ứng viên thành công", Collections.emptyList()));
        }

        List<UUID> limitedIds = userIds.stream().limit(50).toList();
        log.info("Lấy tóm tắt hàng loạt cho {} ứng viên", limitedIds.size());
        List<CandidateProfile> profiles = profileRepo.findAllById(limitedIds);
        Map<UUID, CandidateProfile> profileMap = profiles.stream()
                .collect(Collectors.toMap(CandidateProfile::getUserId, Function.identity(), (a, b) -> a));

        Map<UUID, UserAssessmentSummary> assessments = assessmentServiceClient.getBatchUserAssessments(limitedIds);

        List<CandidateSummaryDto> dtos = new ArrayList<>();
        for (UUID uid : limitedIds) {
            CandidateProfile p = profileMap.get(uid);
            if (p == null) continue;

            UserAssessmentSummary summary = assessments.get(uid);
            List<SkillScoreSummaryItem> userScores = summary != null && summary.skills() != null
                    ? summary.skills()
                    : List.of();
            List<CandidateSummaryDto.SkillItemDto> skillDtos = new ArrayList<>();

            for (SkillScoreSummaryItem ss : userScores) {
                Short effScore = ss.verifiedScore() != null ? ss.verifiedScore() : ss.selfScore();
                int num = effScore != null ? effScore.intValue() : 0;
                skillDtos.add(CandidateSummaryDto.SkillItemDto.builder()
                        .name(ss.name())
                        .score(num)
                        .level(ss.level())
                        .verified(ss.verifiedScore() != null)
                        .build());
            }

            int overall = summary != null ? summary.overallScore() : 0;

            dtos.add(CandidateSummaryDto.builder()
                    .userId(p.getUserId())
                    .fullName(p.getFullName())
                    .headline(p.getHeadline())
                    .avatarUrl(p.getAvatarUrl())
                    .program(p.getProgram())
                    .overallScore(overall)
                    .skills(skillDtos)
                    .build());
        }

        return ResponseEntity.ok(ApiResponse.success("Lấy tóm tắt ứng viên thành công", dtos));
    }

    @GetMapping("/{userId}/skill-scores")
    public ResponseEntity<ApiResponse<List<SkillScoreInternalResponse>>> getCandidateSkillScores(
            @PathVariable UUID userId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAuthenticated = (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal()))
                || (authHeader != null && authHeader.startsWith("Bearer "));

        if (!isAuthenticated) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập"));
        }

        log.info("Lấy điểm kỹ năng nội bộ cho userId={}", userId);
        List<SkillProfileResponse> scores = assessmentServiceClient.getUserSkills(userId);
        if (scores == null || scores.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy điểm kỹ năng thành công", Collections.emptyList()));
        }

        List<SkillScoreInternalResponse> data = scores.stream()
                .map(score -> new SkillScoreInternalResponse(
                        score.skillId() != null ? score.skillId().toString() : null,
                        score.skillCode(),
                        score.skillName(),
                        score.verifiedScore() != null ? score.verifiedScore().intValue() : null,
                        score.selfScore() != null ? score.selfScore().intValue() : null
                ))
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Lấy điểm kỹ năng thành công", data));
    }
}

