package com.example.recruitment_service.controller;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.ReportJobClient;
import com.example.recruitment_service.integration.ReportProfileClient;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.RecruitmentReportService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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
}
