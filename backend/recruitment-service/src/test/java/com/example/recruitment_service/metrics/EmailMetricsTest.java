package com.example.recruitment_service.metrics;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.service.RecruitmentStatusChangedEvent;
import com.example.recruitment_service.service.RecruitmentEmailNotifier;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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
    void successSendIncrementsCounterTimerAndTracksInFlightGauge() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);
        JavaMailSender sender = mock(JavaMailSender.class);

        AtomicReference<Double> inFlightDuringSend = new AtomicReference<>(0.0);
        doAnswer(inv -> {
            inFlightDuringSend.set(registry.get("email_queue_length").gauge().value());
            return null;
        }).when(sender).send(any(SimpleMailMessage.class));

        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(providerOf(sender), "no-reply@rikkei.vn", "mailpit");
        notifier.setEmailMetrics(metrics);

        RecruitmentStatusChangedEvent event = new RecruitmentStatusChangedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                "secret.person@example.com", RecruitmentStatus.SUBMITTED, RecruitmentStatus.SCREENING);

        Logger logger = (Logger) LoggerFactory.getLogger(RecruitmentEmailNotifier.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            notifier.notifyCandidate(event);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(inFlightDuringSend.get()).isEqualTo(1.0);
        assertThat(registry.get("email_queue_length").gauge().value()).isEqualTo(0.0);
        assertThat(registry.get("email_sent_total")
                .tag("template", "RECRUITMENT_STATUS_CANDIDATE")
                .tag("result", "success")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("email_send_duration_seconds")
                .tag("template", "RECRUITMENT_STATUS_CANDIDATE")
                .tag("result", "success")
                .timer().count()).isEqualTo(1L);

        for (ILoggingEvent logEvent : appender.list) {
            assertThat(logEvent.getFormattedMessage()).doesNotContain("secret.person", "example.com");
        }
        assertOnlyAllowedTags(registry);
    }

    @Test
    void smtpFailureIncrementsFailureCounterSwallowsExceptionAndMasksEmailInLogs() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);
        JavaMailSender sender = mock(JavaMailSender.class);
        doThrow(new MailSendException("SMTP error for secret.person@example.com"))
                .when(sender).send(any(SimpleMailMessage.class));

        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(providerOf(sender), "no-reply@rikkei.vn", "mailpit");
        notifier.setEmailMetrics(metrics);

        RecruitmentStatusChangedEvent event = new RecruitmentStatusChangedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                "secret.person@example.com", RecruitmentStatus.SUBMITTED, RecruitmentStatus.SCREENING);

        Logger logger = (Logger) LoggerFactory.getLogger(RecruitmentEmailNotifier.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatCode(() -> notifier.notifyCandidate(event)).doesNotThrowAnyException();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(registry.get("email_queue_length").gauge().value()).isEqualTo(0.0);
        assertThat(registry.get("email_sent_total")
                .tag("template", "RECRUITMENT_STATUS_CANDIDATE")
                .tag("result", "failure")
                .counter().count()).isEqualTo(1.0);

        for (ILoggingEvent logEvent : appender.list) {
            assertThat(logEvent.getFormattedMessage()).doesNotContain("secret.person", "example.com");
        }
    }

    @Test
    void unconfiguredSmtpRecordsSkipped() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        EmailMetrics metrics = new EmailMetrics(registry);

        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(providerOf(null), "no-reply@rikkei.vn", "mailpit");
        notifier.setEmailMetrics(metrics);

        RecruitmentStatusChangedEvent event = new RecruitmentStatusChangedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                "secret.person@example.com", RecruitmentStatus.SUBMITTED, RecruitmentStatus.SCREENING);

        notifier.notifyCandidate(event);

        assertThat(registry.get("email_sent_total")
                .tag("template", "RECRUITMENT_STATUS_CANDIDATE")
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
