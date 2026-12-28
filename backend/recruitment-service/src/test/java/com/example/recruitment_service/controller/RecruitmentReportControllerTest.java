package com.example.recruitment_service.controller;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.ReportJobClient;
import com.example.recruitment_service.integration.ReportProfileClient;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.RecruitmentReportService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecruitmentReportControllerTest {

    @SuppressWarnings("unchecked")
    private EntityManager mockEntityManager(List<Object[]> applicationRows, List<Object[]> historyRows) {
        EntityManager em = mock(EntityManager.class);
        TypedQuery<Object[]> appQuery = mock(TypedQuery.class);
        TypedQuery<Object[]> histQuery = mock(TypedQuery.class);

        when(em.createQuery(anyString(), eq(Object[].class)))
                .thenReturn(appQuery, histQuery);

        when(appQuery.setParameter(anyString(), any())).thenReturn(appQuery);
        when(appQuery.getResultList()).thenReturn(applicationRows);

        when(histQuery.setParameter(anyString(), any())).thenReturn(histQuery);
        when(histQuery.getResultList()).thenReturn(historyRows);
        return em;
    }

    @Test
    void knownSeedDataProducesExactTotalsFunnelAnd3SheetExcel() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();
        UUID u4 = UUID.randomUUID();
        UUID u5 = UUID.randomUUID();
        LocalDateTime ts = LocalDateTime.of(2026, 12, 10, 10, 0);

        List<Object[]> apps = List.of(
                new Object[]{jobId, companyId, u1, ts},
                new Object[]{jobId, companyId, u2, ts},
                new Object[]{jobId, companyId, u3, ts},
                new Object[]{jobId, companyId, u4, ts},
                new Object[]{jobId, companyId, u5, ts});

        UUID r1 = UUID.randomUUID();
        UUID r2 = UUID.randomUUID();
        UUID r3 = UUID.randomUUID();
        List<Object[]> history = List.of(
                new Object[]{r1, RecruitmentStatus.INTERVIEW, ts, jobId, companyId, u1},
                new Object[]{r2, RecruitmentStatus.INTERVIEW, ts, jobId, companyId, u2},
                new Object[]{r3, RecruitmentStatus.INTERVIEW, ts, jobId, companyId, u3},
                new Object[]{r1, RecruitmentStatus.OFFER, ts, jobId, companyId, u1},
                new Object[]{r1, RecruitmentStatus.HIRED, ts, jobId, companyId, u1});

        EntityManager em = mockEntityManager(apps, history);
        ReportJobClient jobClient = mock(ReportJobClient.class);
        when(jobClient.getJobViewsStats(any(), any(), eq(companyId), eq(null)))
                .thenReturn(new ReportJobClient.JobViewsStats(
                        10L,
                        List.of(new ReportJobClient.JobViewEntry(jobId, "Java Backend", companyId, "Rikkeisoft", 10L)),
                        List.of(new ReportJobClient.CompanyViewEntry(companyId, "Rikkeisoft", 10L))));

        ReportProfileClient profileClient = mock(ReportProfileClient.class);
        when(profileClient.getCandidateCourses(any()))
                .thenReturn(new ReportProfileClient.CandidateCoursesInfo(Map.of(), List.of("JAVA-2026")));

        RecruitmentReportService service = new RecruitmentReportService(em, jobClient, profileClient);
        RecruitmentReportController controller = new RecruitmentReportController(service);

        UserPrincipal hr1 = new UserPrincipal(UUID.randomUUID(), "HR", companyId, "hr1@rikkei.vn");
        UUID companyB = UUID.randomUUID();

        // AC: hr1 passing companyB must still be scoped to hr1's own companyId
        var response = controller.getReport(
                hr1, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), companyB, null, "JAVA-2026");

        verify(jobClient).getJobViewsStats(any(), any(), eq(companyId), eq(null));
        var data = response.getBody().data();
        assertThat(data.totals().views()).isEqualTo(10L);
        assertThat(data.totals().applications()).isEqualTo(5L);
        assertThat(data.totals().interviews()).isEqualTo(3L);
        assertThat(data.totals().offers()).isEqualTo(1L);
        assertThat(data.totals().hires()).isEqualTo(1L);

        assertThat(data.funnel()).hasSize(5);
        assertThat(data.funnel().get(1).rate()).isEqualTo(50.0);
        assertThat(data.funnel().get(2).rate()).isEqualTo(60.0);
        assertThat(data.funnel().get(3).rate()).isEqualTo(33.3);
        assertThat(data.funnel().get(4).rate()).isEqualTo(100.0);
        assertThat(data.availableCompanies()).extracting("id").containsExactly(companyId.toString());
        assertThat(data.availableCourses()).isEmpty();

        // AC: Excel export opens cleanly with 3 sheets matching report data
        EntityManager em2 = mockEntityManager(apps, history);
        RecruitmentReportController exportController = new RecruitmentReportController(
                new RecruitmentReportService(em2, jobClient, profileClient));
        var exportResp = exportController.exportReport(
                hr1, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), companyB, null, null);
        byte[] xlsxBytes = exportResp.getBody();
        assertThat(xlsxBytes).isNotEmpty();

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(3);
            assertThat(wb.getSheetAt(0).getSheetName()).isEqualTo("Tổng quan");
            assertThat(wb.getSheetAt(1).getSheetName()).isEqualTo("Theo JD");
            assertThat(wb.getSheetAt(2).getSheetName()).isEqualTo("Theo doanh nghiệp");
            assertThat(wb.getSheetAt(0).getRow(1).getCell(1).getNumericCellValue()).isEqualTo(10.0);
            assertThat(wb.getSheetAt(1).getRow(1).getCell(0).getStringCellValue()).isEqualTo("Java Backend");
            assertThat(wb.getSheetAt(2).getRow(1).getCell(0).getStringCellValue()).isEqualTo("Rikkeisoft");
        }
    }

    @Test
    void emptyDateRangeReturnsZerosWithoutError() {
        EntityManager em = mockEntityManager(List.of(), List.of());
        ReportJobClient jobClient = mock(ReportJobClient.class);
        when(jobClient.getJobViewsStats(any(), any(), any(), any()))
                .thenReturn(ReportJobClient.JobViewsStats.empty());
        ReportProfileClient profileClient = mock(ReportProfileClient.class);
        when(profileClient.getCandidateCourses(any()))
                .thenReturn(ReportProfileClient.CandidateCoursesInfo.empty());

        RecruitmentReportController controller = new RecruitmentReportController(
                new RecruitmentReportService(em, jobClient, profileClient));
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "STAFF", null, "staff@rikkei.vn");

        var response = controller.getReport(
                staff, LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 31), null, null, null);
        var data = response.getBody().data();
        assertThat(data.totals().views()).isZero();
        assertThat(data.totals().applications()).isZero();
        assertThat(data.totals().interviews()).isZero();
        assertThat(data.totals().offers()).isZero();
        assertThat(data.totals().hires()).isZero();
        assertThat(data.byJob()).isEmpty();
        assertThat(data.byCompany()).isEmpty();
        assertThat(data.byDay()).isEmpty();
    }

    @Test
    void hrReportExcludesRestrictedPrivateJobsAndBlocksExplicitRestrictedJobId() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID hrOwnerId = UUID.randomUUID();
        UUID hrOtherId = UUID.randomUUID();
        UUID publicJobId = UUID.randomUUID();
        UUID privateJobId = UUID.randomUUID();
        UUID publicCandidateId = UUID.randomUUID();
        UUID privateCandidateId = UUID.randomUUID();
        UUID recPublic = UUID.randomUUID();
        UUID recPrivate = UUID.randomUUID();
        LocalDateTime ts = LocalDateTime.of(2026, 12, 10, 10, 0);

        List<Object[]> apps = List.of(
                new Object[]{publicJobId, companyId, publicCandidateId, ts},
                new Object[]{privateJobId, companyId, privateCandidateId, ts});
        List<Object[]> history = List.of(
                new Object[]{recPublic, RecruitmentStatus.INTERVIEW, ts, publicJobId, companyId, publicCandidateId},
                new Object[]{recPrivate, RecruitmentStatus.INTERVIEW, ts, privateJobId, companyId, privateCandidateId},
                new Object[]{recPrivate, RecruitmentStatus.OFFER, ts, privateJobId, companyId, privateCandidateId},
                new Object[]{recPrivate, RecruitmentStatus.HIRED, ts, privateJobId, companyId, privateCandidateId});

        JobServiceClient jobServiceClient = mock(JobServiceClient.class);
        when(jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrOtherId))
                .thenReturn(Set.of(privateJobId));
        when(jobServiceClient.getJobInternal(privateJobId))
                .thenReturn(new JobServiceClient.JobDetails(
                        "APPROVED", null, companyId, List.of(), "Rikkeisoft", "Secret Private JD",
                        "INTERNSHIP", "PRIVATE", hrOwnerId));

        ReportJobClient reportJobClient = mock(ReportJobClient.class);
        when(reportJobClient.getJobViewsStats(any(), any(), eq(companyId), eq(null)))
                .thenReturn(new ReportJobClient.JobViewsStats(
                        109L,
                        List.of(
                                new ReportJobClient.JobViewEntry(publicJobId, "Public JD", companyId, "Rikkeisoft", 10L),
                                new ReportJobClient.JobViewEntry(privateJobId, "Secret Private JD", companyId, "Rikkeisoft", 99L)),
                        List.of(new ReportJobClient.CompanyViewEntry(companyId, "Rikkeisoft", 109L)),
                        List.of(new ReportJobClient.DailyViewEntry("2026-12-10", 109L)),
                        List.of(new ReportJobClient.OptionEntry(companyId.toString(), "Rikkeisoft")),
                        List.of(
                                new ReportJobClient.OptionEntry(publicJobId.toString(), "Public JD"),
                                new ReportJobClient.OptionEntry(privateJobId.toString(), "Secret Private JD")),
                        null));

        ReportProfileClient profileClient = mock(ReportProfileClient.class);
        when(profileClient.getCandidateCourses(any()))
                .thenReturn(ReportProfileClient.CandidateCoursesInfo.empty());

        EntityManager em = mockEntityManager(apps, history);
        RecruitmentReportService service = new RecruitmentReportService(em, reportJobClient, profileClient);
        service.setJobServiceClient(jobServiceClient);
        RecruitmentReportController controller = new RecruitmentReportController(service);

        UserPrincipal otherHr = new UserPrincipal(hrOtherId, "HR", companyId, "hr2@rikkei.vn");
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 15);

        var response = controller.getReport(otherHr, from, to, companyId, null, null);
        var data = response.getBody().data();
        assertThat(data.totals().views()).isEqualTo(10L);
        assertThat(data.totals().applications()).isEqualTo(1L);
        assertThat(data.totals().interviews()).isEqualTo(1L);
        assertThat(data.totals().offers()).isZero();
        assertThat(data.totals().hires()).isZero();
        assertThat(data.byJob()).extracting("jobId").containsExactly(publicJobId);
        assertThat(data.availableJobs()).extracting("id").containsExactly(publicJobId.toString());
        assertThat(data.byDay()).allSatisfy(day -> assertThat(day.views()).isZero());
        verify(profileClient).getCandidateCourses(List.of(publicCandidateId));

        EntityManager emExport = mockEntityManager(apps, history);
        RecruitmentReportService exportService = new RecruitmentReportService(emExport, reportJobClient, profileClient);
        exportService.setJobServiceClient(jobServiceClient);
        RecruitmentReportController exportController = new RecruitmentReportController(exportService);
        byte[] xlsx = exportController.exportReport(otherHr, from, to, companyId, null, null).getBody();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(wb.getSheetAt(1).getPhysicalNumberOfRows()).isEqualTo(2);
            assertThat(wb.getSheetAt(1).getRow(1).getCell(0).getStringCellValue()).isEqualTo("Public JD");
        }

        assertThatThrownBy(() -> controller.getReport(otherHr, from, to, companyId, privateJobId, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getMessage()).isEqualTo(JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE);
                });

        assertThatThrownBy(() -> exportController.exportReport(otherHr, from, to, companyId, privateJobId, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getMessage()).isEqualTo(JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE);
                });
    }

    @Test
    void getReport_runsHttpCallsOutsideDbTransactionAndQueriesInsideReadOnlyTx() throws Exception {
        for (Method method : RecruitmentReportService.class.getDeclaredMethods()) {
            if ("getReport".equals(method.getName()) || "exportReportExcel".equals(method.getName())) {
                assertThat(method.isAnnotationPresent(Transactional.class))
                        .as("Method %s must not hold @Transactional across HTTP calls", method)
                        .isFalse();
            }
        }

        UUID companyId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        AtomicBoolean restrictedCallInTx = new AtomicBoolean(true);
        AtomicBoolean viewsCallInTx = new AtomicBoolean(true);
        AtomicBoolean profileCallInTx = new AtomicBoolean(true);
        AtomicBoolean queryInReadOnlyTx = new AtomicBoolean(false);

        PlatformTransactionManager txManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
                TransactionSynchronizationManager.setCurrentTransactionReadOnly(definition.isReadOnly());
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }

            @Override
            protected void doCleanupAfterCompletion(Object transaction) {
                TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
            }
        };

        JobServiceClient jobServiceClient = mock(JobServiceClient.class);
        when(jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrId)).thenAnswer(inv -> {
            restrictedCallInTx.set(TransactionSynchronizationManager.isActualTransactionActive());
            return Set.of();
        });

        ReportJobClient reportJobClient = mock(ReportJobClient.class);
        when(reportJobClient.getJobViewsStats(any(), any(), eq(companyId), eq(null))).thenAnswer(inv -> {
            viewsCallInTx.set(TransactionSynchronizationManager.isActualTransactionActive());
            return ReportJobClient.JobViewsStats.empty();
        });

        ReportProfileClient profileClient = mock(ReportProfileClient.class);
        when(profileClient.getCandidateCourses(any())).thenAnswer(inv -> {
            profileCallInTx.set(TransactionSynchronizationManager.isActualTransactionActive());
            return ReportProfileClient.CandidateCoursesInfo.empty();
        });

        EntityManager em = mockEntityManager(List.of(), List.of());
        when(em.createQuery(anyString(), eq(Object[].class))).thenAnswer(inv -> {
            queryInReadOnlyTx.set(TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isCurrentTransactionReadOnly());
            @SuppressWarnings("unchecked")
            TypedQuery<Object[]> q = mock(TypedQuery.class);
            when(q.setParameter(anyString(), any())).thenReturn(q);
            when(q.getResultList()).thenReturn(List.of());
            return q;
        });

        RecruitmentReportService service = new RecruitmentReportService(em, reportJobClient, profileClient);
        service.setJobServiceClient(jobServiceClient);
        service.setTransactionManager(txManager);

        service.getReport(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15),
                companyId, null, null, true, false, hrId);

        assertThat(restrictedCallInTx.get()).isFalse();
        assertThat(viewsCallInTx.get()).isFalse();
        assertThat(profileCallInTx.get()).isFalse();
        assertThat(queryInReadOnlyTx.get()).isTrue();
    }

    @Test
    void hrReportWithCrossCompanyPrivateJobIdReturnsEmptyReportWithoutOwnershipLeak() {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        UUID hrOwnerAId = UUID.randomUUID();
        UUID hrSiblingAId = UUID.randomUUID();
        UUID hrCompanyBId = UUID.randomUUID();
        UUID privateJobA = UUID.randomUUID();
        UUID publicJobA = UUID.randomUUID();

        JobServiceClient jobServiceClient = mock(JobServiceClient.class);
        when(jobServiceClient.getJobInternal(privateJobA))
                .thenReturn(new JobServiceClient.JobDetails(
                        "APPROVED", null, companyA, List.of(), "Company A", "Secret A",
                        "INTERNSHIP", "PRIVATE", hrOwnerAId));
        when(jobServiceClient.getJobInternal(publicJobA))
                .thenReturn(new JobServiceClient.JobDetails(
                        "APPROVED", null, companyA, List.of(), "Company A", "Public A",
                        "INTERNSHIP", "PUBLIC", hrOwnerAId));

        ReportJobClient reportJobClient = mock(ReportJobClient.class);
        when(reportJobClient.getJobViewsStats(any(), any(), any(), any()))
                .thenReturn(ReportJobClient.JobViewsStats.empty());
        ReportProfileClient profileClient = mock(ReportProfileClient.class);
        when(profileClient.getCandidateCourses(any()))
                .thenReturn(ReportProfileClient.CandidateCoursesInfo.empty());

        EntityManager emOwner = mockEntityManager(List.of(), List.of());
        RecruitmentReportService ownerService = new RecruitmentReportService(emOwner, reportJobClient, profileClient);
        ownerService.setJobServiceClient(jobServiceClient);
        RecruitmentReportController controller = new RecruitmentReportController(ownerService);

        UserPrincipal hrCompanyB = new UserPrincipal(hrCompanyBId, "HR", companyB, "hrb@companyb.vn");
        UserPrincipal hrSiblingA = new UserPrincipal(hrSiblingAId, "HR", companyA, "hr2@companya.vn");
        UserPrincipal hrOwnerA = new UserPrincipal(hrOwnerAId, "HR", companyA, "hr1@companya.vn");
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 15);

        // Cross-company HR requesting Company A's PRIVATE JD gets consistent empty 200 (no same-company error leak)
        var privateCrossResp = controller.getReport(hrCompanyB, from, to, companyB, privateJobA, null);
        assertThat(privateCrossResp.getBody().data().totals().views()).isZero();
        assertThat(privateCrossResp.getBody().data().totals().applications()).isZero();
        assertThat(privateCrossResp.getBody().data().byJob()).isEmpty();
        assertThat(privateCrossResp.getBody().data().byCompany()).isEmpty();
        assertThat(privateCrossResp.getBody().data().byDay()).isEmpty();

        var publicCrossResp = controller.getReport(hrCompanyB, from, to, companyB, publicJobA, null);
        assertThat(publicCrossResp.getBody().data()).isEqualTo(privateCrossResp.getBody().data());

        // Same-company sibling HR is still blocked with 403 PRIVATE_JD_OTHER_HR_MESSAGE
        assertThatThrownBy(() -> controller.getReport(hrSiblingA, from, to, companyA, privateJobA, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getMessage()).isEqualTo(JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE);
                });

        // Owner HR-A still succeeds
        var ownerResp = controller.getReport(hrOwnerA, from, to, companyA, privateJobA, null);
        assertThat(ownerResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownerResp.getBody().data().totals().applications()).isZero();
    }
}
