package com.example.jobservice.job.controller;

import com.example.jobservice.job.domain.JobViewRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InternalJobViewsControllerTest {

    @Test
    void rejectsUnauthorizedRequestWithoutTokenOrRole() {
        JobViewRepository repo = mock(JobViewRepository.class);
        InternalJobViewsController controller = new InternalJobViewsController(repo, "secret-token");

        var response = controller.getJobViewsStats(null, null, null, null, "wrong-token");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aggregatesViewsByJobAndCompanyWithValidInternalToken() {
        JobViewRepository repo = mock(JobViewRepository.class);
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        when(repo.aggregateJobViews(any(), any(), eq(companyId), eq(null)))
                .thenReturn(List.<Object[]>of(
                        new Object[]{jobId, "Java Backend", companyId, "Rikkeisoft", 10L}));

        InternalJobViewsController controller = new InternalJobViewsController(repo, "secret-token");
        var response = controller.getJobViewsStats(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 15),
                companyId,
                null,
                "secret-token");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data().totalViews()).isEqualTo(10L);
        assertThat(response.getBody().data().byJob()).hasSize(1);
        assertThat(response.getBody().data().byJob().get(0).views()).isEqualTo(10L);
        assertThat(response.getBody().data().byCompany()).hasSize(1);
        assertThat(response.getBody().data().byCompany().get(0).companyName()).isEqualTo("Rikkeisoft");
    }
}
