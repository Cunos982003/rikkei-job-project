package com.example.jobservice.job.metrics;

import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JobLifecycleMetricsTest {

    @AfterEach
    void cleanupTxSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void approveAndRejectIncrementTransitionCounterWithExpectedTags() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JobRepository jobRepository = mock(JobRepository.class);
        JobLifecycleMetrics metrics = new JobLifecycleMetrics(registry, jobRepository);

        metrics.recordTransition(JobStatus.PENDING, JobStatus.APPROVED);
        metrics.recordTransition(JobStatus.PENDING, JobStatus.REJECTED);

        assertThat(registry.get("jd_status_transition_total")
                .tag("from", "PENDING")
                .tag("to", "APPROVED")
                .counter()
                .count()).isEqualTo(1.0);

        assertThat(registry.get("jd_status_transition_total")
                .tag("from", "PENDING")
                .tag("to", "REJECTED")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void pendingGaugeTracksSubmitAndApproveTransitions() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JobRepository jobRepository = mock(JobRepository.class);
        AtomicLong pendingCount = new AtomicLong(0);
        when(jobRepository.countByStatus(JobStatus.PENDING)).thenAnswer(inv -> pendingCount.get());

        JobLifecycleMetrics metrics = new JobLifecycleMetrics(registry, jobRepository);
        assertThat(registry.get("jd_pending_count").gauge().value()).isEqualTo(0.0);

        pendingCount.set(1);
        metrics.recordTransition(JobStatus.DRAFT, JobStatus.PENDING);
        assertThat(registry.get("jd_pending_count").gauge().value()).isEqualTo(1.0);

        pendingCount.set(0);
        metrics.recordTransition(JobStatus.PENDING, JobStatus.APPROVED);
        assertThat(registry.get("jd_pending_count").gauge().value()).isEqualTo(0.0);
    }

    @Test
    void metricErrorsNeverPropagateOutward() {
        JobRepository failingRepo = mock(JobRepository.class);
        when(failingRepo.countByStatus(JobStatus.PENDING)).thenThrow(new RuntimeException("DB down"));

        SimpleMeterRegistry simpleRegistry = new SimpleMeterRegistry();
        JobLifecycleMetrics metricsWithFailingRepo = new JobLifecycleMetrics(simpleRegistry, failingRepo);

        assertThatCode(() -> {
            double val = simpleRegistry.get("jd_pending_count").gauge().value();
            assertThat(val).isNaN();
        }).doesNotThrowAnyException();

        MeterRegistry failingRegistry = mock(MeterRegistry.class);
        JobLifecycleMetrics metricsWithFailingRegistry = new JobLifecycleMetrics(failingRegistry, failingRepo);
        assertThatCode(() -> metricsWithFailingRegistry.recordTransition(JobStatus.PENDING, JobStatus.APPROVED))
                .doesNotThrowAnyException();
    }

    @Test
    void rollbackDoesNotIncrementCounterWhileCommitDoes() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JobRepository jobRepository = mock(JobRepository.class);
        JobLifecycleMetrics metrics = new JobLifecycleMetrics(registry, jobRepository);

        // Simulate rollback
        TransactionSynchronizationManager.initSynchronization();
        metrics.recordTransition(JobStatus.PENDING, JobStatus.APPROVED);
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        TransactionSynchronizationManager.clearSynchronization();

        assertThat(registry.find("jd_status_transition_total").counter()).isNull();

        // Simulate commit
        TransactionSynchronizationManager.initSynchronization();
        metrics.recordTransition(JobStatus.PENDING, JobStatus.APPROVED);
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        TransactionSynchronizationManager.clearSynchronization();

        assertThat(registry.get("jd_status_transition_total")
                .tag("from", "PENDING")
                .tag("to", "APPROVED")
                .counter()
                .count()).isEqualTo(1.0);
    }
}

