package com.example.profileservice.service;

import com.example.profileservice.common.domain.Level;
import com.example.profileservice.dto.SelfSkillDto;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.entity.SkillMapping;
import com.example.profileservice.entity.SkillScore;
import com.example.profileservice.repository.SkillEvidenceRepository;
import com.example.profileservice.repository.SkillMappingRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.repository.SkillScoreRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SelfSkillWeightedScoreTest {

    @Mock
    private SkillEvidenceRepository evidenceRepo;

    @Mock
    private SkillScoreRepository scoreRepo;

    @Mock
    private SkillRepository skillRepo;

    @Mock
    private SkillMappingRepository mappingRepo;

    private SkillProfileService skillProfileService;

    @BeforeEach
    void setUp() {
        skillProfileService = new SkillProfileService(
                evidenceRepo,
                scoreRepo,
                skillRepo,
                new ObjectMapper());
        skillProfileService.setMappingRepo(mappingRepo);
    }

    @Test
    void upsertSelfSkills_preservesWeightedVerifiedScoreAndUsesVerifiedForLevel() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        Skill javaSkill = Skill.builder().id(skillId).code("JAVA_CORE").name("Java Core").group("Programming").build();

        when(skillRepo.findById(skillId)).thenReturn(Optional.of(javaSkill));
        when(evidenceRepo.findByUserIdAndSkillIdAndSourceAndSourceRef(userId, skillId, "SELF", "SELF_JAVA_CORE"))
                .thenReturn(Optional.empty());
        when(evidenceRepo.save(any(SkillEvidence.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scoreRepo.findByUserIdAndSkillId(userId, skillId)).thenReturn(Optional.empty());

        SkillEvidence lmsRecent = SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("LMS")
                .sourceRef("JAVA01")
                .score((short) 80)
                .recordedAt(OffsetDateTime.now().minusDays(10))
                .verified(true)
                .build();
        SkillEvidence lmsOld = SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("LMS")
                .sourceRef("SPRING01")
                .score((short) 60)
                .recordedAt(OffsetDateTime.now().minusDays(400))
                .verified(true)
                .build();
        SkillEvidence selfEv = SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("SELF")
                .sourceRef("SELF_JAVA_CORE")
                .score((short) 95)
                .recordedAt(OffsetDateTime.now())
                .verified(false)
                .build();

        when(evidenceRepo.findByUserIdAndSkillId(userId, skillId)).thenReturn(List.of(lmsRecent, lmsOld, selfEv));
        when(mappingRepo.findBySkillId(skillId)).thenReturn(List.of(
                SkillMapping.builder().source("LMS").sourceCode("JAVA01").skill(javaSkill).weight(new BigDecimal("0.70")).build(),
                SkillMapping.builder().source("LMS").sourceCode("SPRING01").skill(javaSkill).weight(new BigDecimal("0.30")).build()
        ));

        skillProfileService.upsertSelfSkills(userId, List.of(new SelfSkillDto(skillId, 95)));

        ArgumentCaptor<SkillScore> captor = ArgumentCaptor.forClass(SkillScore.class);
        verify(scoreRepo).save(captor.capture());

        SkillScore saved = captor.getValue();
        // (80 * 0.70 * 1.0 + 60 * 0.30 * 0.5) / (0.70 * 1.0 + 0.30 * 0.5) = 65 / 0.85 = 76
        assertThat(saved.getVerifiedScore()).isEqualTo((short) 76);
        assertThat(saved.getSelfScore()).isEqualTo((short) 95);
        assertThat(saved.getLevel()).isEqualTo(Level.VUNG);
    }
}
