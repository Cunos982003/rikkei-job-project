package com.example.authservice.metrics;

import com.example.authservice.exception.ErrorCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

@Service
public class AuthMetricsService {

    public static final String METRIC_NAME = "auth_login_total";
    public static final String METRIC_SSO_TICKET_ERRORS = "sso_ticket_errors_total";
    public static final String METRIC_PASSWORD_RESET_REQUESTS = "auth_password_reset_requests_total";
    public static final String METRIC_PASSWORD_RESET_COMPLETIONS = "auth_password_reset_completions_total";

    private final MeterRegistry meterRegistry;

    public AuthMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    // ==========================================
    // 1. AUTH LOGIN METRICS (AUTH-01)
    // ==========================================

    public void recordSuccess(AuthEndpoint endpoint) {
        incrementCounter(endpoint.getValue(), AuthResult.SUCCESS.getValue(), AuthReason.NONE.getValue());
    }

    public void recordFailure(AuthEndpoint endpoint, AuthReason reason) {
        incrementCounter(
                endpoint.getValue(),
                AuthResult.FAILURE.getValue(),
                reason != null ? reason.getValue() : AuthReason.INTERNAL_ERROR.getValue()
        );
    }

    public void recordFailure(AuthEndpoint endpoint, ErrorCode errorCode) {
        recordFailure(endpoint, AuthReason.fromErrorCode(errorCode));
    }

    public double getCount(AuthEndpoint endpoint, AuthResult result, AuthReason reason) {
        Counter counter = meterRegistry.find(METRIC_NAME)
                .tag("endpoint", endpoint.getValue())
                .tag("result", result.getValue())
                .tag("reason", reason.getValue())
                .counter();
        return counter != null ? counter.count() : 0.0;
    }

    private void incrementCounter(String endpoint, String result, String reason) {
        Counter.builder(METRIC_NAME)
                .description("Total authentication and login attempts")
                .tag("endpoint", endpoint)
                .tag("result", result)
                .tag("reason", reason)
                .register(meterRegistry)
                .increment();
    }

    // ==========================================
    // 2. SSO TICKET ERRORS METRICS (AUTH-02)
    // Counter sso_ticket_errors_total{reason=expired|bad_signature|lms_unreachable}
    // ==========================================

    public void recordSsoTicketError(SsoTicketErrorReason reason) {
        String reasonVal = reason != null ? reason.getValue() : SsoTicketErrorReason.BAD_SIGNATURE.getValue();
        Counter.builder(METRIC_SSO_TICKET_ERRORS)
                .description("Total SSO ticket errors categorized by reason")
                .tag("reason", reasonVal)
                .register(meterRegistry)
                .increment();
    }

    public void recordSsoTicketError(ErrorCode errorCode) {
        recordSsoTicketError(SsoTicketErrorReason.fromErrorCode(errorCode));
    }

    public double getSsoTicketErrorCount(SsoTicketErrorReason reason) {
        Counter counter = meterRegistry.find(METRIC_SSO_TICKET_ERRORS)
                .tag("reason", reason.getValue())
                .counter();
        return counter != null ? counter.count() : 0.0;
    }

    // ==========================================
    // 3. PASSWORD RESET METRICS (AUTH-02)
    // Counter yêu cầu: auth_password_reset_requests_total
    // Counter hoàn tất: auth_password_reset_completions_total{result=success|failure, reason=...}
    // ==========================================

    public void recordPasswordResetRequest() {
        Counter.builder(METRIC_PASSWORD_RESET_REQUESTS)
                .description("Total password reset requests initiated")
                .register(meterRegistry)
                .increment();
    }

    public void recordPasswordResetSuccess() {
        Counter.builder(METRIC_PASSWORD_RESET_COMPLETIONS)
                .description("Total password reset completions")
                .tag("result", AuthResult.SUCCESS.getValue())
                .tag("reason", PasswordResetReason.NONE.getValue())
                .register(meterRegistry)
                .increment();
    }

    public void recordPasswordResetFailure(PasswordResetReason reason) {
        String reasonVal = reason != null ? reason.getValue() : PasswordResetReason.INTERNAL_ERROR.getValue();
        Counter.builder(METRIC_PASSWORD_RESET_COMPLETIONS)
                .description("Total password reset completions")
                .tag("result", AuthResult.FAILURE.getValue())
                .tag("reason", reasonVal)
                .register(meterRegistry)
                .increment();
    }

    public void recordPasswordResetFailure(ErrorCode errorCode) {
        recordPasswordResetFailure(PasswordResetReason.fromErrorCode(errorCode));
    }

    public double getPasswordResetRequestsCount() {
        Counter counter = meterRegistry.find(METRIC_PASSWORD_RESET_REQUESTS).counter();
        return counter != null ? counter.count() : 0.0;
    }

    public double getPasswordResetCompletionsCount(AuthResult result, PasswordResetReason reason) {
        Counter counter = meterRegistry.find(METRIC_PASSWORD_RESET_COMPLETIONS)
                .tag("result", result.getValue())
                .tag("reason", reason.getValue())
                .counter();
        return counter != null ? counter.count() : 0.0;
    }
}
