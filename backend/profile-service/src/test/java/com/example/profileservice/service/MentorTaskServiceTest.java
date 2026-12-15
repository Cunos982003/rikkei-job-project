package com.example.profileservice.service;

import com.example.profileservice.client.AuthClient;
import com.example.profileservice.client.RecruitmentInternalClient;
import com.example.profileservice.client.RecruitmentInternalClient.MentorInterviewRoundItem;
import com.example.profileservice.dto.AuthUserDto;
import com.example.profileservice.dto.MentorTaskDto.*;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.Evaluation;
import com.example.profileservice.entity.EvaluationTemplate;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.EvaluationRepository;
import com.example.profileservice.repository.EvaluationTemplateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MentorTaskServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private EvaluationRepository evaluationRepository;
    @Mock
    private EvaluationTemplateRepository templateRepository;
    @Mock
    private CandidateProfileRepository profileRepository;
    @Mock
    private RecruitmentInternalClient recruitmentInternalClient;
    @Mock
    private AuthClient authClient;

    private MentorTaskService mentorTaskService;

    private UUID mentor1Id;
    private UUID candidate1Id;
    private UUID candidate2Id;
    private UUID round1Id;
    private UUID internTplId;
    private UUID interviewTplId;

    @BeforeEach
    void setUp() {
        mentorTaskService = new MentorTaskService(
                jdbcTemplate,
                evaluationRepository,
                templateRepository,
                profileRepository,
                recruitmentInternalClient);
        ReflectionTestUtils.setField(mentorTaskService, "authClient", authClient);
        ReflectionTestUtils.setField(mentorTaskService, "internalServiceToken", "local-internal-token");

        mentor1Id = UUID.randomUUID();
        candidate1Id = UUID.randomUUID();
        candidate2Id = UUID.randomUUID();
        round1Id = UUID.randomUUID();
        internTplId = UUID.randomUUID();
        interviewTplId = UUID.randomUUID();
    }

    @Test
    @SuppressWarnings("unchecked")
    void getEvaluationTasksReturnsOnlyMentorsInternshipsAndInterviewRoundsWithAccurateCounts() {
        when(authClient.getUserById(mentor1Id, "local-internal-token"))
                .thenReturn(Mono.just(new AuthUserDto(
                        mentor1Id, "lms-m1", "mentor1@rikkei.vn", "Mentor One", "MENTOR", null, false, "ACTIVE")));

        EvaluationTemplate internTpl = EvaluationTemplate.builder()
                .id(internTplId).name("Java Backend – Thực tập").context("INTERNSHIP").active(true).build();
        EvaluationTemplate interviewTpl = EvaluationTemplate.builder()
                .id(interviewTplId).name("Phỏng vấn kỹ thuật chung").context("INTERVIEW").active(true).build();
        when(templateRepository.findAllActiveWithCriteriaOrderByNameAsc())
                .thenReturn(List.of(internTpl, interviewTpl));

        Evaluation draftEval = Evaluation.builder()
                .id(UUID.randomUUID())
                .template(internTpl)
                .userId(candidate1Id)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .batchId("IOC-2026-Q3")
                .status(Evaluation.STATUS_DRAFT)
                .build();
        Evaluation submittedInterviewEval = Evaluation.builder()
                .id(UUID.randomUUID())
                .template(interviewTpl)
                .userId(candidate2Id)
                .mentorId(mentor1Id)
                .context("INTERVIEW")
                .interviewRoundId(round1Id)
                .status(Evaluation.STATUS_SUBMITTED)
                .build();
        when(evaluationRepository.findDetailedByMentorId(mentor1Id))
                .thenReturn(List.of(draftEval, submittedInterviewEval));

        Object internshipRow = mockInternshipRow(
                UUID.randomUUID(), candidate1Id, "IOC-2026-Q3", "Đợt IOC Q3", "Nhóm 1",
                "Rikkei Jobs", "2026-12-30", "Lê Hoàng Cường", "cuong@rikkei.vn", 10, 8);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq("mentor1@rikkei.vn")))
                .thenReturn(List.of(internshipRow));

        when(recruitmentInternalClient.getMentorInterviewRounds("mentor1@rikkei.vn"))
                .thenReturn(List.of(new MentorInterviewRoundItem(
                        round1Id, 1, "Kỹ thuật", "mentor1@rikkei.vn",
                        LocalDateTime.of(2026, 12, 20, 9, 0), null,
                        UUID.randomUUID(), UUID.randomUUID(), candidate2Id, "an@rikkei.vn")));
        when(profileRepository.findAllById(anyIterable()))
                .thenReturn(List.of(CandidateProfile.builder().userId(candidate2Id).fullName("Nguyễn Văn An").email("an@rikkei.vn").build()));

        MentorEvaluationTasksResponse all = mentorTaskService.getEvaluationTasks(mentor1Id, null, null);

        assertEquals(2, all.totalCount());
        assertEquals(1, all.remainingCount()); // candidate1 is DRAFT (remaining), candidate2 is SUBMITTED
        assertEquals(1, all.batches().size());
        assertEquals("IOC-2026-Q3", all.batches().get(0).batchId());

        MentorEvaluationTaskItem internItem = all.items().stream()
                .filter(i -> "INTERNSHIP".equals(i.context())).findFirst().orElseThrow();
        assertEquals("DRAFT", internItem.status());
        assertEquals(draftEval.getId(), internItem.evaluationId());
        assertEquals("Lê Hoàng Cường", internItem.candidateName());

        MentorEvaluationTaskItem interviewItem = all.items().stream()
                .filter(i -> "INTERVIEW".equals(i.context())).findFirst().orElseThrow();
        assertEquals("SUBMITTED", interviewItem.status());
        assertEquals(round1Id, interviewItem.interviewRoundId());
        assertEquals("Nguyễn Văn An", interviewItem.candidateName());

        verify(jdbcTemplate).query(anyString(), any(RowMapper.class), eq("mentor1@rikkei.vn"));
        verify(recruitmentInternalClient).getMentorInterviewRounds("mentor1@rikkei.vn");
    }

    private Object mockInternshipRow(
            UUID internshipId, UUID userId, String batchId, String batchName, String groupName,
            String topicName, String endDate, String fullName, String email, int totalTasks, int acceptedTasks) {
        try {
            Class<?> rowClass = Class.forName("com.example.profileservice.service.MentorTaskService$InternshipRow");
            var ctor = rowClass.getDeclaredConstructor(
                    UUID.class, UUID.class, String.class, String.class, String.class,
                    String.class, String.class, String.class, String.class, int.class, int.class);
            ctor.setAccessible(true);
            return ctor.newInstance(
                    internshipId, userId, batchId, batchName, groupName,
                    topicName, endDate, fullName, email, totalTasks, acceptedTasks);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
