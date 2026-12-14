package com.example.recruitment_service.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardAlertsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardSummaryResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardTrendsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.AiStatsData;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.AuthUserStatsData;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.JobAdminStatsData;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;

class AdminDashboardServiceTest {

    private AdminDashboardUpstreamClient upstreamClient;
    private RecruitmentRepository recruitmentRepository;
    private InterviewScheduleRepository interviewScheduleRepository;
    private OfferRepository offerRepository;
    private AdminDashboardProperties properties;
    private AtomicLong currentEpochSeconds;
    private AdminDashboardService service;

    @BeforeEach
    void setUp() {
        upstreamClient = mock(AdminDashboardUpstreamClient.class);
        recruitmentRepository = mock(RecruitmentRepository.class);
        interviewScheduleRepository = mock(InterviewScheduleRepository.class);
        offerRepository = mock(OfferRepository.class);
        properties = new AdminDashboardProperties();
        properties.setCacheTtlSeconds(45);
        properties.setUpstreamTimeoutMs(400L);
        properties.setTimezone("UTC");

        // 2026-12-14T10:00:00Z
        currentEpochSeconds = new AtomicLong(Instant.parse("2026-12-14T10:00:00Z").getEpochSecond());
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochSecond(currentEpochSeconds.get());
            }
        };

        service = new AdminDashboardService(
                upstreamClient,
                recruitmentRepository,
                interviewScheduleRepository,
                offerRepository,
                properties,
                mutableClock);
    }

    @Test
    void summary_aggregatesAllServicesAndCachesWithinTtl() {
        when(upstreamClient.fetchAuthUserStats()).thenReturn(new AuthUserStatsData(
                120L,
                Map.of("CANDIDATE", 100L, "HR", 12L, "STAFF", 5L, "MENTOR", 2L, "ADMIN", 1L),
                Map.of("ACTIVE", 118L, "LOCKED", 2L),
                2L,
                List.of()));
        when(upstreamClient.fetchJobAdminStats(48)).thenReturn(new JobAdminStatsData(
                15L, 14L, 1L,
                40L, 3L, 5L, 25L, 2L, 4L, 1L, 2L, 48));
        when(upstreamClient.fetchAiStats(24)).thenReturn(new AiStatsData(
                24, "gemini", true, 50L, 48L, 2L, 0L, 2L, 4.0));
        when(recruitmentRepository.countGroupByStatus()).thenReturn(List.of(
                new Object[] { RecruitmentStatus.SUBMITTED, 10L },
                new Object[] { RecruitmentStatus.INTERVIEW, 4L },
                new Object[] { RecruitmentStatus.HIRED, 3L }));
        when(interviewScheduleRepository.countGroupByStatus()).thenReturn(List.of(
                new Object[] { InterviewScheduleStatus.SCHEDULED, 3L },
                new Object[] { InterviewScheduleStatus.DONE, 5L }));
        when(offerRepository.countGroupByStatus()).thenReturn(List.of(
                new Object[] { OfferStatus.SENT, 2L },
                new Object[] { OfferStatus.ACCEPTED, 3L }));

        AdminDashboardSummaryResponse first = service.getSummary();
        assertFalse(first.cached());
        assertFalse(first.degraded());
        assertEquals(120L, first.users().total());
        assertEquals(100L, first.users().byRole().get("CANDIDATE"));
        assertEquals(15L, first.companies().total());
        assertEquals(5L, first.jobs().pending());
        assertEquals(25L, first.jobs().approved());
        assertEquals(4L, first.jobs().closed());
        assertEquals(17L, first.recruitment().applicationsTotal());
        assertEquals(8L, first.recruitment().interviewsTotal());
        assertEquals(5L, first.recruitment().offersTotal());
        assertEquals(3L, first.recruitment().hiredTotal());
        assertEquals(50L, first.ai().totalRequests());

        // Second call within 45s TTL -> hits cache, does not call upstream again
        currentEpochSeconds.addAndGet(20L);
        AdminDashboardSummaryResponse second = service.getSummary();
        assertTrue(second.cached());
        assertEquals(120L, second.users().total());
        verify(upstreamClient, times(1)).fetchAuthUserStats();
        verify(upstreamClient, times(1)).fetchJobAdminStats(48);
        verify(upstreamClient, times(1)).fetchAiStats(24);
        verify(recruitmentRepository, times(1)).countGroupByStatus();

        // Advance past 45s TTL -> refreshes
        currentEpochSeconds.addAndGet(30L);
        AdminDashboardSummaryResponse third = service.getSummary();
        assertFalse(third.cached());
        verify(upstreamClient, times(2)).fetchAuthUserStats();
    }

    @Test
    void summary_marksFailedUpstreamBlockDegradedWithoutBreakingOtherBlocks() {
        when(upstreamClient.fetchAuthUserStats()).thenThrow(new ResourceAccessException("Connection refused"));
        when(upstreamClient.fetchJobAdminStats(48)).thenReturn(new JobAdminStatsData(
                10L, 10L, 0L,
                20L, 1L, 3L, 12L, 1L, 3L, 0L, 0L, 48));
        when(upstreamClient.fetchAiStats(24)).thenAnswer(inv -> {
            Thread.sleep(700L); // exceeds 400ms timeout
            return new AiStatsData(24, "gemini", true, 10L, 10L, 0L, 0L, 0L, 0.0);
        });
        when(recruitmentRepository.countGroupByStatus()).thenReturn(List.<Object[]>of(
                new Object[] { RecruitmentStatus.SUBMITTED, 6L }));
        when(interviewScheduleRepository.countGroupByStatus()).thenReturn(List.of());
        when(offerRepository.countGroupByStatus()).thenReturn(List.of());

        AdminDashboardSummaryResponse summary = service.getSummary();
        assertTrue(summary.degraded());
        assertTrue(summary.users().degraded());
        assertNotNull(summary.users().errorMessage());
        assertTrue(summary.ai().degraded());
        assertFalse(summary.companies().degraded());
        assertEquals(10L, summary.companies().total());
        assertFalse(summary.jobs().degraded());
        assertEquals(12L, summary.jobs().approved());
        assertFalse(summary.recruitment().degraded());
        assertEquals(6L, summary.recruitment().applicationsTotal());
    }

    @Test
    void trends_switchesBetweenWeekAndMonthAndComputesConversionRates() {
        Recruitment recentHired = new Recruitment();
        recentHired.setId(UUID.randomUUID());
        recentHired.setStatus(RecruitmentStatus.HIRED);
        recentHired.setCreated_at(LocalDateTime.of(2026, 12, 13, 9, 0));

        Recruitment recentSubmitted = new Recruitment();
        recentSubmitted.setId(UUID.randomUUID());
        recentSubmitted.setStatus(RecruitmentStatus.SUBMITTED);
        recentSubmitted.setCreated_at(LocalDateTime.of(2026, 12, 14, 8, 0));

        Recruitment olderInterview = new Recruitment();
        olderInterview.setId(UUID.randomUUID());
        olderInterview.setStatus(RecruitmentStatus.INTERVIEW);
        olderInterview.setCreated_at(LocalDateTime.of(2026, 11, 25, 10, 0));

        when(recruitmentRepository.findAllCreatedSince(any())).thenReturn(
                List.of(olderInterview, recentHired, recentSubmitted));

        AdminDashboardTrendsResponse week = service.getTrends("week");
        assertEquals("week", week.range());
        assertEquals(7, week.points().size());
        assertEquals(2L, week.totalApplications());
        assertEquals(1L, week.hiredCount());
        assertEquals(50.0, week.hireConversionRate());

        AdminDashboardTrendsResponse month = service.getTrends("month");
        assertEquals("month", month.range());
        assertEquals(5, month.points().size());
        assertEquals(3L, month.totalApplications());
        assertEquals(2L, month.interviewStageCount());
        assertEquals(1L, month.hiredCount());
        assertEquals(33.33, month.hireConversionRate());

        assertThrows(ResponseStatusException.class, () -> service.getTrends("year"));
    }

    @Test
    void alerts_triggersThresholdAlertsAndHandlesUpstreamFailureGracefully() {
        when(upstreamClient.fetchJobAdminStats(48)).thenReturn(new JobAdminStatsData(
                5L, 5L, 0L,
                10L, 0L, 4L, 6L, 0L, 0L, 0L, 3L, 48));
        when(upstreamClient.fetchAiStats(24)).thenReturn(new AiStatsData(
                24, "openai", true, 20L, 14L, 6L, 0L, 6L, 30.0));
        when(upstreamClient.fetchAuthUserStats()).thenThrow(new ResourceAccessException("auth down"));
        when(recruitmentRepository.countStaleByStatuses(anyCollection(), any())).thenReturn(4L);
        when(offerRepository.countOverdueSentOffers(any())).thenReturn(2L);

        AdminDashboardAlertsResponse alerts = service.getAlerts();
        assertTrue(alerts.degraded());
        assertTrue(alerts.sources().get("auth").degraded());
        assertFalse(alerts.sources().get("job").degraded());
        assertFalse(alerts.sources().get("ai").degraded());
        assertFalse(alerts.sources().get("recruitment").degraded());

        assertEquals(4, alerts.items().size());
        assertTrue(alerts.items().stream().anyMatch(a -> "BACKLOG_JOBS".equals(a.type())));
        assertTrue(alerts.items().stream().anyMatch(a -> "BACKLOG_APPLICATIONS".equals(a.type())));
        assertTrue(alerts.items().stream().anyMatch(a -> "OVERDUE_OFFERS".equals(a.type())));
        assertTrue(alerts.items().stream().anyMatch(a -> "AI_HIGH_FALLBACK".equals(a.type())));
    }
}
