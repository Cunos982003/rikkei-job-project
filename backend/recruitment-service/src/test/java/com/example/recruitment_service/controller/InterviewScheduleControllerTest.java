package com.example.recruitment_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.recruitment_service.dto.CompanyInterviewInvitationResponse;
import com.example.recruitment_service.dto.InterviewRoomAccessResponse;
import com.example.recruitment_service.dto.InterviewScheduleResponse;
import com.example.recruitment_service.dto.InterviewSlotResponse;
import com.example.recruitment_service.enums.InterviewInvitationStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.InterviewScheduleService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest
@ActiveProfiles("test")
class InterviewScheduleControllerTest {
    private static final String JWT_SECRET = "test-only-signing-key-not-for-production";
    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @MockitoBean
    private InterviewScheduleService interviewScheduleService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    @Test
    void allowsHrToReadSentInterviewInvitationsWithFilters() throws Exception {
        UUID roundId = UUID.randomUUID();
        UUID recruitmentId = UUID.randomUUID();
        UUID slotId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-02T10:00:00Z");

        when(interviewScheduleService.listCompanyInterviewInvitations(
                any(UserPrincipal.class),
                eq(InterviewInvitationStatus.PENDING_CANDIDATE),
                eq("candidate1")))
                .thenReturn(List.of(new CompanyInterviewInvitationResponse(
                        roundId,
                        recruitmentId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "candidate1@rikkei.vn",
                        RecruitmentStatus.INTERVIEW,
                        1,
                        "Kỹ thuật",
                        "tech@rikkei.vn",
                        InterviewInvitationStatus.PENDING_CANDIDATE,
                        now,
                        now.plusSeconds(3600),
                        0,
                        1,
                        1,
                        List.of(new InterviewSlotResponse(
                                slotId,
                                roundId,
                                now.plusSeconds(86400),
                                now.plusSeconds(90000),
                                InterviewSlotStatus.OPEN)),
                        null)));

        mockMvc.perform(get("/api/v1/companies/me/interview-invitations")
                        .param("status", "PENDING_CANDIDATE")
                        .param("q", "candidate1")
                        .header(HttpHeaders.AUTHORIZATION, bearer("HR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].roundId").value(roundId.toString()))
                .andExpect(jsonPath("$.data[0].invitationStatus").value("PENDING_CANDIDATE"))
                .andExpect(jsonPath("$.data[0].openSlotsCount").value(1));

        verify(interviewScheduleService).listCompanyInterviewInvitations(
                any(UserPrincipal.class),
                eq(InterviewInvitationStatus.PENDING_CANDIDATE),
                eq("candidate1"));
    }

    @Test
    void rejectsNonHrRolesOnSentInterviewInvitationsEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/companies/me/interview-invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearer("CANDIDATE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/companies/me/interview-invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearer("STAFF")))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsHrToPassOptionalResponseDeadlineWhenProposingSlots() throws Exception {
        UUID roundId = UUID.randomUUID();
        UUID slotId = UUID.randomUUID();
        Instant deadline = Instant.parse("2026-12-03T10:00:00Z");
        Instant start = Instant.parse("2026-12-04T02:00:00Z");
        Instant end = Instant.parse("2026-12-04T03:00:00Z");

        when(interviewScheduleService.proposeSlots(
                eq(roundId), anyList(), eq(deadline), any(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(new InterviewSlotResponse(slotId, roundId, start, end, InterviewSlotStatus.OPEN)));

        mockMvc.perform(post("/api/v1/rounds/{roundId}/slots", roundId)
                        .param("responseDeadline", deadline.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer("HR"))
                        .header("X-User-Id", "11111111-1111-4111-8111-111111111111")
                        .header("X-User-Role", "HR")
                        .contentType("application/json")
                        .content("[{\"startAt\":\"" + start + "\",\"endAt\":\"" + end + "\"}]"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(slotId.toString()));

        verify(interviewScheduleService).proposeSlots(
                eq(roundId), anyList(), eq(deadline), any(), anyString(), anyString(), anyString());
    }

    @Test
    void allowsCandidateAndHrOnRoomAccessAndForbidsStaff() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        UUID roundId = UUID.randomUUID();
        UUID recruitmentId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-02T10:00:00Z");

        when(interviewScheduleService.getRoomAccess(eq(scheduleId), any(UserPrincipal.class)))
                .thenReturn(new InterviewRoomAccessResponse(
                        scheduleId,
                        roundId,
                        recruitmentId,
                        1,
                        "Kỹ thuật",
                        "cand@rikkei.vn",
                        "hr@rikkei.vn",
                        now,
                        now.plusSeconds(3600),
                        InterviewScheduleStatus.SCHEDULED,
                        "PARTICIPANT",
                        "cand@rikkei.vn",
                        "/interviews/room/" + scheduleId,
                        "/ws/interviews",
                        "room-tok",
                        List.of()));

        mockMvc.perform(get("/api/v1/interviews/{scheduleId}/room-access", scheduleId)
                        .header(HttpHeaders.AUTHORIZATION, bearer("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scheduleId").value(scheduleId.toString()))
                .andExpect(jsonPath("$.data.wsPath").value("/ws/interviews"));

        mockMvc.perform(get("/api/v1/interviews/{scheduleId}/room-access", scheduleId)
                        .header(HttpHeaders.AUTHORIZATION, bearer("HR")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/interviews/{scheduleId}/room-access", scheduleId)
                        .header(HttpHeaders.AUTHORIZATION, bearer("STAFF")))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsOnlyHrToCompleteInterviewRoom() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        UUID roundId = UUID.randomUUID();
        UUID slotId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-02T10:00:00Z");

        when(interviewScheduleService.completeInterview(eq(scheduleId), any(UserPrincipal.class)))
                .thenReturn(new InterviewScheduleResponse(
                        scheduleId,
                        roundId,
                        slotId,
                        now,
                        now.plusSeconds(3600),
                        "/interviews/room/" + scheduleId,
                        null,
                        null,
                        InterviewScheduleStatus.DONE));

        mockMvc.perform(post("/api/v1/interviews/{scheduleId}/complete", scheduleId)
                        .header(HttpHeaders.AUTHORIZATION, bearer("CANDIDATE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/interviews/{scheduleId}/complete", scheduleId)
                        .header(HttpHeaders.AUTHORIZATION, bearer("HR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"));
    }

    private String bearer(String role) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", role)
                .claim("email", role.toLowerCase() + "@test.local")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)));
        if ("HR".equals(role)) {
            builder.claim("companyId", COMPANY_ID.toString());
        }
        return "Bearer " + builder.compact();
    }
}
