package com.example.jobservice.job.metrics;

import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Micrometer metrics for Job Description (JD) lifecycle transitions and pending backlog.
 */
@Component
public class JobLifecycleMetrics {

    private static final Logger log = LoggerFactory.getLogger(JobLifecycleMetrics.class);
    private static final long CACHE_TTL_NANOS = 5_000_000_000L;

    private final MeterRegistry registry;
    private final JobRepository jobRepository;

    private volatile double cachedPendingCount = Double.NaN;
    private volatile long lastCacheUpdateNanos = Long.MIN_VALUE;

    @Autowired
    public JobLifecycleMetrics(ObjectProvider<MeterRegistry> registryProvider, JobRepository jobRepository) {
        this(registryProvider != null ? registryProvider.getIfAvailable() : null, jobRepository);
    }

    public JobLifecycleMetrics(MeterRegistry registry, JobRepository jobRepository) {
        this.registry = registry;
        this.jobRepository = jobRepository;
        if (this.registry != null) {
            Gauge.builder("jd_pending_count", this, JobLifecycleMetrics::getPendingCount)
                    .description("Số lượng JD đang ở trạng thái PENDING")
                    .register(this.registry);
        }
    }

    /**
     * Records a single JD status transition after transaction commit (or immediately if no transaction is active).
     */
    public void recordTransition(JobStatus from, JobStatus to) {
        recordTransition(from, to, 1);
    }

    /**
     * Records {@code count} JD status transitions after transaction commit (or immediately if no transaction is active).
     */
    public void recordTransition(JobStatus from, JobStatus to, int count) {
        if (from == null || to == null || from == to || count <= 0 || registry == null) {
            return;
        }
        try {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        incrementCounter(from, to, count);
                    }
                });
            } else {
                incrementCounter(from, to, count);
            }
        } catch (Exception ex) {
            log.warn("Không thể đăng ký ghi nhận metric chuyển trạng thái JD {} -> {}: {}", from, to, ex.getMessage());
        }
    }

    private void incrementCounter(JobStatus from, JobStatus to, int count) {
        try {
            Counter.builder("jd_status_transition_total")
                    .description("Số lần JD chuyển trạng thái")
                    .tag("from", from.name())
                    .tag("to", to.name())
                    .register(registry)
                    .increment(count);
            invalidatePendingCache();
        } catch (Exception ex) {
            log.warn("Lỗi khi tăng counter jd_status_transition_total ({} -> {}): {}", from, to, ex.getMessage());
        }
    }

    private void invalidatePendingCache() {
        lastCacheUpdateNanos = Long.MIN_VALUE;
    }

    double getPendingCount() {
        if (jobRepository == null) {
            return Double.NaN;
        }
        long now = System.nanoTime();
        long last = lastCacheUpdateNanos;
        if (last != Long.MIN_VALUE && (now - last) < CACHE_TTL_NANOS) {
            return cachedPendingCount;
        }
        synchronized (this) {
            now = System.nanoTime();
            if (lastCacheUpdateNanos != Long.MIN_VALUE && (now - lastCacheUpdateNanos) < CACHE_TTL_NANOS) {
                return cachedPendingCount;
            }
            try {
                double count = (double) jobRepository.countByStatus(JobStatus.PENDING);
                cachedPendingCount = count;
                lastCacheUpdateNanos = now;
                return count;
            } catch (Exception ex) {
                log.warn("Lỗi khi đọc số lượng JD PENDING cho gauge jd_pending_count: {}", ex.getMessage());
                return Double.NaN;
            }
        }
    }
}

