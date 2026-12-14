package com.example.recruitment_service.metrics;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.service.RecruitmentEmailNotifier;
import com.example.recruitment_service.service.RecruitmentSubmittedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.mail.host=mailpit",
        "spring.mail.username=no-reply@rikkei.vn",
        "management.health.mail.enabled=false"
})
@ActiveProfiles("test")
class AfterCommitEmailFailureTest {

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private RecruitmentRepository recruitmentRepository;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private MeterRegistry meterRegistry;

    @MockitoBean
    private JavaMailSender javaMailSender;

    @MockitoBean
    private AuthHrClient authHrClient;

    @Test
    void smtpAndAuthHrFailuresAfterCommitDoNotRollbackBusinessTransaction() {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(authHrClient.findActiveHrAccountsByCompany(companyId))
                .thenReturn(List.of(new AuthHrClient.HrAccount(UUID.randomUUID(), "secret.person@example.com")))
                .thenThrow(new RuntimeException("auth-service unreachable for secret.person@example.com"));
        doThrow(new MailSendException("SMTP error delivering to secret.person@example.com"))
                .when(javaMailSender).send(any(SimpleMailMessage.class));

        double beforeCount = getFailedCount();

        Logger metricsLogger = (Logger) LoggerFactory.getLogger(EmailMetrics.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        metricsLogger.addAppender(appender);

        MDC.put("traceId", "0123456789abcdef0123456789abcdef");
        try {
            // Case 1: JavaMailSender throws MailSendException
            UUID savedId1 = transactionTemplate.execute(status -> {
                Recruitment entity = new Recruitment();
                entity.setJob_id(jobId);
                entity.setCompany_id(companyId);
                entity.setUser_id(userId);
                entity.setCandidate_email("secret.person@example.com");
                entity.setStatus(RecruitmentStatus.SUBMITTED);
                Recruitment saved = recruitmentRepository.save(entity);

                eventPublisher.publishEvent(new RecruitmentSubmittedEvent(
                        saved.getId(), jobId, companyId, "Backend Developer",
                        List.of("secret.person@example.com")));
                return saved.getId();
            });

            assertThat(savedId1).isNotNull();
            assertThat(recruitmentRepository.findById(savedId1)).isPresent();
            assertThat(getFailedCount()).isEqualTo(beforeCount + 1.0);

            // Case 2: AuthHrClient throws RuntimeException
            assertThatCode(() -> transactionTemplate.execute(status -> {
                Recruitment entity = new Recruitment();
                entity.setJob_id(jobId);
                entity.setCompany_id(companyId);
                entity.setUser_id(userId);
                entity.setCandidate_email("secret.person@example.com");
                entity.setStatus(RecruitmentStatus.SUBMITTED);
                Recruitment saved = recruitmentRepository.save(entity);

                eventPublisher.publishEvent(new RecruitmentSubmittedEvent(
                        saved.getId(), jobId, companyId, "Backend Developer",
                        List.of()));
                return saved.getId();
            })).doesNotThrowAnyException();

            assertThat(getFailedCount()).isEqualTo(beforeCount + 2.0);
        } finally {
            MDC.remove("traceId");
            metricsLogger.detachAppender(appender);
        }

        List<ILoggingEvent> errorLogs = appender.list.stream()
                .filter(e -> e.getLevel() == Level.ERROR)
                .toList();
        assertThat(errorLogs).hasSizeGreaterThanOrEqualTo(2);
        for (ILoggingEvent event : errorLogs) {
            assertThat(event.getFormattedMessage()).contains("traceId=");
            assertThat(event.getFormattedMessage()).doesNotContain("traceId=n/a");
            assertThat(event.getFormattedMessage()).doesNotContain("secret.person", "example.com");
        }
    }

    private double getFailedCount() {
        var counter = meterRegistry.find("email_send_failed_total")
                .tag("template", "RECRUITMENT_SUBMITTED_HR")
                .counter();
        return counter != null ? counter.count() : 0.0;
    }
}

