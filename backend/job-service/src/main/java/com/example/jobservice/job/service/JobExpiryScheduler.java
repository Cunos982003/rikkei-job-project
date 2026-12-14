package com.example.jobservice.job.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "job.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class JobExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobExpiryScheduler.class);

    private final JobService jobService;

    public JobExpiryScheduler(JobService jobService) {
        this.jobService = jobService;
    }

    @Scheduled(cron = "${job.expiry.cron:0 5 0 * * *}", zone = "Asia/Ho_Chi_Minh")
    public void closeExpiredJobs() {
        io.opentelemetry.api.trace.Span span = io.opentelemetry.api.GlobalOpenTelemetry.getTracer("job-service")
                .spanBuilder("scheduler.closeExpiredJobs")
                .startSpan();
        String prevTraceId = org.slf4j.MDC.get("traceId");
        String prevSpanId = org.slf4j.MDC.get("spanId");
        org.slf4j.MDC.put("traceId", span.getSpanContext().getTraceId());
        org.slf4j.MDC.put("spanId", span.getSpanContext().getSpanId());
        try (io.opentelemetry.context.Scope scope = span.makeCurrent()) {
            log.info("Bắt đầu kiểm tra và đóng tin tuyển dụng quá hạn...");
            int count = jobService.closeExpiredJobs();
            log.info("Hoàn tất: đã đóng {} tin tuyển dụng quá hạn", count);
        } catch (Exception e) {
            span.recordException(e);
            log.error("Lỗi khi đóng tin tuyển dụng quá hạn: {}", e.getMessage(), e);
        } finally {
            if (prevTraceId != null) org.slf4j.MDC.put("traceId", prevTraceId); else org.slf4j.MDC.remove("traceId");
            if (prevSpanId != null) org.slf4j.MDC.put("spanId", prevSpanId); else org.slf4j.MDC.remove("spanId");
            span.end();
        }
    }
}

