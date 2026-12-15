package com.example.profileservice.service;

import com.example.profileservice.client.ExternalMockClient;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ExternalRecord;
import com.example.profileservice.entity.SkillMapping;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ExternalRecordRepository;
import com.example.profileservice.repository.ManualOverrideRepository;
import com.example.profileservice.repository.SkillMappingRepository;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternshipSyncServiceTest {

    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private ExternalRecordRepository externalRecordRepo;
    @Mock
    private CandidateProfileRepository candidateProfileRepo;
    @Mock
    private SkillMappingRepository skillMappingRepo;
    @Mock
    private ExternalMockClient mockClient;
    @Mock
    private SkillRecomputeService skillRecomputeService;
    @Mock
    private ManualOverrideRepository manualOverrideRepo;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private InternshipSyncService service;

    @BeforeEach
    void setUp() {
        service = new InternshipSyncService(
                jdbc,
                externalRecordRepo,
                candidateProfileRepo,
                skillMappingRepo,
                mockClient,
                skillRecomputeService,
                objectMapper);
        ReflectionTestUtils.setField(service, "manualOverrideRepo", manualOverrideRepo);
    }

    @Test
    void syncUserInternships_upsertsBatchTasksPortfolioAndRecomputesUpdatedScore() throws Exception {
        UUID userId = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");
        UUID internshipId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .userId(userId)
                .email("candidate1@rikkeijobs.test")
                .build();

        when(candidateProfileRepo.findById(userId)).thenReturn(Optional.of(profile));
        when(mockClient.resolveStudentId(userId, "candidate1@rikkeijobs.test")).thenReturn("std-001");
        when(skillMappingRepo.findBySource("PM")).thenReturn(List.of(
                SkillMapping.builder().source("PM").sourceCode("JAVA_BACKEND").build()));

        JsonNode firstPayload = objectMapper.readTree("""
                [
                  {
                    "batchId": "IOC-2026-B1",
                    "batchName": "Đợt IOC Mùa Thu 2026",
                    "groupName": "Nhóm 01 - Java Banking Gateway",
                    "topicName": "Java Backend Payment Gateway",
                    "mentorEmail": "mentor1@rikkeijobs.test",
                    "startDate": "2026-09-15",
                    "endDate": "2026-11-30",
                    "finalScore": 8.5,
                    "tasks": [
                      { "title": "ERD Design", "acceptedScore": 90.0, "acceptedAt": "2026-10-10T17:00:00Z" },
                      { "title": "REST API", "acceptedScore": 85.0, "acceptedAt": "2026-10-22T17:00:00Z" }
                    ]
                  }
                ]
                """);

        when(mockClient.getPmInternships("std-001")).thenReturn(firstPayload);
        when(externalRecordRepo.findBySourceAndSourceKey("PM", "PM_std-001_IOC-2026-B1"))
                .thenReturn(Optional.empty());
        when(externalRecordRepo.save(any(ExternalRecord.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jdbc.queryForObject(anyString(), eq(UUID.class), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(internshipId);

        service.syncUserInternships(userId);

        // Upsert 1 portfolio project source=IOC using ON CONFLICT (idempotent)
        verify(jdbc).update(
                contains("INSERT INTO portfolio_projects"),
                eq(userId),
                eq("IOC-2026-B1"),
                eq("Java Backend Payment Gateway"),
                eq("Thực tập sinh – Nhóm 01 - Java Banking Gateway"),
                isNull(), isNull(), isNull(), isNull(),
                eq(LocalDate.of(2026, 9, 15)),
                eq(LocalDate.of(2026, 11, 30)),
                eq(internshipId));

        ArgumentCaptor<List<ExternalRecordDto>> dtoCaptor = ArgumentCaptor.forClass(List.class);
        verify(skillRecomputeService, times(1)).recomputeSkills(eq(userId), dtoCaptor.capture());
        assertEquals(1, dtoCaptor.getValue().size());
        assertEquals((short) 85, dtoCaptor.getValue().get(0).score());
        assertEquals("JAVA_BACKEND", dtoCaptor.getValue().get(0).sourceCode());

        // Second sync after mock finalScore changes from 8.5 -> 9.5
        JsonNode updatedPayload = objectMapper.readTree("""
                [
                  {
                    "batchId": "IOC-2026-B1",
                    "batchName": "Đợt IOC Mùa Thu 2026",
                    "groupName": "Nhóm 01 - Java Banking Gateway",
                    "topicName": "Java Backend Payment Gateway",
                    "mentorEmail": "mentor1@rikkeijobs.test",
                    "finalScore": 9.5,
                    "tasks": []
                  }
                ]
                """);
        ExternalRecord savedRecord = ExternalRecord.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .source("PM")
                .sourceKey("PM_std-001_IOC-2026-B1")
                .build();
        when(mockClient.getPmInternships("std-001")).thenReturn(updatedPayload);
        when(externalRecordRepo.findBySourceAndSourceKey("PM", "PM_std-001_IOC-2026-B1"))
                .thenReturn(Optional.of(savedRecord));
        when(manualOverrideRepo.findByRecordId(savedRecord.getId())).thenReturn(List.of());

        service.syncUserInternships(userId);

        verify(skillRecomputeService, times(2)).recomputeSkills(eq(userId), dtoCaptor.capture());
        assertEquals((short) 95, dtoCaptor.getValue().get(0).score());
    }

    @Test
    void syncUserInternships_candidateWithoutInternship_doesNotFallbackToStd001() {
        UUID userId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .userId(userId)
                .email("tungvntob@gmail.com")
                .build();

        ExternalMockClient realResolver = new ExternalMockClient(
                "http://localhost:9000", "k", 2, 0, objectMapper);
        assertEquals("tungvntob@gmail.com", realResolver.resolveStudentId(userId, "tungvntob@gmail.com"));
        assertEquals("std-002", realResolver.resolveStudentId(userId, "candidate2@rikkeijobs.test"));

        when(candidateProfileRepo.findById(userId)).thenReturn(Optional.of(profile));
        when(mockClient.resolveStudentId(userId, "tungvntob@gmail.com")).thenReturn("tungvntob@gmail.com");
        when(mockClient.getPmInternships("tungvntob@gmail.com")).thenReturn(objectMapper.createArrayNode());
        when(externalRecordRepo.findByUserIdAndSource(userId, "PM")).thenReturn(List.of());

        service.syncUserInternships(userId);

        verifyNoInteractions(jdbc);
        verifyNoInteractions(skillRecomputeService);
    }

    @Test
    void syncUserInternships_fallsBackToCachedExternalRecordsWhenMockUnavailable() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .userId(userId)
                .email("candidate3@rikkeijobs.test")
                .build();

        when(candidateProfileRepo.findById(userId)).thenReturn(Optional.of(profile));
        when(mockClient.resolveStudentId(userId, "candidate3@rikkeijobs.test")).thenReturn("std-003");
        when(mockClient.getPmInternships("std-003"))
                .thenThrow(new ExternalMockClient.ExternalServiceException("mock unavailable", new RuntimeException("timeout")));

        ExternalRecord cached = ExternalRecord.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .source("PM")
                .sourceKey("PM_std-003_IOC-2026-B1")
                .payload("""
                        {
                          "batchId": "IOC-2026-B1",
                          "batchName": "Đợt thực tập IOC Mùa Thu 2026",
                          "groupName": "Nhóm 03",
                          "topicName": "Rikkei Jobs",
                          "mentorEmail": "mentor1@rikkeijobs.test",
                          "finalScore": 91.0,
                          "tasks": []
                        }
                        """)
                .build();
        when(externalRecordRepo.findByUserIdAndSource(userId, "PM")).thenReturn(List.of(cached));
        when(skillMappingRepo.findBySource("PM")).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(UUID.class), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(internshipId);

        assertDoesNotThrow(() -> service.syncUserInternships(userId));
        verify(skillRecomputeService, times(1)).recomputeSkills(eq(userId), anyList());
    }

    @Test
    void normalizeScoreTo100_handlesScale10AndScale100() {
        assertEquals((short) 85, InternshipSyncService.normalizeScoreTo100(8.5));
        assertEquals((short) 100, InternshipSyncService.normalizeScoreTo100(10.0));
        assertEquals((short) 86, InternshipSyncService.normalizeScoreTo100(85.5));
        assertEquals((short) 0, InternshipSyncService.normalizeScoreTo100(-2.0));
    }
}
