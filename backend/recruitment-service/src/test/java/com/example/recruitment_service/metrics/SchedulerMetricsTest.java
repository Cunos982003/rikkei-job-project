package com.example.recruitment_service.metrics;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.recruitment_service.scheduler.InterviewReminderScheduler;
import com.example.recruitment_service.service.InterviewScheduleService;
import com.example.recruitment_service.service.OfferExpirationScheduler;
import com.example.recruitment_service.service.OfferService;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SchedulerMetricsTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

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
            return current;
        }
    }

    @Test
    void successfulRunUpdatesProcessedTimerLastSuccessAndLogs() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T00:00:00Z"));
        SchedulerMetrics metrics = new SchedulerMetrics(registry, clock);

        clock.advanceSeconds(10);
        Logger logger = (Logger) LoggerFactory.getLogger(SchedulerMetrics.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            metrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_REMINDER, "0 */15 * * * *", () -> 4);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(registry.get("scheduler_processed_total")
                .tag("scheduler", "INTERVIEW_REMINDER").counter().count()).isEqualTo(4.0);
        assertThat(registry.get("scheduler_run_duration_seconds")
                .tag("scheduler", "INTERVIEW_REMINDER")
                .tag("result", "success").timer().count()).isEqualTo(1L);
        assertThat(registry.get("scheduler_last_success_timestamp_seconds")
                .tag("scheduler", "INTERVIEW_REMINDER").gauge().value())
                .isEqualTo((double) Instant.parse("2026-12-14T00:00:10Z").getEpochSecond());
        assertThat(registry.get("scheduler_expected_interval_seconds")
                .tag("scheduler", "INTERVIEW_REMINDER").gauge().value()).isEqualTo(900.0);

        assertThat(appender.list).anyMatch(e -> e.getFormattedMessage().contains("bắt đầu run") && e.getFormattedMessage().contains("traceId="));
        assertThat(appender.list).anyMatch(e -> e.getFormattedMessage().contains("processed=4") && e.getFormattedMessage().contains("traceId="));
        assertOnlyEnumTags(registry);
    }

    @Test
    void exceptionInWorkIncrementsErrorsDoesNotUpdateLastSuccessAndDoesNotPropagate() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T00:00:00Z"));
        SchedulerMetrics metrics = new SchedulerMetrics(registry, clock);
        double initialLastSuccess = registry.get("scheduler_last_success_timestamp_seconds")
                .tag("scheduler", "OFFER_EXPIRATION").gauge().value();

        clock.advanceSeconds(120);
        assertThatCode(() -> metrics.runGuarded(
                SchedulerMetrics.SchedulerName.OFFER_EXPIRATION,
                "0 0 * * * *",
                () -> {
                    throw new RuntimeException("DB error for secret.person@example.com");
                })).doesNotThrowAnyException();

        assertThat(registry.get("scheduler_errors_total")
                .tag("scheduler", "OFFER_EXPIRATION").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("scheduler_run_duration_seconds")
                .tag("scheduler", "OFFER_EXPIRATION")
                .tag("result", "failure").timer().count()).isEqualTo(1L);
        assertThat(registry.get("scheduler_last_success_timestamp_seconds")
                .tag("scheduler", "OFFER_EXPIRATION").gauge().value()).isEqualTo(initialLastSuccess);
        assertThat(registry.get("scheduler_expected_interval_seconds")
                .tag("scheduler", "OFFER_EXPIRATION").gauge().value()).isEqualTo(3600.0);
    }

    @Test
    void duplicateInvocationWithinHalfPeriodIsSkippedThenRunsAfterPeriodElapses() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T00:00:00Z"));
        SchedulerMetrics metrics = new SchedulerMetrics(registry, clock);

        AtomicInteger calls = new AtomicInteger(0);
        // 1st run at t=0
        metrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_REMINDER, "0 */15 * * * *", calls::incrementAndGet);
        // 2nd run at t=60s (< 450s half period) -> skipped
        clock.advanceSeconds(60);
        metrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_REMINDER, "0 */15 * * * *", calls::incrementAndGet);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(registry.get("scheduler_duplicate_skipped_total")
                .tag("scheduler", "INTERVIEW_REMINDER").counter().count()).isEqualTo(1.0);

        // Advance past full period (900s) -> runs again
        clock.advanceSeconds(900);
        metrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_REMINDER, "0 */15 * * * *", calls::incrementAndGet);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void concurrentInvocationWhileRunningIsSkipped() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T00:00:00Z"));
        SchedulerMetrics metrics = new SchedulerMetrics(registry, clock);

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger(0);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> firstRun = pool.submit(() -> metrics.runGuarded(
                    SchedulerMetrics.SchedulerName.OFFER_EXPIRATION,
                    "0 0 * * * *",
                    () -> {
                        calls.incrementAndGet();
                        entered.countDown();
                        try {
                            release.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                        return 1;
                    }));

            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            metrics.runGuarded(SchedulerMetrics.SchedulerName.OFFER_EXPIRATION, "0 0 * * * *", calls::incrementAndGet);
            release.countDown();
            firstRun.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(calls.get()).isEqualTo(1);
        assertThat(registry.get("scheduler_duplicate_skipped_total")
                .tag("scheduler", "OFFER_EXPIRATION").counter().count()).isEqualTo(1.0);
    }

    @Test
    void consecutiveSchedulerCallsInvokeUnderlyingServiceOnce() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T00:00:00Z"));
        SchedulerMetrics metrics = new SchedulerMetrics(registry, clock);

        OfferService offerService = mock(OfferService.class);
        when(offerService.expireOverdueOffers()).thenReturn(2);
        OfferExpirationScheduler offerScheduler = new OfferExpirationScheduler(offerService);
        offerScheduler.setSchedulerMetrics(metrics);

        offerScheduler.expireOffersHourly();
        offerScheduler.expireOffersHourly();
        verify(offerService, times(1)).expireOverdueOffers();

        InterviewScheduleService scheduleService = mock(InterviewScheduleService.class);
        when(scheduleService.sendDueReminders()).thenReturn(new InterviewScheduleService.ReminderRunResult(1, 0));
        InterviewReminderScheduler reminderScheduler = new InterviewReminderScheduler(scheduleService);
        reminderScheduler.setSchedulerMetrics(metrics);

        reminderScheduler.runReminders();
        reminderScheduler.runReminders();
        verify(scheduleService, times(1)).sendDueReminders();
    }

    private void assertOnlyEnumTags(SimpleMeterRegistry registry) {
        Set<String> allowedSchedulers = Arrays.stream(SchedulerMetrics.SchedulerName.values())
                .map(Enum::name)
                .collect(Collectors.toSet());
        Set<String> allowedResults = Set.of("success", "failure");

        for (Meter meter : registry.getMeters()) {
            for (Tag tag : meter.getId().getTags()) {
                if ("scheduler".equals(tag.getKey())) {
                    assertThat(tag.getValue()).isIn(allowedSchedulers);
                } else if ("result".equals(tag.getKey())) {
                    assertThat(tag.getValue()).isIn(allowedResults);
                }
            }
        }
    }
}

