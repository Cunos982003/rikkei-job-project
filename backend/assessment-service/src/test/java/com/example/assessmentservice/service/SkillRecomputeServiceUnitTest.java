package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.entity.SkillScoreId;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.skill.application.dto.ExternalRecordDto;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SkillRecomputeServiceUnitTest {

    @Mock
    private SkillMappingRepository mappingRepo;

    @Mock
    private SkillEvidenceRepository evidenceRepo;

    @Mock
    private SkillScoreRepository scoreRepo;

    @Mock
    private SkillRepository skillRepo;

    private SkillRecomputeService service;

    @BeforeEach
    void setUp() {
        service = new SkillRecomputeService(
                mappingRepo,
                evidenceRepo,
                scoreRepo,
                skillRepo,
                new EvidenceDecayCalculator());
    }

    @Test
    void recomputeSkills_appliesMappingWeightAndTimeDecayInBothNumeratorAndDenominator() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = UUID.randomUUID();
        Skill javaSkill = Skill.builder().id(javaSkillId).code("JAVA_CORE").name("Java Core").group("Programming").build();

        SkillMapping java01Mapping = SkillMapping.builder()
                .source("LMS")
                .sourceCode("JAVA01")
                .skill(javaSkill)
                .weight(new BigDecimal("0.70"))
                .build();
        SkillMapping spring01Mapping = SkillMapping.builder()
                .source("LMS")
                .sourceCode("SPRING01")
                .skill(javaSkill)
                .weight(new BigDecimal("0.20"))
                .build();

        ExternalRecordDto rec1 = new ExternalRecordDto("LMS", "JAVA01", "Java Course", (short) 90, OffsetDateTime.now().minusDays(10));
        ExternalRecordDto rec2 = new ExternalRecordDto("LMS", "SPRING01", "Spring Course", (short) 60, OffsetDateTime.now().minusDays(400));

        when(mappingRepo.findBySourceAndSourceCode("LMS", "JAVA01")).thenReturn(List.of(java01Mapping));
        when(mappingRepo.findBySourceAndSourceCode("LMS", "SPRING01")).thenReturn(List.of(spring01Mapping));

        SkillEvidence ev1 = SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("LMS")
                .sourceRef("JAVA01")
                .title("Java Course")
                .score((short) 90)
                .recordedAt(rec1.recordedAt())
                .verified(true)
                .build();
        SkillEvidence ev2 = SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("LMS")
                .sourceRef("SPRING01")
                .title("Spring Course")
                .score((short) 60)
                .recordedAt(rec2.recordedAt())
                .verified(true)
                .build();

        when(evidenceRepo.findByUserId(userId)).thenReturn(List.of(ev1, ev2));
        when(mappingRepo.findBySkillIdIn(any())).thenReturn(List.of(java01Mapping, spring01Mapping));
        when(scoreRepo.findById(new SkillScoreId(userId, javaSkillId))).thenReturn(Optional.empty());

        service.recomputeSkills(userId, List.of(rec1, rec2));

        ArgumentCaptor<SkillScore> scoreCaptor = ArgumentCaptor.forClass(SkillScore.class);
        verify(scoreRepo).save(scoreCaptor.capture());

        SkillScore saved = scoreCaptor.getValue();
        assertThat(saved.getVerifiedScore()).isEqualTo((short) 86);
        assertThat(saved.getLevel()).isEqualTo(Level.NANG_CAO);
        assertThat(saved.getLevel().label()).isEqualTo("Nâng cao");
    }

    @Test
    void recomputeComposite_defersMarkStaleUntilAfterCommit() {
        UUID userId = UUID.randomUUID();
        CompositeScoreService compositeService = mock(CompositeScoreService.class);
        com.example.assessmentservice.client.JobMatchStaleClient staleClient =
                mock(com.example.assessmentservice.client.JobMatchStaleClient.class);
        service.setCompositeScoreService(compositeService);
        service.setJobMatchStaleClient(staleClient);
        when(compositeService.recomputeComposite(userId))
                .thenReturn(com.example.assessmentservice.entity.CandidateCompositeScore.builder().userId(userId).build());

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            service.recomputeComposite(userId);
            verify(staleClient, never()).markStaleForUser(userId);

            for (var sync : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(staleClient).markStaleForUser(userId);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
