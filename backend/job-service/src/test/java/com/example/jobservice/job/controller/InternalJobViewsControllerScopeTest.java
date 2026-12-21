package com.example.jobservice.job.controller;

import com.example.jobservice.job.domain.JobViewRepository;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class InternalJobViewsControllerScopeTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(UserPrincipal principal) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "jwt", principal.getAuthorities()));
    }

    @Test
    @DisplayName("JOB-06a: HR gọi job-views/stats bị ép companyId theo principal.getCompanyId(), bỏ qua tham số client")
    void hrCaller_isForcedToOwnCompanyId() {
        JobViewRepository repo = mock(JobViewRepository.class);
        UUID hrCompanyId = UUID.randomUUID();
        UUID otherCompanyId = UUID.randomUUID();
        UUID hrJobId = UUID.randomUUID();

        when(repo.aggregateJobViews(any(), any(), eq(hrCompanyId), eq(null)))
                .thenReturn(List.<Object[]>of(new Object[]{hrJobId, "HR Job", hrCompanyId, "HR Co", 7L}));
        when(repo.aggregateHourlyJobViews(any(), any(), eq(hrCompanyId), eq(null))).thenReturn(List.of());
        when(repo.findCompanyOptions()).thenReturn(List.of(
                new Object[]{hrCompanyId, "HR Co"},
                new Object[]{otherCompanyId, "Other Co"}));
        when(repo.findJobOptions(eq(hrCompanyId))).thenReturn(List.<Object[]>of(
                new Object[]{hrJobId, "HR Job"}));

        authenticate(UserPrincipal.of(UUID.randomUUID(), "hr@co.local", "HR", "ROLE_HR", hrCompanyId));

        InternalJobViewsController controller = new InternalJobViewsController(repo, "internal-secret");
        // HR cố tình truyền companyId của công ty khác
        var response = controller.getJobViewsStats(null, null, otherCompanyId, null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data().totalViews()).isEqualTo(7L);
        assertThat(response.getBody().data().availableCompanies())
                .extracting(InternalJobViewsController.OptionItem::id)
                .containsExactly(hrCompanyId.toString());

        verify(repo).aggregateJobViews(any(), any(), eq(hrCompanyId), eq(null));
        verify(repo).aggregateHourlyJobViews(any(), any(), eq(hrCompanyId), eq(null));
        verify(repo).findJobOptions(eq(hrCompanyId));
        verify(repo, never()).aggregateJobViews(any(), any(), eq(otherCompanyId), any());
    }

    @Test
    @DisplayName("JOB-06a: HR thiếu companyId nhận 403 Forbidden")
    void hrCaller_withoutCompanyId_returns403() {
        JobViewRepository repo = mock(JobViewRepository.class);
        authenticate(UserPrincipal.of(UUID.randomUUID(), "hr.nocomp@co.local", "HR", "HR", null));

        InternalJobViewsController controller = new InternalJobViewsController(repo, "internal-secret");
        var response = controller.getJobViewsStats(null, null, UUID.randomUUID(), null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(repo);
    }

    @Test
    @DisplayName("JOB-06a: STAFF/ADMIN hoặc token nội bộ không bị ép companyId")
    void staffAndInternalToken_notRestrictedByCompanyId() {
        JobViewRepository repo = mock(JobViewRepository.class);
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();

        when(repo.aggregateJobViews(any(), any(), eq(null), eq(null))).thenReturn(List.of());
        when(repo.aggregateHourlyJobViews(any(), any(), eq(null), eq(null))).thenReturn(List.of());
        when(repo.findCompanyOptions()).thenReturn(List.of(
                new Object[]{companyA, "Company A"},
                new Object[]{companyB, "Company B"}));
        when(repo.findJobOptions(eq(null))).thenReturn(List.of());

        authenticate(UserPrincipal.of(UUID.randomUUID(), "staff@co.local", "Staff", "ROLE_STAFF", null));

        InternalJobViewsController controller = new InternalJobViewsController(repo, "internal-secret");
        var staffRes = controller.getJobViewsStats(null, null, null, null, null);
        assertThat(staffRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(staffRes.getBody().data().availableCompanies()).hasSize(2);

        // Token nội bộ có thể truyền bất kỳ companyId nào kể cả khi không có principal
        SecurityContextHolder.clearContext();
        when(repo.aggregateJobViews(any(), any(), eq(companyB), eq(null))).thenReturn(List.of());
        when(repo.aggregateHourlyJobViews(any(), any(), eq(companyB), eq(null))).thenReturn(List.of());
        when(repo.findJobOptions(eq(companyB))).thenReturn(List.of());

        var tokenRes = controller.getJobViewsStats(null, null, companyB, null, "internal-secret");
        assertThat(tokenRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(repo).aggregateJobViews(any(), any(), eq(companyB), eq(null));
    }
}

