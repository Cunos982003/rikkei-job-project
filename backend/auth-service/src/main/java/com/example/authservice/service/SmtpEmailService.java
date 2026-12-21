package com.example.authservice.service;

import com.example.authservice.client.NotificationTemplateClient;
import com.example.authservice.entity.User;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.metrics.EmailMetrics;
import com.example.authservice.repository.UserRepository;
import jakarta.mail.internet.MimeMessage;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class SmtpEmailService implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String fromEmail;
    private final String resetUrl;
    private final boolean simulateLocal;
    private final boolean emailEnabled;
    private EmailMetrics emailMetrics;
    private NotificationTemplateClient notificationTemplateClient;
    private UserRepository userRepository;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("authAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired(required = false)
    public void setEmailMetrics(EmailMetrics emailMetrics) {
        this.emailMetrics = emailMetrics;
    }

    @Autowired(required = false)
    public void setNotificationTemplateClient(NotificationTemplateClient notificationTemplateClient) {
        this.notificationTemplateClient = notificationTemplateClient;
    }

    @Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public SmtpEmailService(
        ObjectProvider<JavaMailSender> mailSenderProvider,
        @Value("${app.mail.from:no-reply@rikkei-jobs.vn}") String fromEmail,
        @Value("${app.mail.reset-url:http://localhost:5173/reset-password}") String resetUrl,
        @Value("${app.mail.simulate-local:true}") boolean simulateLocal,
        @Value("${app.mail.enabled:true}") boolean emailEnabled
    ) {
        this.mailSenderProvider = mailSenderProvider;
        this.fromEmail = fromEmail;
        this.resetUrl = resetUrl;
        this.simulateLocal = simulateLocal;
        this.emailEnabled = emailEnabled;
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetToken) {
        sendPasswordResetEmail(toEmail, null, resetToken);
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String userName, String resetToken) {
        String normalizedBaseUrl = resetUrl != null ? resetUrl.trim().replaceAll("/+$", "") : "";
        String resetLink = normalizedBaseUrl + "?token=" + resetToken;
        String resolvedName = userName;
        if ((resolvedName == null || resolvedName.isBlank()) && userRepository != null && toEmail != null && !toEmail.isBlank()) {
            try {
                resolvedName = userRepository.findByEmailIgnoreCase(toEmail.trim())
                        .map(User::getFullName)
                        .orElse(null);
            } catch (Exception ignored) {
            }
        }
        String displayName = (resolvedName != null && !resolvedName.isBlank()) ? resolvedName.trim() : (toEmail != null ? toEmail : "bạn");
        log.info("[PASSWORD RESET] Yêu cầu đặt lại mật khẩu đã được khởi tạo cho tài khoản email.");

        if (simulateLocal || !emailEnabled) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(EmailMetrics.EmailTemplate.PASSWORD_RESET);
            }
            log.info("[DEV MOCK] Bypassing SMTP mail delivery (simulate-local={}, email-enabled={}).", simulateLocal, emailEnabled);
            return;
        }

        String subject = "Rikkei Jobs - Yêu cầu đặt lại mật khẩu";
        String textContent = "Xin chào " + displayName + ",\n\n"
            + "Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản Rikkei Jobs của bạn.\n"
            + "Vui lòng mở đường dẫn bên dưới để đặt mật khẩu mới:\n\n"
            + resetLink + "\n\n"
            + "Liên kết này có hiệu lực trong 30 phút và chỉ sử dụng được một lần.\n"
            + "Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email.\n";

        String htmlContent = "<div style=\"font-family:Arial,sans-serif;max-width:560px;margin:0 auto;padding:24px;border:1px solid #e5e7eb;border-radius:12px;color:#111827;\">"
            + "<h2 style=\"margin:0 0 12px;color:#dc2626;\">Rikkei Jobs — Đặt lại mật khẩu</h2>"
            + "<p style=\"margin:0 0 16px;line-height:1.6;\">Xin chào <strong>" + displayName + "</strong>, chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản của bạn.</p>"
            + "<p style=\"margin:0 0 20px;\">"
            + "<a href=\"" + resetLink + "\" style=\"display:inline-block;padding:12px 20px;background:#dc2626;color:#ffffff;text-decoration:none;border-radius:8px;font-weight:600;\">Đặt lại mật khẩu</a>"
            + "</p>"
            + "<p style=\"margin:0 0 8px;font-size:13px;color:#4b5563;\">Nếu nút không hoạt động, hãy sao chép đường dẫn sau vào trình duyệt:</p>"
            + "<p style=\"margin:0 0 16px;font-size:13px;word-break:break-all;\"><a href=\"" + resetLink + "\">" + resetLink + "</a></p>"
            + "<p style=\"margin:0;font-size:12px;color:#6b7280;\">Liên kết có hiệu lực trong 30 phút và chỉ sử dụng 1 lần. Nếu bạn không yêu cầu, vui lòng bỏ qua email này.</p>"
            + "</div>";

        if (notificationTemplateClient != null) {
            var renderedOpt = notificationTemplateClient.render(
                    "PASSWORD_RESET",
                    java.util.Map.of(
                            "userName", displayName,
                            "resetLink", resetLink,
                            "expiryHours", "0.5",
                            "appName", "Rikkei Jobs"
                    )
            );
            if (renderedOpt.isPresent()) {
                subject = renderedOpt.get().subject();
                htmlContent = renderedOpt.get().body();
                textContent = htmlContent.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
            }
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(EmailMetrics.EmailTemplate.PASSWORD_RESET);
            }
            log.error("JavaMailSender is not configured. Cannot send password reset email to recipient {}",
                    EmailMetrics.maskEmail(toEmail));
            throw new SsoException(
                ErrorCode.MAIL_DELIVERY_FAILED,
                "Mail service is not configured. Please contact system administrator."
            );
        }

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            if (mimeMessage != null) {
                MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
                helper.setFrom(fromEmail);
                helper.setTo(toEmail);
                helper.setSubject(subject);
                helper.setText(textContent, htmlContent);
                if (emailMetrics != null) {
                    emailMetrics.execute(EmailMetrics.EmailTemplate.PASSWORD_RESET, () -> mailSender.send(mimeMessage));
                } else {
                    mailSender.send(mimeMessage);
                }
            } else {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromEmail);
                message.setTo(toEmail);
                message.setSubject(subject);
                message.setText(textContent);
                if (emailMetrics != null) {
                    emailMetrics.execute(EmailMetrics.EmailTemplate.PASSWORD_RESET, () -> mailSender.send(message));
                } else {
                    mailSender.send(message);
                }
            }
            log.info("Password reset email successfully sent to {}", EmailMetrics.maskEmail(toEmail));
        } catch (Exception ex) {
            log.error("Failed to deliver password reset email via SMTP to {}: [{}] {}",
                    EmailMetrics.maskEmail(toEmail), ex.getClass().getSimpleName(), EmailMetrics.sanitizeMessage(ex.getMessage()));
            throw new SsoException(
                ErrorCode.MAIL_DELIVERY_FAILED,
                "Unable to deliver password reset email due to mail service error. Please try again later.",
                ex
            );
        }
    }

    @Override
    public void sendSecurityNoticeEmail(String toEmail, String subject, String body) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        if (simulateLocal || !emailEnabled) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(EmailMetrics.EmailTemplate.ADMIN_ACCOUNT);
            }
            log.info("[DEV MOCK] Bypassing SMTP security notice email to {} (simulate-local={}, email-enabled={}).",
                    EmailMetrics.maskEmail(toEmail), simulateLocal, emailEnabled);
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(EmailMetrics.EmailTemplate.ADMIN_ACCOUNT);
            }
            return;
        }
        Runnable task = AsyncContextSupport.wrap(() -> {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromEmail);
                msg.setTo(toEmail);
                msg.setSubject(subject);
                msg.setText(body);
                if (emailMetrics != null) {
                    emailMetrics.execute(EmailMetrics.EmailTemplate.ADMIN_ACCOUNT, () -> mailSender.send(msg));
                } else {
                    mailSender.send(msg);
                }
            } catch (Exception ex) {
                log.warn("Failed to deliver security notice email to {}: [{}] {}",
                        EmailMetrics.maskEmail(toEmail),
                        ex.getClass().getSimpleName(),
                        EmailMetrics.sanitizeMessage(ex.getMessage()));
            }
        });
        if (asyncExecutor != null) {
            CompletableFuture.runAsync(task, asyncExecutor);
        } else {
            CompletableFuture.runAsync(task);
        }
    }
}
