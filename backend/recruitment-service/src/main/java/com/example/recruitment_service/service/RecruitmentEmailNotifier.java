package com.example.recruitment_service.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.NotificationClient;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

@Component
public class RecruitmentEmailNotifier {
    private static final Logger log = LoggerFactory.getLogger(RecruitmentEmailNotifier.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String senderAddress;
    private final String smtpHost;
    private final NotificationClient notificationClient;
    private final AuthHrClient authHrClient;
    private com.example.recruitment_service.metrics.EmailMetrics emailMetrics;

    @Autowired(required = false)
    public void setEmailMetrics(com.example.recruitment_service.metrics.EmailMetrics emailMetrics) {
        this.emailMetrics = emailMetrics;
    }

    private void recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate template) {
        if (emailMetrics != null) {
            emailMetrics.recordSkipped(template);
        }
    }

    private void sendWithMetrics(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate template, Runnable sendAction) {
        if (emailMetrics != null) {
            emailMetrics.execute(template, sendAction);
        } else {
            sendAction.run();
        }
    }

    private void handleAfterCommitFailure(
            com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate template,
            Object contextId,
            Exception ex) {
        if (emailMetrics != null) {
            emailMetrics.handleAfterCommitFailure(template, contextId, ex);
        } else {
            String mdcTraceId = org.slf4j.MDC.get("traceId");
            String traceId = (mdcTraceId != null && !mdcTraceId.isBlank()) ? mdcTraceId : "n/a";
            log.error("Email {} thất bại sau commit: [{}] {} ref={} traceId={}",
                    template,
                    ex.getClass().getSimpleName(),
                    com.example.recruitment_service.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()),
                    contextId,
                    traceId);
        }
    }

    private void runInAppSafely(String actionName, Object contextId, Runnable action) {
        try {
            action.run();
        } catch (Exception ex) {
            log.warn("In-app notification {} failed for ref={}: [{}] {}",
                    actionName,
                    contextId,
                    ex.getClass().getSimpleName(),
                    com.example.recruitment_service.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
        }
    }

    public RecruitmentEmailNotifier(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${spring.mail.username:}") String senderAddress,
            @Value("${spring.mail.host:}") String smtpHost) {
        this(mailSenderProvider, senderAddress, smtpHost, null, null);
    }

    @Autowired
    public RecruitmentEmailNotifier(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${spring.mail.username:}") String senderAddress,
            @Value("${spring.mail.host:}") String smtpHost,
            NotificationClient notificationClient,
            AuthHrClient authHrClient) {
        this.mailSenderProvider = mailSenderProvider;
        this.senderAddress = senderAddress;
        this.smtpHost = smtpHost;
        this.notificationClient = notificationClient;
        this.authHrClient = authHrClient;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyHr(RecruitmentSubmittedEvent event) {
        try {
            List<AuthHrClient.HrAccount> activeHrAccounts = (authHrClient != null && event.companyId() != null)
                    ? authHrClient.findActiveHrAccountsByCompany(event.companyId())
                    : List.of();

            runInAppSafely("notifyHr", event.recruitmentId(), () -> sendInAppHrNotifications(event, activeHrAccounts));
            runInAppSafely("notifyCandidateSubmitted", event.recruitmentId(), () -> sendInAppCandidateSubmittedNotification(event));

            Set<String> recipientSet = new LinkedHashSet<>();
            if (event.hrEmails() != null) {
                event.hrEmails().stream().filter(StringUtils::hasText).forEach(recipientSet::add);
            }
            activeHrAccounts.stream()
                    .map(AuthHrClient.HrAccount::email)
                    .filter(StringUtils::hasText)
                    .forEach(recipientSet::add);
            List<String> recipients = List.copyOf(recipientSet);
            if (recipients.isEmpty()) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR);
                log.error("No HR email recipients were returned for job {}", event.jobId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR);
                log.error("SMTP is not configured; cannot notify HR for recruitment {}", event.recruitmentId());
                return;
            }

            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR);
                log.error("JavaMailSender is unavailable; cannot notify HR for recruitment {}", event.recruitmentId());
                return;
            }
            SimpleMailMessage message = new SimpleMailMessage();
            if (StringUtils.hasText(senderAddress)) {
                message.setFrom(senderAddress);
            }
            message.setTo(recipients.toArray(String[]::new));
            message.setSubject("New recruitment received");
            message.setText("A candidate has applied for job " + event.jobId()
                    + ". Recruitment ID: " + event.recruitmentId() + ".");
            io.opentelemetry.api.trace.Span emailSpan = io.opentelemetry.api.GlobalOpenTelemetry.getTracer("recruitment-service")
                    .spanBuilder("email.send")
                    .setAttribute("email.type", "hr_notification")
                    .setAttribute("recruitment.id", String.valueOf(event.recruitmentId()))
                    .startSpan();
            String prevTraceId = org.slf4j.MDC.get("traceId");
            String prevSpanId = org.slf4j.MDC.get("spanId");
            boolean validSpan = emailSpan.getSpanContext().isValid();
            if (validSpan) {
                org.slf4j.MDC.put("traceId", emailSpan.getSpanContext().getTraceId());
                org.slf4j.MDC.put("spanId", emailSpan.getSpanContext().getSpanId());
            }
            try (io.opentelemetry.context.Scope scope = validSpan ? emailSpan.makeCurrent() : io.opentelemetry.context.Scope.noop()) {
                sendWithMetrics(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR,
                        () -> mailSender.send(message));
                log.info("Sent HR notification email for recruitment {} traceId={}",
                        event.recruitmentId(), validSpan ? emailSpan.getSpanContext().getTraceId() : prevTraceId);
            } catch (Exception exception) {
                emailSpan.recordException(exception);
                handleAfterCommitFailure(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR,
                        event.recruitmentId(),
                        exception);
            } finally {
                if (validSpan) {
                    if (prevTraceId != null) org.slf4j.MDC.put("traceId", prevTraceId); else org.slf4j.MDC.remove("traceId");
                    if (prevSpanId != null) org.slf4j.MDC.put("spanId", prevSpanId); else org.slf4j.MDC.remove("spanId");
                }
                emailSpan.end();
            }
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_SUBMITTED_HR,
                    event != null ? event.recruitmentId() : null,
                    exception);
        }
    }

    private void sendInAppHrNotifications(
            RecruitmentSubmittedEvent event,
            List<AuthHrClient.HrAccount> activeHrAccounts) {
        if (notificationClient == null || activeHrAccounts.isEmpty()) {
            return;
        }
        String candidateDisplay = StringUtils.hasText(event.candidateEmail())
                ? event.candidateEmail().trim()
                : "Một ứng viên";
        String body = candidateDisplay + " vừa nộp hồ sơ ứng tuyển mới.";
        Map<String, String> metadata = Map.of(
                "kind", "NEW_APPLICATION",
                "recruitmentId", event.recruitmentId().toString(),
                "jobId", event.jobId().toString());
        String actionUrl = "/hr/applications/" + event.recruitmentId();

        activeHrAccounts.stream()
                .map(AuthHrClient.HrAccount::id)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(hrUserId -> notificationClient.sendNotification(
                        hrUserId,
                        "HR",
                        "APPLICATION_SUBMITTED",
                        "Có hồ sơ ứng tuyển mới",
                        body,
                        actionUrl,
                        metadata));
    }

    private void sendInAppCandidateSubmittedNotification(RecruitmentSubmittedEvent event) {
        if (notificationClient == null || event.candidateUserId() == null) {
            return;
        }
        String companySuffix = StringUtils.hasText(event.companyName())
                ? " tới " + event.companyName().trim()
                : "";
        notificationClient.sendNotification(
                event.candidateUserId(),
                "CANDIDATE",
                "APPLICATION_SUBMITTED",
                "Đã nộp hồ sơ ứng tuyển thành công",
                "Hồ sơ ứng tuyển của bạn" + companySuffix + " đã được ghi nhận và gửi tới nhà tuyển dụng.",
                "/candidate/recruitments",
                Map.of(
                        "kind", "APPLICATION_SUBMITTED",
                        "recruitmentId", event.recruitmentId().toString(),
                        "jobId", event.jobId().toString()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyCandidate(RecruitmentStatusChangedEvent event) {
        try {
            runInAppSafely("notifyCandidateStatus", event.recruitmentId(), () -> sendInAppCandidateNotification(event));
            runInAppSafely("notifyHrWithdrawn", event.recruitmentId(), () -> sendInAppHrWithdrawnNotification(event));
            if (!StringUtils.hasText(event.candidateEmail())) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_STATUS_CANDIDATE);
                log.error("No candidate email is recorded for recruitment {}", event.recruitmentId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_STATUS_CANDIDATE);
                log.error("SMTP is not configured; cannot notify candidate for recruitment {}", event.recruitmentId());
                return;
            }

            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_STATUS_CANDIDATE);
                log.error("JavaMailSender is unavailable; cannot notify candidate for recruitment {}", event.recruitmentId());
                return;
            }
            SimpleMailMessage message = new SimpleMailMessage();
            if (StringUtils.hasText(senderAddress)) {
                message.setFrom(senderAddress);
            }
            message.setTo(event.candidateEmail());
            message.setSubject("Recruitment status updated");
            message.setText("The status of your recruitment " + event.recruitmentId()
                    + " changed from " + event.fromStatus() + " to " + event.toStatus() + ".");
            sendWithMetrics(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_STATUS_CANDIDATE,
                    () -> mailSender.send(message));
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.RECRUITMENT_STATUS_CANDIDATE,
                    event != null ? event.recruitmentId() : null,
                    exception);
        }
    }

    private void sendInAppCandidateNotification(RecruitmentStatusChangedEvent event) {
        if (notificationClient == null
                || event.candidateUserId() == null
                || event.toStatus() == RecruitmentStatus.WITHDRAWN) {
            return;
        }
        notificationClient.sendNotification(
                event.candidateUserId(),
                "CANDIDATE",
                "APPLICATION_STATUS_CHANGED",
                "Trạng thái đơn ứng tuyển đã cập nhật",
                "Đơn ứng tuyển của bạn đã chuyển từ " + event.fromStatus() + " sang " + event.toStatus() + ".",
                "/candidate/recruitments",
                Map.of(
                        "kind", "APPLICATION_STATUS_CHANGED",
                        "recruitmentId", event.recruitmentId().toString(),
                        "fromStatus", String.valueOf(event.fromStatus()),
                        "toStatus", String.valueOf(event.toStatus())));
    }

    private void sendInAppHrWithdrawnNotification(RecruitmentStatusChangedEvent event) {
        if (event.toStatus() != RecruitmentStatus.WITHDRAWN
                || notificationClient == null
                || authHrClient == null
                || event.companyId() == null) {
            return;
        }
        String candidateDisplay = StringUtils.hasText(event.candidateEmail())
                ? event.candidateEmail().trim()
                : "Ứng viên";
        Map<String, String> metadata = Map.of(
                "kind", "APPLICATION_WITHDRAWN",
                "recruitmentId", event.recruitmentId().toString(),
                "fromStatus", String.valueOf(event.fromStatus()),
                "toStatus", RecruitmentStatus.WITHDRAWN.name());
        authHrClient.findActiveHrUserIdsByCompany(event.companyId()).stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(hrUserId -> notificationClient.sendNotification(
                        hrUserId,
                        "HR",
                        "APPLICATION_STATUS_CHANGED",
                        "Ứng viên đã rút hồ sơ ứng tuyển",
                        candidateDisplay + " đã rút hồ sơ ứng tuyển.",
                        "/hr/applications/" + event.recruitmentId(),
                        metadata));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void notifyInterviewScheduled(InterviewScheduledEvent event) {
        try {
            List<String> recipients = collectRecipients(event.candidateEmail(), event.hrRecipients());
            if (recipients.isEmpty()) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED);
                log.warn("No email recipients recorded for interview schedule {}", event.scheduleId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED);
                log.info("SMTP is not configured; skipping interview scheduled email with .ics for schedule {} (recipients={})",
                        event.scheduleId(), recipients.size());
                return;
            }
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED);
                log.warn("JavaMailSender is unavailable; cannot send interview invite for schedule {}", event.scheduleId());
                return;
            }
            String subject = "[Rikkei Jobs] Xác nhận lịch phỏng vấn: " + event.roundName();
            String body = "Lịch phỏng vấn vòng \"" + event.roundName() + "\" đã được xác nhận.\n"
                    + "Thời gian: " + formatVietnamTimeRange(event.startAt(), event.endAt()) + "\n"
                    + "Phòng họp Rikkei Meet: " + event.meetUrl() + "\n"
                    + "Đính kèm file lịch (.ics) để bạn thêm vào Google Calendar / Outlook.";
            boolean isHtml = false;
            if (notificationClient != null) {
                var renderedOpt = notificationClient.renderEmailTemplate(
                        "INTERVIEW_INVITATION",
                        Map.of(
                                "candidateName", StringUtils.hasText(event.candidateEmail()) ? event.candidateEmail() : "Ứng viên",
                                "jobTitle", StringUtils.hasText(event.roundName()) ? event.roundName() : "",
                                "companyName", "Rikkei Jobs",
                                "interviewTime", formatVietnamTimeRange(event.startAt(), event.endAt()),
                                "interviewLocation", StringUtils.hasText(event.meetUrl()) ? event.meetUrl() : ""
                        )
                );
                if (renderedOpt.isPresent()) {
                    subject = renderedOpt.get().subject();
                    body = renderedOpt.get().body();
                    isHtml = true;
                }
            }
            byte[] icsBytes = event.icsContent() != null
                    ? event.icsContent().getBytes(StandardCharsets.UTF_8)
                    : new byte[0];

            for (String recipient : recipients) {
                try {
                    MimeMessage mimeMessage = mailSender.createMimeMessage();
                    MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
                    if (StringUtils.hasText(senderAddress)) {
                        helper.setFrom(senderAddress);
                    }
                    helper.setTo(recipient);
                    helper.setSubject(subject);
                    helper.setText(body, isHtml);
                    if (icsBytes.length > 0) {
                        helper.addAttachment("interview-" + event.scheduleId() + ".ics",
                                new ByteArrayResource(icsBytes), "text/calendar; charset=UTF-8");
                    }
                    sendWithMetrics(
                            com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED,
                            () -> mailSender.send(mimeMessage));
                } catch (Exception exception) {
                    handleAfterCommitFailure(
                            com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED,
                            event.scheduleId(),
                            exception);
                }
            }
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_SCHEDULED,
                    event != null ? event.scheduleId() : null,
                    exception);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void notifyInterviewReminder(InterviewReminderEvent event) {
        try {
            runInAppSafely("notifyInterviewReminder", event.scheduleId(), () -> sendInAppInterviewReminder(event));
            List<String> recipients = collectRecipients(event.candidateEmail(), event.hrRecipients());
            if (recipients.isEmpty()) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER);
                log.warn("No email recipients recorded for interview reminder {}", event.scheduleId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER);
                log.info("SMTP is not configured; skipping {} interview reminder for schedule {} (recipients={})",
                        event.milestone(), event.scheduleId(), recipients.size());
                return;
            }
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER);
                log.warn("JavaMailSender is unavailable; cannot send interview reminder for schedule {}", event.scheduleId());
                return;
            }
            String subject = "[Rikkei Jobs] Nhắc lịch phỏng vấn (" + event.milestone() + "): " + event.roundName();
            String body = "Nhắc lịch phỏng vấn sắp diễn ra trong " + event.milestone() + ".\n"
                    + "Vòng phỏng vấn: " + event.roundName() + "\n"
                    + "Thời gian: " + formatVietnamTimeRange(event.startAt(), event.endAt()) + "\n"
                    + "Link phòng họp Rikkei Meet: " + event.meetUrl();
            boolean isHtml = false;
            if (notificationClient != null) {
                var renderedOpt = notificationClient.renderEmailTemplate(
                        "SCHEDULE_REMINDER",
                        Map.of(
                                "candidateName", StringUtils.hasText(event.candidateEmail()) ? event.candidateEmail() : "Ứng viên",
                                "jobTitle", StringUtils.hasText(event.roundName()) ? event.roundName() : "",
                                "interviewTime", formatVietnamTimeRange(event.startAt(), event.endAt()),
                                "interviewLocation", StringUtils.hasText(event.meetUrl()) ? event.meetUrl() : ""
                        )
                );
                if (renderedOpt.isPresent()) {
                    subject = renderedOpt.get().subject();
                    body = renderedOpt.get().body();
                    isHtml = true;
                }
            }
            for (String recipient : recipients) {
                try {
                    if (isHtml) {
                        MimeMessage mimeMessage = mailSender.createMimeMessage();
                        MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
                        if (StringUtils.hasText(senderAddress)) {
                            helper.setFrom(senderAddress);
                        }
                        helper.setTo(recipient);
                        helper.setSubject(subject);
                        helper.setText(body, true);
                        sendWithMetrics(
                                com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER,
                                () -> mailSender.send(mimeMessage));
                    } else {
                        SimpleMailMessage message = new SimpleMailMessage();
                        if (StringUtils.hasText(senderAddress)) {
                            message.setFrom(senderAddress);
                        }
                        message.setTo(recipient);
                        message.setSubject(subject);
                        message.setText(body);
                        sendWithMetrics(
                                com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER,
                                () -> mailSender.send(message));
                    }
                } catch (Exception exception) {
                    handleAfterCommitFailure(
                            com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER,
                            event.scheduleId(),
                            exception);
                }
            }
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_REMINDER,
                    event != null ? event.scheduleId() : null,
                    exception);
        }
    }

    private void sendInAppInterviewReminder(InterviewReminderEvent event) {
        if (notificationClient == null) {
            return;
        }
        String title = "Nhắc lịch phỏng vấn (" + event.milestone() + "): " + event.roundName();
        String body = "Buổi phỏng vấn " + event.roundName()
                + " sẽ bắt đầu trong " + event.milestone()
                + " (" + formatVietnamTimeRange(event.startAt(), event.endAt()) + ").";
        Map<String, String> metadata = Map.of(
                "kind", "INTERVIEW_REMINDER",
                "milestone", String.valueOf(event.milestone()),
                "scheduleId", event.scheduleId().toString(),
                "roundId", event.roundId().toString());
        if (event.candidateUserId() != null) {
            notificationClient.sendNotification(
                    event.candidateUserId(),
                    "CANDIDATE",
                    "INTERVIEW_REMINDER",
                    title,
                    body,
                    "/candidate/interviews",
                    metadata,
                    "interview-reminder:cand:" + event.scheduleId() + ":" + event.milestone());
        }
        if (authHrClient != null && event.companyId() != null) {
            authHrClient.findActiveHrUserIdsByCompany(event.companyId()).stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .forEach(hrUserId -> notificationClient.sendNotification(
                            hrUserId,
                            "HR",
                            "INTERVIEW_REMINDER",
                            title,
                            body,
                            "/hr/interviews",
                            metadata,
                            "interview-reminder:hr:" + event.scheduleId() + ":" + event.milestone() + ":" + hrUserId));
        }
    }

    private List<String> collectRecipients(String candidateEmail, List<String> hrRecipients) {
        Set<String> result = new LinkedHashSet<>();
        if (StringUtils.hasText(candidateEmail)) {
            result.add(candidateEmail.trim());
        }
        if (hrRecipients != null) {
            for (String email : hrRecipients) {
                if (StringUtils.hasText(email)) {
                    result.add(email.trim());
                }
            }
        }
        return new ArrayList<>(result);
    }

    private void sendInAppOfferReceived(OfferSentEvent event) {
        if (notificationClient == null || event.candidateUserId() == null) {
            return;
        }
        String companyDisplay = StringUtils.hasText(event.companyName()) ? event.companyName().trim() : "Doanh nghiệp";
        String positionDisplay = StringUtils.hasText(event.position()) ? event.position().trim() : "Vị trí ứng tuyển";
        notificationClient.sendNotification(
                event.candidateUserId(),
                "CANDIDATE",
                "OFFER_RECEIVED",
                "Bạn nhận được thư mời làm việc mới",
                companyDisplay + " đã gửi Offer cho vị trí " + positionDisplay + ".",
                "/candidate/offers",
                Map.of(
                        "kind", "OFFER_RECEIVED",
                        "offerId", event.offerId().toString(),
                        "applicationId", event.applicationId().toString()));
    }

    private String formatVietnamTimeRange(Instant startAt, Instant endAt) {
        if (startAt == null || endAt == null) {
            return String.valueOf(startAt) + " - " + String.valueOf(endAt);
        }
        ZonedDateTime startVn = startAt.atZone(VIETNAM_ZONE);
        ZonedDateTime endVn = endAt.atZone(VIETNAM_ZONE);
        if (startVn.toLocalDate().equals(endVn.toLocalDate())) {
            return TIME_FORMAT.format(startVn) + " - " + TIME_FORMAT.format(endVn)
                    + " ngày " + DATE_FORMAT.format(startVn) + " (Giờ Việt Nam)";
        }
        return DATE_TIME_FORMAT.format(startVn) + " - " + DATE_TIME_FORMAT.format(endVn) + " (Giờ Việt Nam)";
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyOfferSent(OfferSentEvent event) {
        try {
            runInAppSafely("notifyOfferReceived", event.offerId(), () -> sendInAppOfferReceived(event));
            if (!StringUtils.hasText(event.candidateEmail())) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT);
                log.error("No candidate email is recorded for offer {}", event.offerId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT);
                log.info("SMTP is not configured; skipping offer email for offer {} to {}",
                        event.offerId(), com.example.recruitment_service.metrics.EmailMetrics.maskEmail(event.candidateEmail()));
                return;
            }

            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT);
                log.error("JavaMailSender is unavailable; cannot send offer email for offer {}", event.offerId());
                return;
            }
            String offerSubject = "Thư mời nhận việc (Offer): " + event.position();
            String offerBody = "Chúc mừng bạn đã nhận được đề nghị tuyển dụng cho vị trí " + event.position()
                    + " tại " + event.companyName()
                    + ".\nMức lương đề nghị: " + event.salary() + " VND"
                    + "\nNgày bắt đầu dự kiến: " + event.startDate()
                    + "\nĐịa điểm làm việc: " + event.workLocation()
                    + "\nHạn phản hồi: " + event.responseDeadline()
                    + "\nVui lòng đăng nhập Rikkei Jobs để Chấp nhận hoặc Từ chối offer trước thời hạn.";
            boolean offerHtml = false;
            if (notificationClient != null) {
                var renderedOpt = notificationClient.renderEmailTemplate(
                        "OFFER_SENT",
                        Map.of(
                                "candidateName", StringUtils.hasText(event.candidateEmail()) ? event.candidateEmail() : "Ứng viên",
                                "jobTitle", StringUtils.hasText(event.position()) ? event.position() : "",
                                "companyName", StringUtils.hasText(event.companyName()) ? event.companyName() : "",
                                "salary", event.salary() != null ? event.salary() + " VND" : "",
                                "startDate", event.startDate() != null ? event.startDate().toString() : "",
                                "responseDeadline", event.responseDeadline() != null ? event.responseDeadline().toString() : ""
                        )
                );
                if (renderedOpt.isPresent()) {
                    offerSubject = renderedOpt.get().subject();
                    offerBody = renderedOpt.get().body();
                    offerHtml = true;
                }
            }
            if (offerHtml) {
                MimeMessage mimeMessage = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
                if (StringUtils.hasText(senderAddress)) {
                    helper.setFrom(senderAddress);
                }
                helper.setTo(event.candidateEmail());
                helper.setSubject(offerSubject);
                helper.setText(offerBody, true);
                sendWithMetrics(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT,
                        () -> mailSender.send(mimeMessage));
            } else {
                SimpleMailMessage message = new SimpleMailMessage();
                if (StringUtils.hasText(senderAddress)) {
                    message.setFrom(senderAddress);
                }
                message.setTo(event.candidateEmail());
                message.setSubject(offerSubject);
                message.setText(offerBody);
                sendWithMetrics(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT,
                        () -> mailSender.send(message));
            }
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.OFFER_SENT,
                    event != null ? event.offerId() : null,
                    exception);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void notifyInterviewResult(InterviewResultReportedEvent event) {
        try {
            runInAppSafely("notifyInterviewResult", event.roundId(), () -> sendInAppInterviewResultNotification(event));
            if (!StringUtils.hasText(event.candidateEmail())) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_RESULT);
                log.warn("No candidate email is recorded for interview result on round {}", event.roundId());
                return;
            }
            if (!StringUtils.hasText(smtpHost)) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_RESULT);
                log.info("SMTP is not configured; skipping interview result email for round {} (result={}, score={}) to {}",
                        event.roundId(), event.result(), event.score(),
                        com.example.recruitment_service.metrics.EmailMetrics.maskEmail(event.candidateEmail()));
                return;
            }
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                recordEmailSkipped(com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_RESULT);
                log.warn("JavaMailSender is unavailable; cannot send interview result for round {}", event.roundId());
                return;
            }
            String resultLabel = switch (event.result()) {
                case PASS -> "ĐẠT (PASS)";
                case FAIL -> "KHÔNG ĐẠT (FAIL)";
                case PENDING -> "ĐANG CHỜ KẾT QUẢ";
            };
            SimpleMailMessage message = new SimpleMailMessage();
            if (StringUtils.hasText(senderAddress)) {
                message.setFrom(senderAddress);
            }
            message.setTo(event.candidateEmail());
            message.setSubject("[Rikkei Jobs] Báo cáo kết quả phỏng vấn Vòng " + event.roundNo() + ": " + event.roundName());
            StringBuilder body = new StringBuilder();
            body.append("Nhà tuyển dụng đã cập nhật kết quả phỏng vấn của bạn.\n");
            body.append("Vòng phỏng vấn: Vòng ").append(event.roundNo()).append(" - ").append(event.roundName()).append("\n");
            body.append("Kết quả: ").append(resultLabel).append("\n");
            if (event.score() != null) {
                body.append("Điểm đánh giá: ").append(event.score()).append("/100\n");
            }
            if (StringUtils.hasText(event.note())) {
                body.append("Nhận xét từ nhà tuyển dụng: ").append(event.note()).append("\n");
            }
            body.append("Vui lòng đăng nhập Rikkei Jobs (mục Lịch phỏng vấn) để xem chi tiết báo cáo.");
            message.setText(body.toString());
            sendWithMetrics(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_RESULT,
                    () -> mailSender.send(message));
        } catch (Exception exception) {
            handleAfterCommitFailure(
                    com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_RESULT,
                    event != null ? event.roundId() : null,
                    exception);
        }
    }

    private void sendInAppInterviewResultNotification(InterviewResultReportedEvent event) {
        if (notificationClient == null
                || event.candidateUserId() == null
                || event.result() == null
                || event.result() == InterviewRoundResult.PENDING) {
            return;
        }
        String roundLabel = "Vòng " + (event.roundNo() != null ? event.roundNo() : "")
                + (StringUtils.hasText(event.roundName()) ? " - " + event.roundName().trim() : "");
        String scoreSuffix = event.score() != null ? " (Điểm: " + event.score() + "/100)" : "";
        String title = event.result() == InterviewRoundResult.PASS
                ? "Bạn đã vượt qua vòng phỏng vấn"
                : "Cập nhật kết quả vòng phỏng vấn";
        String body = event.result() == InterviewRoundResult.PASS
                ? "Chúc mừng! Bạn đã đạt (PASS) " + roundLabel + scoreSuffix + "."
                : "Kết quả " + roundLabel + " của bạn: Chưa đạt (FAIL)" + scoreSuffix + ".";
        notificationClient.sendNotification(
                event.candidateUserId(),
                "CANDIDATE",
                "APPLICATION_STATUS_CHANGED",
                title,
                body,
                "/candidate/recruitments",
                Map.of(
                        "kind", "INTERVIEW_RESULT_UPDATED",
                        "recruitmentId", event.recruitmentId().toString(),
                        "roundId", event.roundId().toString(),
                        "result", event.result().name()));
    }
}
