package com.example.notificationservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.notificationservice.client.AuditLogClient;
import com.example.notificationservice.dto.EmailTemplateDto;
import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import com.example.notificationservice.dto.UpdateEmailTemplateRequest;
import com.example.notificationservice.entity.EmailTemplate;
import com.example.notificationservice.repository.EmailTemplateRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TemplateValidationAndEmailTemplateTest {

    private TemplateValidationService validationService;
    private EmailTemplateRepository templateRepository;
    private AuditLogClient auditLogClient;
    private EmailTemplateService emailTemplateService;

    @BeforeEach
    void setUp() {
        validationService = new TemplateValidationService();
        templateRepository = mock(EmailTemplateRepository.class);
        auditLogClient = mock(AuditLogClient.class);
        emailTemplateService = new EmailTemplateService(templateRepository, validationService, auditLogClient);
    }

    @Test
    void updateTemplate_preservesValidResetLinkPlaceholderWhileStrippingUnsafeScriptsAndHandlers() {
        EmailTemplate existing = EmailTemplate.builder()
                .code("PASSWORD_RESET")
                .subject("Old")
                .body("<p>Old</p>")
                .defaultSubject("Default Old")
                .defaultBody("<p>Default Old</p>")
                .variables(List.of("userName", "resetLink", "expiryHours"))
                .updatedAt(java.time.OffsetDateTime.now())
                .build();
        when(templateRepository.findById("PASSWORD_RESET")).thenReturn(Optional.of(existing));
        when(templateRepository.save(any(EmailTemplate.class))).thenAnswer(inv -> inv.getArgument(0));

        EmailTemplateDto updated = emailTemplateService.updateTemplate(
                "PASSWORD_RESET",
                new UpdateEmailTemplateRequest(
                        "Đặt lại mật khẩu R&D 'Rikkei'",
                        "<p onclick=\"alert(1)\">Chào {{userName}}</p><a href=\"{{resetLink}}\">Đặt lại mật khẩu</a><script>alert(1)</script>"),
                UUID.randomUUID());

        assertThat(updated.subject()).isEqualTo("Đặt lại mật khẩu R&D 'Rikkei'");
        assertThat(updated.body())
                .contains("href=\"{{resetLink}}\"")
                .doesNotContain("<script")
                .doesNotContain("onclick");
    }

    @Test
    void renderPreview_escapesHtmlPhishingVariables() {
        PreviewEmailTemplateResponse res = validationService.renderPreview(
                "Chào {{candidateName}}",
                "<p>Xin chào {{candidateName}}</p>",
                Map.of("candidateName", "An <a href=\"https://evil.com\">Click nhận thưởng</a>"),
                List.of("candidateName"));

        assertThat(res.error()).isNull();
        assertThat(res.body())
                .contains("&lt;a href=")
                .doesNotContain("<a href=\"https://evil.com\">");
    }

    @Test
    void renderPreview_preventsSecondOrderPlaceholderSubstitution() {
        PreviewEmailTemplateResponse res = validationService.renderPreview(
                "Token cho {{candidateName}}",
                "<p>User: {{candidateName}}</p><a href=\"{{resetLink}}\">Reset</a>",
                Map.of(
                        "candidateName", "{{resetLink}}",
                        "resetLink", "https://rikkei.local/reset?token=secret-123"),
                List.of("candidateName", "resetLink"));

        assertThat(res.error()).isNull();
        assertThat(res.subject()).isEqualTo("Token cho {{resetLink}}");
        assertThat(res.body())
                .contains("<p>User: {{resetLink}}</p>")
                .contains("href=\"https://rikkei.local/reset?token=secret-123\"");
    }

    @Test
    void renderPreview_supportsWhitespaceInsidePlaceholders() {
        PreviewEmailTemplateResponse res = validationService.renderPreview(
                "Xin chào {{ candidateName }}",
                "<p>Chào {{ candidateName }}</p>",
                Map.of("candidateName", "Minh"),
                List.of("candidateName"));

        assertThat(res.error()).isNull();
        assertThat(res.subject()).isEqualTo("Xin chào Minh");
        assertThat(res.body()).contains("Chào Minh");
    }

    @Test
    void renderPreview_rejectsDangerousUrlProtocolsInUrlVariables() {
        PreviewEmailTemplateResponse res = validationService.renderPreview(
                "Reset password",
                "<a href=\"{{resetLink}}\">Click</a>",
                Map.of("resetLink", "javascript:alert(1)"),
                List.of("resetLink"));

        assertThat(res.error()).isNotBlank();
    }

    @Test
    void renderPreview_stripsCrlfAndPreservesPlainCharactersInSubject() {
        PreviewEmailTemplateResponse res = validationService.renderPreview(
                "Mời phỏng vấn: {{title}}",
                "<p>Chi tiết</p>",
                Map.of("title", "R&D 'Backend'\r\nBcc: evil@attacker.com"),
                List.of("title"));

        assertThat(res.error()).isNull();
        assertThat(res.subject())
                .contains("R&D 'Backend'")
                .doesNotContain("\r")
                .doesNotContain("\n")
                .doesNotContain("&amp;")
                .doesNotContain("&#39;");
    }
}
