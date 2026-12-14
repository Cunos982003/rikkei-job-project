package com.example.authservice.metrics;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.service.SmtpEmailService;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailMetricsTest {

    @SuppressWarnings("unchecked")
    private ObjectProvider<JavaMailSender> providerOf(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return provider;
    }

    @Test
    void successSendIncrementsCounterTimerAndResetsInFlightGauge() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(mock(MimeMessage.class));

        AtomicReference<Double> inFlightDuringSend = new AtomicReference<>(0.0);
        doAnswer(inv -> {
            inFlightDuringSend.set(registry.get("email_queue_length").gauge().value());
            return null;
        }).when(sender).send(any(MimeMessage.class));

        SmtpEmailService service = new SmtpEmailService(
                providerOf(sender), "no-reply@rikkei.vn", "http://localhost:5173/reset", false, true);
        service.setEmailMetrics(metrics);

        Logger logger = (Logger) LoggerFactory.getLogger(SmtpEmailService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.sendPasswordResetEmail("secret.person@example.com", "token-123");
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(inFlightDuringSend.get()).isEqualTo(1.0);
        assertThat(registry.get("email_queue_length").gauge().value()).isEqualTo(0.0);
        assertThat(registry.get("email_sent_total")
                .tag("template", "PASSWORD_RESET")
                .tag("result", "success")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("email_send_duration_seconds")
                .tag("template", "PASSWORD_RESET")
                .tag("result", "success")
                .timer().count()).isEqualTo(1L);

        for (ILoggingEvent event : appender.list) {
            assertThat(event.getFormattedMessage()).doesNotContain("secret.person", "example.com");
        }
        assertOnlyAllowedTags(registry);
    }

    @Test
    void smtpFailureIncrementsFailureCounterRethrowsSsoExceptionAndMasksEmailInLogs() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(null);
        doThrow(new MailSendException("SMTP rejected secret.person@example.com"))
                .when(sender).send(any(SimpleMailMessage.class));

        SmtpEmailService service = new SmtpEmailService(
                providerOf(sender), "no-reply@rikkei.vn", "http://localhost:5173/reset", false, true);
        service.setEmailMetrics(metrics);

        Logger logger = (Logger) LoggerFactory.getLogger(SmtpEmailService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> service.sendPasswordResetEmail("secret.person@example.com", "token-123"))
                    .isInstanceOf(SsoException.class)
                    .extracting(ex -> ((SsoException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MAIL_DELIVERY_FAILED);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(registry.get("email_queue_length").gauge().value()).isEqualTo(0.0);
        assertThat(registry.get("email_sent_total")
                .tag("template", "PASSWORD_RESET")
                .tag("result", "failure")
                .counter().count()).isEqualTo(1.0);
        for (ILoggingEvent event : appender.list) {
            assertThat(event.getFormattedMessage()).doesNotContain("secret.person", "example.com");
        }
    }

    @Test
    void unconfiguredSmtpRecordsSkipped() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);

        SmtpEmailService service = new SmtpEmailService(
                providerOf(null), "no-reply@rikkei.vn", "http://localhost:5173/reset", true, true);
        service.setEmailMetrics(metrics);

        service.sendPasswordResetEmail("secret.person@example.com", "token-123");

        assertThat(registry.get("email_sent_total")
                .tag("template", "PASSWORD_RESET")
                .tag("result", "skipped")
                .counter().count()).isEqualTo(1.0);
        assertOnlyAllowedTags(registry);
    }

    private void assertOnlyAllowedTags(SimpleMeterRegistry registry) {
        Set<String> allowedTemplates = Arrays.stream(EmailMetrics.EmailTemplate.values())
                .map(Enum::name)
                .collect(Collectors.toSet());
        Set<String> allowedResults = Arrays.stream(EmailMetrics.EmailResult.values())
                .map(EmailMetrics.EmailResult::tagValue)
                .collect(Collectors.toSet());

        for (Meter meter : registry.getMeters()) {
            for (Tag tag : meter.getId().getTags()) {
                if ("template".equals(tag.getKey())) {
                    assertThat(tag.getValue()).isIn(allowedTemplates);
                } else if ("result".equals(tag.getKey())) {
                    assertThat(tag.getValue()).isIn(allowedResults);
                }
            }
        }
    }
}

