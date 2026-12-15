package com.example.profileservice.skill.api;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.CandidateSummaryDto;
import com.example.profileservice.dto.SkillScoreInternalResponse;
import com.example.profileservice.entity.CandidateCompositeScore;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillScore;
import com.example.profileservice.repository.CandidateCompositeScoreRepository;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.repository.SkillScoreRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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

    private final SkillScoreRepository scoreRepo;
    private final SkillRepository skillRepo;
    private final CandidateProfileRepository profileRepo;
    private CandidateCompositeScoreRepository compositeScoreRepo;

    @Autowired(required = false)
    public void setCompositeScoreRepo(CandidateCompositeScoreRepository compositeScoreRepo) {
        this.compositeScoreRepo = compositeScoreRepo;
    }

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

        List<SkillScore> allScores = scoreRepo.findByUserIdIn(limitedIds);
        Map<UUID, List<SkillScore>> scoresByUser = allScores.stream()
                .collect(Collectors.groupingBy(SkillScore::getUserId));

        Map<UUID, Skill> skillMap = skillRepo.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (a, b) -> a));
        Map<UUID, CandidateCompositeScore> compositeMap = compositeScoreRepo != null
                ? compositeScoreRepo.findByUserIdIn(limitedIds).stream()
                        .collect(Collectors.toMap(CandidateCompositeScore::getUserId, Function.identity(), (a, b) -> a))
                : Collections.emptyMap();

        List<CandidateSummaryDto> dtos = new ArrayList<>();
        for (UUID uid : limitedIds) {
            CandidateProfile p = profileMap.get(uid);
            if (p == null) continue;

            List<SkillScore> userScores = scoresByUser.getOrDefault(uid, Collections.emptyList());
            List<CandidateSummaryDto.SkillItemDto> skillDtos = new ArrayList<>();
            double totalScore = 0;
            int scoredCount = 0;

            for (SkillScore ss : userScores) {
                Skill sk = skillMap.get(ss.getSkillId());
                if (sk == null) continue;
                Short effScore = ss.getVerifiedScore() != null ? ss.getVerifiedScore() : ss.getSelfScore();
                int num = effScore != null ? effScore.intValue() : 0;
                if (effScore != null) {
                    totalScore += num;
                    scoredCount++;
                }
                skillDtos.add(CandidateSummaryDto.SkillItemDto.builder()
                        .name(sk.getName())
                        .score(num)
                        .level(ss.getLevel() != null ? ss.getLevel().label() : null)
                        .verified(ss.getVerifiedScore() != null)
                        .build());
            }

            int overall = scoredCount > 0 ? (int) Math.round(totalScore / scoredCount) : 0;
            CandidateCompositeScore composite = compositeMap.get(uid);
            if (composite != null && composite.getOverallScore() != null) {
                overall = composite.getOverallScore();
            }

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
        List<SkillScore> scores = scoreRepo.findByUserId(userId);
        if (scores == null || scores.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy điểm kỹ năng thành công", Collections.emptyList()));
        }

        List<SkillScoreInternalResponse> data = scores.stream()
                .map(score -> {
                    Skill skill = skillRepo.findById(score.getSkillId()).orElse(null);
                    return new SkillScoreInternalResponse(
                            score.getSkillId() != null ? score.getSkillId().toString() : (skill != null ? skill.getId().toString() : null),
                            skill != null ? skill.getCode() : null,
                            skill != null ? skill.getName() : null,
                            score.getVerifiedScore() != null ? score.getVerifiedScore().intValue() : null,
                            score.getSelfScore() != null ? score.getSelfScore().intValue() : null
                    );
                })
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Lấy điểm kỹ năng thành công", data));
    }
}

