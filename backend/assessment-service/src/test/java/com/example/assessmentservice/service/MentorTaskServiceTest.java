package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.client.ProfileServiceClient.MentorInternshipRow;
import com.example.assessmentservice.client.RecruitmentInternalClient;
import com.example.assessmentservice.client.RecruitmentInternalClient.MentorInterviewRoundItem;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.dto.MentorTaskDto.*;
import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.security.JwtTokenProvider;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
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
    private ProfileServiceClient profileServiceClient;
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
                profileServiceClient,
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
    void getEvaluationTasksReturnsOnlyMentorsInternshipsAndInterviewRoundsWithAccurateCounts() {
        when(authClient.getUserById(mentor1Id, "local-internal-token"))
                .thenReturn(new AuthUserDto(
                        mentor1Id, "lms-m1", "mentor1@rikkei.vn", "Mentor One", "MENTOR", null, false, "ACTIVE"));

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

        MentorInternshipRow internshipRow = new MentorInternshipRow(
                UUID.randomUUID(), candidate1Id, "Lê Hoàng Cường", "cuong@rikkei.vn",
                "IOC-2026-Q3", "Đợt IOC Q3", "Nhóm 1", "Rikkei Jobs",
                null, LocalDate.of(2026, 12, 30), null, 10, BigDecimal.valueOf(80));
        when(profileServiceClient.getMentorInternships("mentor1@rikkei.vn", true))
                .thenReturn(List.of(internshipRow));

        when(recruitmentInternalClient.getMentorInterviewRounds("mentor1@rikkei.vn"))
                .thenReturn(List.of(new MentorInterviewRoundItem(
                        round1Id, 1, "Kỹ thuật", "mentor1@rikkei.vn",
                        LocalDateTime.of(2026, 12, 20, 9, 0), null,
                        UUID.randomUUID(), UUID.randomUUID(), candidate2Id, "an@rikkei.vn")));
        when(profileServiceClient.getCandidateSummaries(anyCollection()))
                .thenReturn(Map.of(candidate2Id, new CandidateSummary(candidate2Id, "Nguyễn Văn An", "an@rikkei.vn", null, "PUBLIC")));

        MentorEvaluationTasksResponse all = mentorTaskService.getEvaluationTasks(mentor1Id, null, null);

        assertEquals(2, all.totalCount());
        assertEquals(1, all.remainingCount());
        assertEquals(1, all.batches().size());
        assertEquals("IOC-2026-Q3", all.batches().get(0).batchId());

        MentorEvaluationTaskItem internItem = all.items().stream()
                .filter(i -> "INTERNSHIP".equals(i.context())).findFirst().orElseThrow();
        assertEquals("DRAFT", internItem.status());
        assertEquals("ACTIVE", internItem.internshipStatus());
        assertEquals(draftEval.getId(), internItem.evaluationId());
        assertEquals("Lê Hoàng Cường", internItem.candidateName());

        MentorEvaluationTaskItem interviewItem = all.items().stream()
                .filter(i -> "INTERVIEW".equals(i.context())).findFirst().orElseThrow();
        assertEquals("SUBMITTED", interviewItem.status());
        assertNull(interviewItem.internshipStatus());
        assertEquals(round1Id, interviewItem.interviewRoundId());
        assertEquals("Nguyễn Văn An", interviewItem.candidateName());

        verify(profileServiceClient).getMentorInternships("mentor1@rikkei.vn", true);
        verify(recruitmentInternalClient).getMentorInterviewRounds("mentor1@rikkei.vn");
    }

    @Test
    void getEvaluationTasksIncludesCompletedAndClosedInternshipsWithInternshipStatus() {
        MentorInternshipRow completedRow = new MentorInternshipRow(
                UUID.randomUUID(), candidate1Id, "Khổng Thị Hà", "ha@rikkei.vn",
                "1212", "Đợt 1212", "Nhóm 1", "Backend",
                null, LocalDate.of(2027, 1, 9), null, 0, null, 0L, "COMPLETED");
        MentorInternshipRow closedRow = new MentorInternshipRow(
                UUID.randomUUID(), candidate2Id, "Trần Văn Bình", "binh@rikkei.vn",
                "1213", "Đợt 1213", "Nhóm 2", "Frontend",
                null, LocalDate.of(2026, 11, 15), null, 5, BigDecimal.valueOf(88), 5L, "CLOSED");
        when(evaluationRepository.findDetailedByMentorId(mentor1Id)).thenReturn(List.of());
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test", true))
                .thenReturn(List.of(completedRow, closedRow));

        MentorEvaluationTasksResponse res = mentorTaskService.getEvaluationTasks(
                mentor1Id, "mentor1@rikkeijobs.test", "INTERNSHIP", null);

        assertEquals(2, res.items().size());
        assertEquals("COMPLETED", res.items().get(0).internshipStatus());
        assertEquals("CLOSED", res.items().get(1).internshipStatus());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getMentorStudentsUsesHeaderEmailHintWithoutCallingAuthService() {
        MentorInternshipRow internshipRow = new MentorInternshipRow(
                UUID.randomUUID(), candidate1Id, "Lê Hoàng Cường", "candidate3@rikkeijobs.test",
                "IOC-2026-B1", "Đợt IOC Mùa Thu", "Nhóm 3", "Rikkei Jobs MVP",
                null, LocalDate.of(2026, 11, 30), new BigDecimal("91.00"), 3, BigDecimal.valueOf(90), 3L);
        when(evaluationRepository.findDetailedByMentorId(mentor1Id)).thenReturn(List.of());
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test"))
                .thenReturn(List.of(internshipRow));

        List<MentorStudentItemDto> students = mentorTaskService.getMentorStudents(mentor1Id, " mentor1@rikkeijobs.test ");

        assertEquals(1, students.size());
        assertEquals("Lê Hoàng Cường", students.get(0).fullName());
        assertEquals(100, students.get(0).progressPercent());
        assertEquals(new BigDecimal("91.00"), students.get(0).finalScore());
        assertEquals("PENDING", students.get(0).evaluationStatus());
        verifyNoInteractions(authClient);
    }

    @Test
    void getMentorStudentsFallsBackToJwtEmailWhenHeaderAndAuthServiceUnavailable() {
        String secret = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
        JwtTokenProvider tokenProvider = new JwtTokenProvider(secret);
        ReflectionTestUtils.setField(mentorTaskService, "jwtTokenProvider", tokenProvider);

        String jwt = Jwts.builder()
                .subject(mentor1Id.toString())
                .claim("email", "mentor1@rikkeijobs.test")
                .claim("role", "ROLE_MENTOR")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        mentor1Id.toString(),
                        jwt,
                        List.of(new SimpleGrantedAuthority("ROLE_MENTOR"))));

        MentorInternshipRow internshipRow = new MentorInternshipRow(
                UUID.randomUUID(), candidate1Id, "Lê Hoàng Cường", "candidate3@rikkeijobs.test",
                "IOC-2026-B3", "Đợt IOC Q3/2026", "Nhóm 3", "Fullstack Engineer",
                null, LocalDate.of(2026, 9, 30), new BigDecimal("8.40"), 2, BigDecimal.valueOf(84));
        when(evaluationRepository.findDetailedByMentorId(mentor1Id)).thenReturn(List.of());
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test"))
                .thenReturn(List.of(internshipRow));

        List<MentorStudentItemDto> students = mentorTaskService.getMentorStudents(mentor1Id);

        assertEquals(1, students.size());
        assertEquals("IOC-2026-B3", students.get(0).batchId());
        assertEquals(new BigDecimal("8.40"), students.get(0).finalScore());
        assertTrue(students.get(0).overdue());
        verifyNoInteractions(authClient);
    }

    @Test
    void getCandidateSummary_forwardsBatchIdToProfileService() {
        when(profileServiceClient.getCandidateSummary(candidate1Id)).thenReturn(java.util.Optional.empty());
        when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(candidate1Id)))
                .thenReturn(List.of());
        when(profileServiceClient.getCandidateInternshipTasks(candidate1Id, null, "IOC-2026-B1"))
                .thenReturn(List.of());

        mentorTaskService.getCandidateSummary(candidate1Id, "IOC-2026-B1");

        verify(profileServiceClient).getCandidateInternshipTasks(candidate1Id, null, "IOC-2026-B1");
    }

    @Test
    void getMentorStudentsUsesRealAcceptedTaskCountInsteadOfAssuming100Percent() {
        MentorInternshipRow row = new MentorInternshipRow(
                UUID.randomUUID(), candidate1Id, "Lê Hoàng Cường", "candidate3@rikkeijobs.test",
                "IOC-2026-B1", "Đợt IOC Mùa Thu", "Nhóm 3", "Rikkei Jobs MVP",
                null, LocalDate.of(2026, 11, 30), new BigDecimal("80.00"), 10, BigDecimal.valueOf(80), 1L);
        when(evaluationRepository.findDetailedByMentorId(mentor1Id)).thenReturn(List.of());
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test"))
                .thenReturn(List.of(row));

        List<MentorStudentItemDto> students = mentorTaskService.getMentorStudents(mentor1Id, "mentor1@rikkeijobs.test");

        assertEquals(1, students.size());
        assertEquals(10, students.get(0).totalTasks());
        assertEquals(1, students.get(0).acceptedTasks());
        assertEquals(10, students.get(0).progressPercent());
    }
}
