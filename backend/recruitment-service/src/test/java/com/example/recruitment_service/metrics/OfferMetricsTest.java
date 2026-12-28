package com.example.recruitment_service.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.example.recruitment_service.dto.DeclineOfferRequest;
import com.example.recruitment_service.dto.SendOfferRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.Offer;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.OfferService;

class OfferMetricsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-14T09:00:00Z");

    private SimpleMeterRegistry meterRegistry;
    private OfferRepository offerRepository;
    private EmploymentRecordRepository employmentRecordRepository;
    private RecruitmentRepository recruitmentRepository;
    private InterviewRoundRepository interviewRoundRepository;
    private RecruitmentStatusHistoryRepository historyRepository;
    private JobServiceClient jobServiceClient;
    private ApplicationEventPublisher eventPublisher;

    private OfferMetricsService offerMetricsService;
    private OfferService offerService;

    private List<Offer> inMemoryOffers;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger metricsLogger;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        offerRepository = mock(OfferRepository.class);
        employmentRecordRepository = mock(EmploymentRecordRepository.class);
        recruitmentRepository = mock(RecruitmentRepository.class);
        interviewRoundRepository = mock(InterviewRoundRepository.class);
        historyRepository = mock(RecruitmentStatusHistoryRepository.class);
        jobServiceClient = mock(JobServiceClient.class);
        eventPublisher = mock(ApplicationEventPublisher.class);

        inMemoryOffers = new ArrayList<>();
        when(offerRepository.save(any(Offer.class))).thenAnswer(inv -> {
            Offer offer = inv.getArgument(0);
            if (offer.getId() == null) {
                offer.setId(UUID.randomUUID());
                inMemoryOffers.add(offer);
            }
            return offer;
        });
        when(offerRepository.countByStatus(OfferStatus.SENT)).thenAnswer(inv ->
                inMemoryOffers.stream().filter(o -> o.getStatus() == OfferStatus.SENT).count());

        offerMetricsService = new OfferMetricsService(meterRegistry, offerRepository);
        offerService = new OfferService(
                offerRepository,
                employmentRecordRepository,
                recruitmentRepository,
                interviewRoundRepository,
                historyRepository,
                jobServiceClient,
                eventPublisher,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
        offerService.setOfferMetricsService(offerMetricsService);

        metricsLogger = (Logger) LoggerFactory.getLogger(OfferMetricsService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        metricsLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        if (metricsLogger != null && logAppender != null) {
            metricsLogger.detachAppender(logAppender);
        }
    }

    @Test
    void offerLifecycle_countersAndPendingGaugeMatchDatabaseAndLogsContainOnlyIds() {
        UUID companyId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(hrId, "HR", companyId, "hr@rikkeijobs.test");
        String sensitiveEmail = "secret-candidate@rikkeijobs.test";
        String sensitiveReason = "Lương 55 triệu chưa phù hợp";
        BigDecimal sensitiveSalary = new BigDecimal("55000000");

        MDC.put("traceId", "trace-rec03-112233");

        // Send 4 offers -> 4 SENT in DB
        List<Offer> sentOffers = new ArrayList<>();
        List<UserPrincipal> candidates = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            UUID appId = UUID.randomUUID();
            UUID candidateId = UUID.randomUUID();
            UUID jobId = UUID.randomUUID();
            UserPrincipal candidate = new UserPrincipal(candidateId, "CANDIDATE", null, sensitiveEmail);
            candidates.add(candidate);

            Recruitment rec = new Recruitment();
            rec.setId(appId);
            rec.setCompany_id(companyId);
            rec.setJob_id(jobId);
            rec.setUser_id(candidateId);
            rec.setCandidate_email(sensitiveEmail);
            rec.setStatus(RecruitmentStatus.INTERVIEW);

            InterviewRound passedRound = new InterviewRound();
            passedRound.setId(UUID.randomUUID());
            passedRound.setRecruitment(rec);
            passedRound.setRoundNo(1);
            passedRound.setResult(InterviewRoundResult.PASS);

            when(recruitmentRepository.findById(appId)).thenReturn(Optional.of(rec));
            when(recruitmentRepository.save(rec)).thenReturn(rec);
            when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(appId))
                    .thenReturn(List.of(passedRound));
            when(offerRepository.existsByRecruitment_Id(appId)).thenReturn(false);
            when(jobServiceClient.getJob(jobId, hrId.toString(), "HR", "Bearer token"))
                    .thenReturn(new JobServiceClient.JobDetails("APPROVED", FIXED_NOW.plus(30, ChronoUnit.DAYS), companyId, List.of("hr@rikkeijobs.test")));

            SendOfferRequest req = new SendOfferRequest(
                    "Backend Developer",
                    sensitiveSalary,
                    LocalDate.of(2027, 1, 15),
                    "Hà Nội",
                    FIXED_NOW.plus(7, ChronoUnit.DAYS),
                    null,
                    "Rikkeisoft");

            offerService.sendOffer(appId, req, hr, "Bearer token", hrId.toString(), "HR");
            Offer created = inMemoryOffers.get(inMemoryOffers.size() - 1);
            sentOffers.add(created);
            when(offerRepository.findByIdAndCandidateId(created.getId(), candidateId))
                    .thenReturn(Optional.of(created));
            when(offerRepository.findByIdAndCandidateIdForUpdate(created.getId(), candidateId))
                    .thenReturn(Optional.of(created));
        }

        // Offer 0: ACCEPTED
        when(employmentRecordRepository.existsByApplicationId(sentOffers.get(0).getRecruitment().getId()))
                .thenReturn(false);
        offerService.acceptOffer(sentOffers.get(0).getId(), candidates.get(0));

        // Offer 1: DECLINED (rejected)
        offerService.declineOffer(sentOffers.get(1).getId(), new DeclineOfferRequest(sensitiveReason), candidates.get(1));

        // Offer 2: EXPIRED
        when(offerRepository.findOverdueOffers(OfferStatus.SENT, FIXED_NOW))
                .thenReturn(List.of(sentOffers.get(2)));
        offerService.expireOverdueOffers();

        // Offer 3 remains SENT (pending)

        Counter sentCounter = meterRegistry.find(OfferMetricsService.METRIC_OFFER_TOTAL)
                .tag("status", OfferMetricsService.STATUS_SENT).counter();
        Counter acceptedCounter = meterRegistry.find(OfferMetricsService.METRIC_OFFER_TOTAL)
                .tag("status", OfferMetricsService.STATUS_ACCEPTED).counter();
        Counter rejectedCounter = meterRegistry.find(OfferMetricsService.METRIC_OFFER_TOTAL)
                .tag("status", OfferMetricsService.STATUS_REJECTED).counter();
        Counter expiredCounter = meterRegistry.find(OfferMetricsService.METRIC_OFFER_TOTAL)
                .tag("status", OfferMetricsService.STATUS_EXPIRED).counter();
        Gauge pendingGauge = meterRegistry.find(OfferMetricsService.METRIC_OFFER_PENDING_COUNT).gauge();

        assertNotNull(sentCounter);
        assertNotNull(acceptedCounter);
        assertNotNull(rejectedCounter);
        assertNotNull(expiredCounter);
        assertNotNull(pendingGauge);

        assertEquals(4.0, sentCounter.count());
        assertEquals(1.0, acceptedCounter.count());
        assertEquals(1.0, rejectedCounter.count());
        assertEquals(1.0, expiredCounter.count());
        assertEquals(1.0, pendingGauge.value());

        // AC: Tổng các trạng thái (pending + accepted + rejected + expired) khớp số offer trong DB (4)
        double totalAcrossStatuses = pendingGauge.value()
                + acceptedCounter.count()
                + rejectedCounter.count()
                + expiredCounter.count();
        assertEquals((double) inMemoryOffers.size(), totalAcrossStatuses);
        assertEquals(sentCounter.count(), totalAcrossStatuses);

        // Verify logs: 7 status transitions (4 sent + 1 accepted + 1 rejected + 1 expired), ID-only & no PII
        List<ILoggingEvent> infoLogs = logAppender.list.stream()
                .filter(e -> e.getLevel() == Level.INFO)
                .toList();
        assertEquals(7, infoLogs.size());
        for (ILoggingEvent event : infoLogs) {
            String msg = event.getFormattedMessage();
            assertTrue(msg.contains("offerId="), "Log must include offerId: " + msg);
            assertTrue(msg.contains("recruitmentId="), "Log must include recruitmentId: " + msg);
            assertTrue(msg.contains("traceId=trace-rec03-112233"), "Log must include traceId: " + msg);
            assertFalse(msg.contains(sensitiveEmail), "Log must not contain candidate email");
            assertFalse(msg.contains(sensitiveReason), "Log must not contain decline reason");
            assertFalse(msg.contains("55000000"), "Log must not contain salary");
        }
    }
}
