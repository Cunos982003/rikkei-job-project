package com.example.recruitment_service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Micrometer metrics and PII email masking helpers for SMTP email delivery in recruitment-service.
 */
@Component
public class EmailMetrics {

    public enum EmailTemplate {
        RECRUITMENT_SUBMITTED_HR,
        RECRUITMENT_STATUS_CANDIDATE,
        INTERVIEW_SCHEDULED,
        INTERVIEW_REMINDER,
        INTERVIEW_CONFIRMATION,
        OFFER_SENT,
        INTERVIEW_RESULT
    }

    public enum EmailResult {
        SUCCESS,
        FAILURE,
        SKIPPED;

        public String tagValue() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    @FunctionalInterface
    public interface ThrowingAction<E extends Exception> {
        void run() throws E;
    }

    private static final Logger log = LoggerFactory.getLogger(EmailMetrics.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private final MeterRegistry registry;
    private final AtomicInteger inFlight = new AtomicInteger(0);

    @Autowired
    public EmailMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider != null ? registryProvider.getIfAvailable() : null);
    }

    public EmailMetrics(MeterRegistry registry) {
        this.registry = registry;
        if (this.registry != null) {
            Gauge.builder("email_queue_length", inFlight, AtomicInteger::get)
                    .description("Số email đang chờ gửi/đang gửi (in-flight); hiện không có hàng đợi bất đồng bộ")
                    .register(this.registry);
        }
    }

    public void execute(EmailTemplate template, Runnable sendAction) {
        executeChecked(template, sendAction::run);
    }

    public <E extends Exception> void executeChecked(EmailTemplate template, ThrowingAction<E> sendAction) throws E {
        if (template == null) {
            sendAction.run();
            return;
        }
        inFlight.incrementAndGet();
        Timer.Sample sample = startSample();
        try {
            sendAction.run();
            recordOutcome(template, EmailResult.SUCCESS, sample);
        } catch (Exception ex) {
            recordOutcome(template, EmailResult.FAILURE, sample);
            throw ex;
        } finally {
            inFlight.decrementAndGet();
        }
    }

    public void recordSkipped(EmailTemplate template) {
        if (template == null || registry == null) {
            return;
        }
        try {
            Counter.builder("email_sent_total")
                    .description("Tổng số lượt gửi email theo template và kết quả")
                    .tag("template", template.name())
                    .tag("result", EmailResult.SKIPPED.tagValue())
                    .register(registry)
                    .increment();
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận metric email skipped ({}): {}", template, ex.getMessage());
        }
    }

    public void handleAfterCommitFailure(EmailTemplate template, Object contextId, Exception ex) {
        if (template != null && registry != null) {
            try {
                Counter.builder("email_send_failed_total")
                        .description("Tổng số lần gửi email thất bại sau commit theo template")
                        .tag("template", template.name())
                        .register(registry)
                        .increment();
            } catch (Exception metricEx) {
                log.warn("Lỗi khi ghi nhận metric email_send_failed_total ({}): {}", template, metricEx.getMessage());
            }
        }
        String traceId = resolveTraceId();
        String exName = ex != null ? ex.getClass().getSimpleName() : "Exception";
        String sanitized = ex != null ? sanitizeMessage(ex.getMessage()) : "";
        log.error("Email {} thất bại sau commit: [{}] {} ref={} traceId={}",
                template, exName, sanitized, contextId, traceId);
    }

    private String resolveTraceId() {
        try {
            io.opentelemetry.api.trace.SpanContext ctx = io.opentelemetry.api.trace.Span.current().getSpanContext();
            if (ctx != null && ctx.isValid()) {
                return ctx.getTraceId();
            }
        } catch (Exception ignored) {
            // fallback to MDC
        }
        String mdcTraceId = org.slf4j.MDC.get("traceId");
        return (mdcTraceId != null && !mdcTraceId.isBlank()) ? mdcTraceId : "n/a";
    }

    private Timer.Sample startSample() {
        if (registry == null) {
            return null;
        }
        try {
            return Timer.start(registry);
        } catch (Exception ex) {
            log.warn("Không thể khởi tạo Timer.Sample email: {}", ex.getMessage());
            return null;
        }
    }

    private void recordOutcome(EmailTemplate template, EmailResult result, Timer.Sample sample) {
        if (registry == null) {
            return;
        }
        try {
            Counter.builder("email_sent_total")
                    .description("Tổng số lượt gửi email theo template và kết quả")
                    .tag("template", template.name())
                    .tag("result", result.tagValue())
                    .register(registry)
                    .increment();
            if (sample != null) {
                Timer timer = Timer.builder("email_send_duration_seconds")
                        .description("Thời gian gửi email SMTP")
                        .tag("template", template.name())
                        .tag("result", result.tagValue())
                        .publishPercentiles(0.5, 0.95, 0.99)
                        .publishPercentileHistogram()
                        .register(registry);
                sample.stop(timer);
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận metric email ({}, {}): {}", template, result, ex.getMessage());
        }
    }

    public static String maskEmail(String email) {
        try {
            if (email == null || email.isBlank()) {
                return "(none)";
            }
            String trimmed = email.trim();
            int atIdx = trimmed.indexOf('@');
            if (atIdx <= 0 || atIdx == trimmed.length() - 1) {
                return "***";
            }
            String local = trimmed.substring(0, atIdx);
            String domain = trimmed.substring(atIdx + 1);
            String maskedLocal = local.charAt(0) + "***";
            int dotIdx = domain.lastIndexOf('.');
            String maskedDomain;
            if (dotIdx > 0) {
                maskedDomain = domain.charAt(0) + "***" + domain.substring(dotIdx);
            } else {
                maskedDomain = domain.charAt(0) + "***";
            }
            return maskedLocal + "@" + maskedDomain;
        } catch (Exception ex) {
            return "***";
        }
    }

    public static String sanitizeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "";
        }
        try {
            return EMAIL_PATTERN.matcher(message).replaceAll("***@***");
        } catch (Exception ex) {
            return "(sanitized)";
        }
    }
}

