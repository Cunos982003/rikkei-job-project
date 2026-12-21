package com.example.assessmentservice.skill.api;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.SkillScoreInternalResponse;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping("/api/v1/profiles/internal")
public class InternalSkillScoreController {

    private final SkillScoreRepository scoreRepo;
    private final SkillRepository skillRepo;
    private final String internalServiceToken;

    @Autowired
    public InternalSkillScoreController(
            SkillScoreRepository scoreRepo,
            SkillRepository skillRepo,
            @Value("${app.internal.service-token:}") String internalServiceToken) {
        this.scoreRepo = scoreRepo;
        this.skillRepo = skillRepo;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public InternalSkillScoreController(SkillScoreRepository scoreRepo, SkillRepository skillRepo) {
        this(scoreRepo, skillRepo, "");
    }

    @Operation(summary = "Lấy ứng viên kỹ năng điểm số (nội bộ)")
    @GetMapping("/{userId}/skill-scores")
    public ResponseEntity<ApiResponse<List<SkillScoreInternalResponse>>> getCandidateSkillScores(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {

        if (!isAuthorizedInternalCall(providedToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực dịch vụ nội bộ"));
        }

        log.info("Lấy điểm kỹ năng nội bộ cho userId={}", userId);
        List<SkillScore> scores = scoreRepo.findByUserId(userId);
        if (scores == null || scores.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy điểm kỹ năng thành công", Collections.emptyList()));
        }

        Set<UUID> skillIds = scores.stream()
                .map(SkillScore::getSkillId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Skill> skillMap = skillRepo.findAllById(skillIds).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (a, b) -> a));

        List<SkillScoreInternalResponse> data = scores.stream()
                .map(score -> {
                    Skill skill = skillMap.get(score.getSkillId());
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

    private boolean isAuthorizedInternalCall(String providedToken) {
        if (!internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_INTERNAL_SERVICE".equals(a.getAuthority()));
    }
}
