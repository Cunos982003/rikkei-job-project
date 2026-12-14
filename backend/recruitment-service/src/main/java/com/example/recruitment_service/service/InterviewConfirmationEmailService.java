package com.example.recruitment_service.service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

/**
 * Sends 24h-prior interview attendance confirmation emails to candidates with
 * HR Reply-To.
 */
@Service
public class InterviewConfirmationEmailService {
    private static final Logger log = LoggerFactory.getLogger(InterviewConfirmationEmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private com.example.recruitment_service.metrics.EmailMetrics emailMetrics;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmailMetrics(com.example.recruitment_service.metrics.EmailMetrics emailMetrics) {
        this.emailMetrics = emailMetrics;
    }

    @Value("${app.mail.enabled:true}")
    private boolean emailEnabled = true;

    @Value("${app.mail.simulate-local:false}")
    private boolean simulateLocal = false;

    @Value("${app.mail.from:no-reply@rikkeijobs.local}")
    private String mailFrom = "no-reply@rikkeijobs.local";

    public InterviewConfirmationEmailService(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.mailSenderProvider = mailSenderProvider;
    }

    public boolean sendConfirmationEmail(
            String candidateEmail,
            String candidateName,
            String hrEmail,
            String roundLabel,
            String jobTitle,
            String startTimeDisplay,
            String endTimeDisplay,
            String deadlineDisplay,
            String confirmUrl,
            String declineUrl) {
        if (!StringUtils.hasText(candidateEmail)) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_CONFIRMATION);
            }
            log.warn("Skip interview confirmation email: missing candidate email");
            return false;
        }

        if (!emailEnabled || simulateLocal) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_CONFIRMATION);
            }
            log.info(
                    "Simulated interview confirmation email to={} replyTo={} round={} confirmUrl={} declineUrl={}",
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(candidateEmail),
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(hrEmail),
                    roundLabel,
                    confirmUrl,
                    declineUrl);
            return true;
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_CONFIRMATION);
            }
            log.warn("JavaMailSender bean unavailable; skipping confirmation email to={}",
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(candidateEmail));
            return false;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());

            String senderAddress = StringUtils.hasText(mailFrom) ? mailFrom.trim() : "no-reply@rikkeijobs.local";
            String senderDisplay = StringUtils.hasText(hrEmail)
                    ? "Rikkei Jobs HR (" + hrEmail.trim() + ")"
                    : "Rikkei Jobs HR";
            try {
                helper.setFrom(new InternetAddress(senderAddress, senderDisplay, StandardCharsets.UTF_8.name()));
            } catch (UnsupportedEncodingException ex) {
                helper.setFrom(senderAddress);
            }

            if (StringUtils.hasText(hrEmail)) {
                helper.setReplyTo(hrEmail.trim());
            }

            helper.setTo(candidateEmail.trim());
            helper.setSubject("[Rikkei Jobs] Xác nhận tham gia phỏng vấn - " + roundLabel);
            helper.setText(buildHtmlBody(
                    candidateName,
                    hrEmail,
                    roundLabel,
                    jobTitle,
                    startTimeDisplay,
                    endTimeDisplay,
                    deadlineDisplay,
                    confirmUrl,
                    declineUrl), true);

            if (emailMetrics != null) {
                emailMetrics.execute(
                        com.example.recruitment_service.metrics.EmailMetrics.EmailTemplate.INTERVIEW_CONFIRMATION,
                        () -> mailSender.send(message));
            } else {
                mailSender.send(message);
            }
            log.info("Sent interview confirmation email to={} replyTo={} round={}",
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(candidateEmail),
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(hrEmail),
                    roundLabel);
            return true;
        } catch (MessagingException | MailException ex) {
            log.error("Failed to send interview confirmation email to={}: [{}] {}",
                    com.example.recruitment_service.metrics.EmailMetrics.maskEmail(candidateEmail),
                    ex.getClass().getSimpleName(),
                    com.example.recruitment_service.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
            return false;
        }
    }

    private String buildHtmlBody(
            String candidateName,
            String hrEmail,
            String roundLabel,
            String jobTitle,
            String startTimeDisplay,
            String endTimeDisplay,
            String deadlineDisplay,
            String confirmUrl,
            String declineUrl) {
        String safeName = HtmlUtils.htmlEscape(StringUtils.hasText(candidateName) ? candidateName : "Ứng viên");
        String safeRound = HtmlUtils.htmlEscape(roundLabel);
        String safeJob = HtmlUtils.htmlEscape(StringUtils.hasText(jobTitle) ? jobTitle : "Vị trí ứng tuyển");
        String safeStart = HtmlUtils.htmlEscape(startTimeDisplay);
        String safeEnd = HtmlUtils.htmlEscape(endTimeDisplay);
        String safeDeadline = HtmlUtils.htmlEscape(deadlineDisplay);
        String safeHr = HtmlUtils.htmlEscape(StringUtils.hasText(hrEmail) ? hrEmail : "Bộ phận Tuyển dụng");
        String safeConfirmUrl = HtmlUtils.htmlEscape(confirmUrl);
        String safeDeclineUrl = HtmlUtils.htmlEscape(declineUrl);

        return """
                <div style="font-family: Arial, sans-serif; line-height: 1.6; color: #1f2937; max-width: 620px; margin: 0 auto; padding: 24px; border: 1px solid #e5e7eb; border-radius: 10px;">
                  <h2 style="color: #dc2626; margin-top: 0;">Xác nhận tham gia buổi phỏng vấn</h2>
                  <p>Xin chào <strong>%s</strong>,</p>
                  <p>Bạn có lịch phỏng vấn sắp diễn ra vào ngày mai cho vị trí <strong>%s</strong>:</p>
                  <div style="background: #f9fafb; padding: 14px 16px; border-radius: 8px; border-left: 4px solid #dc2626; margin: 16px 0;">
                    <p style="margin: 4px 0;"><strong>Vòng phỏng vấn:</strong> %s</p>
                    <p style="margin: 4px 0;"><strong>Thời gian:</strong> %s - %s (Giờ Việt Nam)</p>
                    <p style="margin: 4px 0;"><strong>HR phụ trách:</strong> %s</p>
                  </div>
                  <p>Vui lòng xác nhận khả năng tham gia của bạn trước <strong>%s</strong> (2 tiếng trước giờ phỏng vấn):</p>
                  <div style="margin: 24px 0;">
                    <a href="%s" style="display: inline-block; background-color: #16a34a; color: #ffffff; text-decoration: none; padding: 12px 22px; border-radius: 6px; font-weight: bold; margin-right: 12px;">Xác nhận tham gia</a>
                    <a href="%s" style="display: inline-block; background-color: #6b7280; color: #ffffff; text-decoration: none; padding: 12px 22px; border-radius: 6px; font-weight: bold;">Không thể tham gia</a>
                  </div>
                  <p style="color: #b91c1c; font-size: 13px; background: #fef2f2; padding: 10px 12px; border-radius: 6px;">
                    <strong>Lưu ý quan trọng:</strong> Nếu bạn không phản hồi xác nhận trước %s (2 giờ trước buổi phỏng vấn), lịch phỏng vấn sẽ tự động bị hủy và đơn ứng tuyển của bạn sẽ bị loại bỏ.
                  </p>
                  <p style="font-size: 12px; color: #6b7280; margin-top: 20px;">
                    Email này được gửi thay mặt HR (%s). Nếu bạn cần trao đổi thêm, vui lòng nhấn Reply để phản hồi trực tiếp tới HR.
                  </p>
                </div>
                """
                .formatted(
                        safeName,
                        safeJob,
                        safeRound,
                        safeStart,
                        safeEnd,
                        safeHr,
                        safeDeadline,
                        safeConfirmUrl,
                        safeDeclineUrl,
                        safeDeadline,
                        safeHr);
    }
}
