package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminScoreWeightServiceTest {

    @Mock
    private ScoreWeightRepository scoreWeightRepository;

    @Mock
    private AdminChangeLogService changeLogService;

    @Mock
    private SkillScoreRepository skillScoreRepository;

    @Mock
    private SkillRecomputeService skillRecomputeService;

    @Mock
    private AssessmentNotificationClient notificationClient;

    @InjectMocks
    private AdminScoreWeightService service;

    @Test
    void initializeDefaultWeights_usesSingleStatementBatchInsert() {
        UUID adminId = UUID.randomUUID();
        when(scoreWeightRepository.count()).thenReturn(0L);
        when(scoreWeightRepository.insertDefaultWeights(any(), any(), any(), any(), eq(adminId))).thenReturn(4);

        service.initializeDefaultWeights(adminId);

        verify(scoreWeightRepository).insertDefaultWeights(any(), any(), any(), any(), eq(adminId));
        verify(scoreWeightRepository, never()).save(any());
    }

    @Test
    void updateSingleWeight_rejectsChangeThatBreaksSum100AndAllowsNoOp() {
        UUID adminId = UUID.randomUUID();
        ScoreWeight lms = ScoreWeight.builder()
                .id(UUID.randomUUID())
                .source("LMS")
                .weight(new BigDecimal("25.00"))
                .build();
        when(scoreWeightRepository.findBySource("LMS")).thenReturn(Optional.of(lms));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.updateSingleWeight("lms", new BigDecimal("40.00"), adminId)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(scoreWeightRepository, never()).save(any());

        ScoreWeight unchanged = service.updateSingleWeight("LMS", new BigDecimal("25.00"), adminId);
        assertSame(lms, unchanged);
    }

    @Test
    void runBulkRecompute_recomputesAllUsersAndContinuesOnSingleFailure() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        service.setSkillScoreRepository(skillScoreRepository);
        service.setSkillRecomputeService(skillRecomputeService);
        service.setNotificationClient(notificationClient);

        when(skillScoreRepository.findDistinctUserIds()).thenReturn(List.of(u1, u2));
        doThrow(new RuntimeException("boom")).when(skillRecomputeService).recomputeComposite(u1);

        service.runBulkRecompute(12345L);

        verify(skillRecomputeService).recomputeComposite(u1);
        verify(skillRecomputeService).recomputeComposite(u2);
        verify(notificationClient, never()).sendNotification(
                eq(u1), any(), any(), any(), any(), any(), any(), any());
        verify(notificationClient).sendNotification(
                eq(u2), eq("CANDIDATE"), eq("PROFILE_REVIEWED"), any(), any(), eq("/profile/skills"), any(), eq("score-weight-recompute:" + u2 + ":12345"));
    }

    @Test
    void updateWeights_rejectsCaseInsensitiveDuplicateSources() {
        UUID adminId = UUID.randomUUID();
        List<AdminScoreWeightService.WeightUpdateRequest> duplicate = List.of(
                new AdminScoreWeightService.WeightUpdateRequest("lms", BigDecimal.valueOf(25)),
                new AdminScoreWeightService.WeightUpdateRequest("LMS", BigDecimal.valueOf(25)),
                new AdminScoreWeightService.WeightUpdateRequest("INTERNSHIP", BigDecimal.valueOf(25)),
                new AdminScoreWeightService.WeightUpdateRequest("MENTOR", BigDecimal.valueOf(25))
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.updateWeights(duplicate, adminId)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(scoreWeightRepository, never()).updateAllWeights(any(), any(), any(), any(), any());
    }
}

