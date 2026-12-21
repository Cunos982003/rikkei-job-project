package com.example.assessmentservice.controller;

import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.SelfSkillDto;
import com.example.assessmentservice.dto.SkillProfileResponse;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.service.SkillProfileMapper;
import com.example.assessmentservice.service.SkillProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@Validated
@RestController
@RequestMapping("/api/v1/profiles")
public class SkillProfileController {

    private final SkillRepository skillRepo;
    private final SkillScoreRepository scoreRepo;
    private final SkillEvidenceRepository evidenceRepo;
    private final SkillProfileMapper mapper;
    private final SkillProfileService skillProfileService;
    private final ProfileServiceClient profileServiceClient;

    public SkillProfileController(
            SkillRepository skillRepo,
            SkillScoreRepository scoreRepo,
            SkillEvidenceRepository evidenceRepo,
            SkillProfileMapper mapper,
            SkillProfileService skillProfileService,
            ProfileServiceClient profileServiceClient) {
        this.skillRepo = skillRepo;
        this.scoreRepo = scoreRepo;
        this.evidenceRepo = evidenceRepo;
        this.mapper = mapper;
        this.skillProfileService = skillProfileService;
        this.profileServiceClient = profileServiceClient;
    }

    @Operation(summary = "Lấy kỹ năng của tôi")
    @GetMapping("/me/skills")
    public ResponseEntity<ApiResponse<List<SkillProfileResponse>>> getMySkills(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy kỹ năng thành công", buildResponse(effectiveUserId)));
    }

    @Operation(summary = "Lấy người dùng kỹ năng")
    @GetMapping("/{userId}/skills")
    public ResponseEntity<ApiResponse<List<SkillProfileResponse>>> getUserSkills(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole) {
        UUID effectiveRequesterId = resolveUserId(requesterId);
        if (effectiveRequesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!profileServiceClient.canViewProfile(effectiveRequesterId, userId, requesterRole)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy kỹ năng thành công", buildResponse(userId)));
    }

    @Operation(summary = "Tạo hoặc cập nhật tự đánh giá kỹ năng")
    @PutMapping("/me/self-skills")
    public ResponseEntity<ApiResponse<Void>> upsertSelfSkills(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestBody List<@Valid SelfSkillDto> skills) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        skillProfileService.upsertSelfSkills(effectiveUserId, skills);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật kỹ năng tự khai thành công", null));
    }

    private List<SkillProfileResponse> buildResponse(UUID targetUserId) {
        List<SkillScore> scores = scoreRepo.findByUserId(targetUserId);
        if (scores == null || scores.isEmpty()) {
            return List.of();
        }
        Set<UUID> skillIds = scores.stream()
                .map(SkillScore::getSkillId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Skill> skillMap = skillRepo.findAllById(skillIds).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (a, b) -> a));
        Map<UUID, List<SkillEvidence>> evidencesBySkill = evidenceRepo.findByUserId(targetUserId).stream()
                .filter(e -> e.getSkill() != null && e.getSkill().getId() != null)
                .collect(Collectors.groupingBy(e -> e.getSkill().getId()));
        return scores.stream().map(score -> {
            Skill skill = skillMap.get(score.getSkillId());
            if (skill == null) {
                throw new java.util.NoSuchElementException("Không tìm thấy kỹ năng: " + score.getSkillId());
            }
            List<SkillEvidence> evidences = evidencesBySkill.getOrDefault(skill.getId(), List.of());
            return mapper.toDto(skill, score, evidences);
        }).collect(Collectors.toList());
    }

    private UUID resolveUserId(UUID headerUserId) {
        if (headerUserId != null) {
            return headerUserId;
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (Exception ignored) {}
        }
        return null;
    }
}
