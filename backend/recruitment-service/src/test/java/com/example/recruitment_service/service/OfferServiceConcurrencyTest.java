package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.Offer;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class OfferServiceConcurrencyTest {

    @Autowired private OfferService offerService;
    @Autowired private OfferRepository offerRepository;
    @Autowired private RecruitmentRepository recruitmentRepository;
    @Autowired private RecruitmentStatusHistoryRepository historyRepository;
    @Autowired private EmploymentRecordRepository employmentRecordRepository;
    @Autowired private InternshipPlacementRepository placementRepository;

    @MockitoBean private JobServiceClient jobServiceClient;
    @MockitoBean private NotificationClient notificationClient;
    @MockitoBean private AuthHrClient authHrClient;

    @BeforeEach
    void setUp() {
        employmentRecordRepository.deleteAll();
        offerRepository.deleteAll();
        historyRepository.deleteAll();
        placementRepository.deleteAll();
        recruitmentRepository.deleteAll();
    }

    @Test
    void concurrentAcceptOffer_allowsAtMostOneInternshipOfferAndRejectsSecondWith409() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID company1Id = UUID.randomUUID();
        UUID company2Id = UUID.randomUUID();
        UUID job1Id = UUID.randomUUID();
        UUID job2Id = UUID.randomUUID();

        Recruitment rec1 = createOfferRecruitment(candidateId, company1Id, job1Id);
        Recruitment rec2 = createOfferRecruitment(candidateId, company2Id, job2Id);
        Offer offer1 = createSentOffer(rec1, "Company 1");
        Offer offer2 = createSentOffer(rec2, "Company 2");

        JobDetails intern1 = new JobDetails("APPROVED", Instant.now().plus(10, ChronoUnit.DAYS), company1Id, List.of(), "Company 1", "Backend Intern 1", "INTERNSHIP");
        JobDetails intern2 = new JobDetails("APPROVED", Instant.now().plus(10, ChronoUnit.DAYS), company2Id, List.of(), "Company 2", "Backend Intern 2", "INTERNSHIP");

        when(jobServiceClient.getJobInternal(job1Id)).thenReturn(intern1);
        when(jobServiceClient.getJobInternal(job2Id)).thenReturn(intern2);
        when(jobServiceClient.getJob(eq(job1Id), any(), any())).thenReturn(intern1);
        when(jobServiceClient.getJob(eq(job2Id), any(), any())).thenReturn(intern2);

        UserPrincipal candidate = new UserPrincipal(candidateId, "CANDIDATE", null, "cand@rikkei.test");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Throwable>> tasks = List.of(
                    () -> {
                        ready.countDown();
                        assertTrue(start.await(5, TimeUnit.SECONDS));
                        try {
                            offerService.acceptOffer(offer1.getId(), candidate);
                            return null;
                        } catch (Throwable t) {
                            return t;
                        }
                    },
                    () -> {
                        ready.countDown();
                        assertTrue(start.await(5, TimeUnit.SECONDS));
                        try {
                            offerService.acceptOffer(offer2.getId(), candidate);
                            return null;
                        } catch (Throwable t) {
                            return t;
                        }
                    }
            );
            List<Future<Throwable>> futures = new ArrayList<>();
            for (Callable<Throwable> t : tasks) {
                futures.add(pool.submit(t));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> f : futures) {
                Throwable err = f.get(15, TimeUnit.SECONDS);
                if (err != null) {
                    errors.add(err);
                }
            }

            assertThat(errors).hasSize(1);
            assertThat(errors.get(0)).isInstanceOf(ApiException.class);
            ApiException api = (ApiException) errors.get(0);
            assertThat(api.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(api.getCode()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");

            long hiredCount = recruitmentRepository.findForUserAndStatus(candidateId, RecruitmentStatus.HIRED).size();
            assertThat(hiredCount).isEqualTo(1L);
            assertThat(employmentRecordRepository.findByUserIdOrderByStartDateDescCreatedAtDesc(candidateId)).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private Recruitment createOfferRecruitment(UUID candidateId, UUID companyId, UUID jobId) {
        Recruitment rec = new Recruitment();
        rec.setUser_id(candidateId);
        rec.setCompany_id(companyId);
        rec.setJob_id(jobId);
        rec.setCandidate_email("cand@rikkei.test");
        rec.setStatus(RecruitmentStatus.OFFER);
        return recruitmentRepository.saveAndFlush(rec);
    }

    private Offer createSentOffer(Recruitment rec, String companyName) {
        Offer offer = new Offer();
        offer.setRecruitment(rec);
        offer.setCompanyName(companyName);
        offer.setPosition("Intern");
        offer.setSalary(new BigDecimal("4000000"));
        offer.setStartDate(LocalDate.now().plusDays(14));
        offer.setWorkLocation("Hà Nội");
        offer.setResponseDeadline(Instant.now().plus(3, ChronoUnit.DAYS));
        offer.setStatus(OfferStatus.SENT);
        return offerRepository.saveAndFlush(offer);
    }
}
