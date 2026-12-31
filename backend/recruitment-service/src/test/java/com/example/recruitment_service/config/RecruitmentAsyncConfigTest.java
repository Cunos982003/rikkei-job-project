package com.example.recruitment_service.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class RecruitmentAsyncConfigTest {

    @Test
    void asyncExecutorRunsOffCallingThreadAndPreservesMdc() throws Exception {
        RecruitmentAsyncConfig config = new RecruitmentAsyncConfig();
        Executor executor = config.recruitmentAsyncExecutor(true);
        assertThat(executor).isInstanceOf(ThreadPoolTaskExecutor.class);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> capturedThreadName = new AtomicReference<>();
        AtomicReference<String> capturedTraceId = new AtomicReference<>();

        MDC.put("traceId", "trace-async-check-001");
        try {
            AsyncContextSupport.execute(executor, () -> {
                capturedThreadName.set(Thread.currentThread().getName());
                capturedTraceId.set(MDC.get("traceId"));
                latch.countDown();
            });
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(capturedThreadName.get()).startsWith("recruit-async-");
            assertThat(capturedTraceId.get()).isEqualTo("trace-async-check-001");
        } finally {
            MDC.clear();
            ((ThreadPoolTaskExecutor) executor).shutdown();
        }
    }

    @Test
    void syncExecutorRunsInlineWhenAsyncDisabled() {
        RecruitmentAsyncConfig config = new RecruitmentAsyncConfig();
        Executor executor = config.recruitmentAsyncExecutor(false);

        AtomicReference<String> threadName = new AtomicReference<>();
        AsyncContextSupport.execute(executor, () -> threadName.set(Thread.currentThread().getName()));

        assertThat(threadName.get()).isEqualTo(Thread.currentThread().getName());
    }
}
