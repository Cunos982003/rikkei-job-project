package com.example.profileservice.service;

import com.example.profileservice.common.domain.SourceType;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.controller.AdminProfileEvidenceController;
import com.example.profileservice.controller.InternalEvidenceController;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.SkillEvidenceRepository;
import com.example.profileservice.repository.SkillMappingRepository;
import com.example.profileservice.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class Step0FoundationTest {

    @Test
    void normalizeWeightSource_mapsPmToInternship() {
        assertThat(SourceType.normalizeWeightSource("PM")).isEqualTo("INTERNSHIP");
        assertThat(SourceType.normalizeWeightSource(" pm ")).isEqualTo("INTERNSHIP");
        assertThat(SourceType.normalizeWeightSource("lms")).isEqualTo("LMS");
        assertThat(SourceType.normalizeWeightSource("EXAM")).isEqualTo("EXAM");
        assertThat(SourceType.normalizeWeightSource("MENTOR")).isEqualTo("MENTOR");
        assertThat(SourceType.normalizeWeightSource(null)).isEqualTo("");
    }

    @Test
    void profileVisibility_allowsPublicAndStaffAdmin_blocksPrivateForOthers() {
        CandidateProfileRepository repo = mock(CandidateProfileRepository.class);
        ProfileVisibilityService service = new ProfileVisibilityService(repo);

        UUID ownerId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();

        // Own profile -> always true
        assertThat(service.canViewProfile(ownerId, ownerId)).isTrue();

        // Missing profile -> false
        when(repo.findByUserId(ownerId)).thenReturn(Optional.empty());
        assertThat(service.canViewProfile(viewerId, ownerId)).isFalse();

        // PRIVATE profile -> false for other user, true for STAFF/ADMIN
        CandidateProfile privateProfile = CandidateProfile.builder()
                .userId(ownerId)
                .visibility(Visibility.PRIVATE)
                .build();
        when(repo.findByUserId(ownerId)).thenReturn(Optional.of(privateProfile));
        assertThat(service.canViewProfile(viewerId, ownerId, "CANDIDATE")).isFalse();
        assertThat(service.canViewProfile(viewerId, ownerId, "STAFF")).isTrue();
        assertThat(service.canViewProfile(viewerId, ownerId, "ROLE_ADMIN")).isTrue();

        // PUBLIC profile -> true for other user
        CandidateProfile publicProfile = CandidateProfile.builder()
                .userId(ownerId)
                .visibility(Visibility.PUBLIC)
                .build();
        when(repo.findByUserId(ownerId)).thenReturn(Optional.of(publicProfile));
        assertThat(service.canViewProfile(viewerId, ownerId, "HR")).isTrue();
    }

    @Test
    void internalEvidenceController_requiresInternalTokenWhenConfigured() {
        SkillRecomputeService recomputeService = mock(SkillRecomputeService.class);
        SkillRepository skillRepo = mock(SkillRepository.class);
        SkillMappingRepository mappingRepo = mock(SkillMappingRepository.class);
        InternalEvidenceController controller = new InternalEvidenceController(recomputeService, skillRepo, mappingRepo);
        ReflectionTestUtils.setField(controller, "internalServiceToken", "secret-internal-token");

        InternalEvidenceController.LmsEvidenceRequest req = new InternalEvidenceController.LmsEvidenceRequest();
        req.setUserId(UUID.randomUUID());
        req.setCourseId("JAVA01");
        req.setSkillCode("JAVA_CORE");
        req.setScore((short) 88);

        // Candidate without token -> 403
        ResponseEntity<?> forbidden = controller.addLmsEvidence(null, "CANDIDATE", req);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(recomputeService);

        // Wrong token -> 403
        ResponseEntity<?> wrongToken = controller.addLmsEvidence("wrong-token", null, req);
        assertThat(wrongToken.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Valid internal token -> 200 and recompute triggered
        when(skillRepo.findByCode("JAVA_CORE")).thenReturn(Optional.empty());
        ResponseEntity<?> ok = controller.addLmsEvidence("secret-internal-token", null, req);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(recomputeService).recomputeSkills(eq(req.getUserId()), any());
    }

    @Test
    void adminEvidenceUpdate_triggersSkillRecomputeWhenScoreChanges() {
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        SkillEvidenceRepository evidenceRepo = mock(SkillEvidenceRepository.class);
        AdminChangeLogService changeLogService = mock(AdminChangeLogService.class);
        SkillRecomputeService recomputeService = mock(SkillRecomputeService.class);

        AdminProfileEvidenceController controller = new AdminProfileEvidenceController(
                profileRepo, evidenceRepo, changeLogService);
        controller.setSkillRecomputeService(recomputeService);

        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        SkillEvidence evidence = SkillEvidence.builder()
                .id(evidenceId)
                .userId(userId)
                .skill(Skill.builder().id(UUID.randomUUID()).code("JAVA_CORE").name("Java").group("BACKEND").build())
                .source("LMS")
                .sourceRef("JAVA01")
                .title("Java Course")
                .score((short) 70)
                .recordedAt(OffsetDateTime.now())
                .verified(true)
                .build();

        when(evidenceRepo.findByIdWithSkill(evidenceId)).thenReturn(Optional.of(evidence));
        when(evidenceRepo.save(any(SkillEvidence.class))).thenAnswer(inv -> inv.getArgument(0));

        var request = new AdminProfileEvidenceController.EvidenceUpdateRequest(
                "Điều chỉnh đúng điểm thi thực tế", (short) 90, null, null);
        var response = controller.updateEvidence(adminId, "ADMIN", evidenceId, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(changeLogService).logChangeWithReason(eq("EVIDENCE"), eq(evidenceId), eq("update"), any(), any(), any(), eq(adminId));
        verify(recomputeService).recomputeSkills(userId, List.of());
    }
}
