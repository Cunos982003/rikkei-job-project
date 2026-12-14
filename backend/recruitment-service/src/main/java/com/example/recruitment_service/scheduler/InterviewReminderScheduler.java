package com.example.recruitment_service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.recruitment_service.service.InterviewScheduleService;

@Component
public class InterviewReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(InterviewReminderScheduler.class);

    private final InterviewScheduleService interviewScheduleService;

    public InterviewReminderScheduler(InterviewScheduleService interviewScheduleService) {
        this.interviewScheduleService = interviewScheduleService;
    }

    @Scheduled(cron = "${app.interview.reminder-cron:0 */15 * * * *}")
    public void runReminders() {
        io.opentelemetry.api.trace.Span span = io.opentelemetry.api.GlobalOpenTelemetry.getTracer("recruitment-service")
                .spanBuilder("scheduler.interviewReminders")
                .startSpan();
        String prevTraceId = org.slf4j.MDC.get("traceId");
        String prevSpanId = org.slf4j.MDC.get("spanId");
        org.slf4j.MDC.put("traceId", span.getSpanContext().getTraceId());
        org.slf4j.MDC.put("spanId", span.getSpanContext().getSpanId());
        try (io.opentelemetry.context.Scope scope = span.makeCurrent()) {
            var result = interviewScheduleService.sendDueReminders();
            if (result.sent24hCount() > 0 || result.sent1hCount() > 0) {
                log.info("Interview reminder job completed: sent24h={}, sent1h={}",
                        result.sent24hCount(), result.sent1hCount());
            }
        } catch (Exception e) {
            span.recordException(e);
            throw e;
        } finally {
            if (prevTraceId != null) org.slf4j.MDC.put("traceId", prevTraceId); else org.slf4j.MDC.remove("traceId");
            if (prevSpanId != null) org.slf4j.MDC.put("spanId", prevSpanId); else org.slf4j.MDC.remove("spanId");
            span.end();
        }
    }
}
