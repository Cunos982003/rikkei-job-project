package com.example.notificationservice.service;

import com.example.notificationservice.client.AuditLogClient;
import com.example.notificationservice.dto.EmailTemplateDto;
import com.example.notificationservice.dto.PreviewEmailTemplateRequest;
import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import com.example.notificationservice.dto.UpdateEmailTemplateRequest;
import com.example.notificationservice.entity.EmailTemplate;
import com.example.notificationservice.repository.EmailTemplateRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
public class EmailTemplateService {

    private final EmailTemplateRepository templateRepository;
    private final TemplateValidationService validationService;
    private final AuditLogClient auditLogClient;

    public EmailTemplateService(
            EmailTemplateRepository templateRepository,
            TemplateValidationService validationService,
            AuditLogClient auditLogClient) {
        this.templateRepository = templateRepository;
        this.validationService = validationService;
        this.auditLogClient = auditLogClient;
    }

    @Transactional(readOnly = true)
    public List<EmailTemplateDto> getAllTemplates() {
        return templateRepository.findAll().stream()
                .map(EmailTemplateDto::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<EmailTemplateDto> getTemplate(String code) {
        return templateRepository.findById(code.toUpperCase())
                .map(EmailTemplateDto::from);
    }

    @Transactional
    public EmailTemplateDto updateTemplate(String code, UpdateEmailTemplateRequest request, UUID actorId) {
        String upperCode = code.toUpperCase();
        EmailTemplate template = templateRepository.findById(upperCode)
                .orElseThrow(() -> new IllegalArgumentException("Template không tồn tại: " + code));

        // Validate variables in both subject and body
        TemplateValidationService.ValidationResult subjectValidation = validationService.validateVariables(
                request.subject(), template.getVariables());
        if (!subjectValidation.valid()) {
            throw new IllegalArgumentException(String.join("; ", subjectValidation.errors()));
        }
        TemplateValidationService.ValidationResult validation = validationService.validateVariables(
                request.body(), template.getVariables());
        if (!validation.valid()) {
            throw new IllegalArgumentException(String.join("; ", validation.errors()));
        }

        // Sanitize Subject & HTML Body safely while preserving valid {{var}} placeholders
        String safeSubject = validationService.sanitizeTemplateSubject(request.subject());
        String safeBody = validationService.sanitizeTemplateBody(request.body());

        // Store old values for audit
        String oldSubject = template.getSubject();
        String oldBody = template.getBody();

        template.setSubject(safeSubject);
        template.setBody(safeBody);
        template.setUpdatedBy(actorId);
        template.setUpdatedAt(OffsetDateTime.now());

        template = templateRepository.save(template);
        log.info("Đã cập nhật email template code={} by={}", upperCode, actorId);

        // Audit log
        auditLogClient.recordEvent(
                java.util.UUID.randomUUID(),
                "notification-service",
                "ADMIN",
                actorId,
                "EMAIL_TEMPLATE_UPDATED",
                "EMAIL_TEMPLATE",
                null,
                null,
                OffsetDateTime.now(),
                Map.of(
                        "templateCode", upperCode,
                        "oldSubject", oldSubject,
                        "newSubject", safeSubject,
                        "changedFields", List.of("subject", "body")
                )
        );

        return EmailTemplateDto.from(template);
    }

    @Transactional(readOnly = true)
    public PreviewEmailTemplateResponse previewTemplate(String code, PreviewEmailTemplateRequest request) {
        String upperCode = code.toUpperCase();
        EmailTemplate template = templateRepository.findById(upperCode)
                .orElseThrow(() -> new IllegalArgumentException("Template không tồn tại: " + code));

        return validationService.renderPreview(
                template.getSubject(),
                template.getBody(),
                request.variables(),
                template.getVariables()
        );
    }

    @Transactional(readOnly = true)
    public PreviewEmailTemplateResponse renderForSending(String code, Map<String, String> variables) {
        String upperCode = code.toUpperCase();
        EmailTemplate template = templateRepository.findById(upperCode)
                .orElseThrow(() -> new IllegalArgumentException("Template không tồn tại: " + code));

        Map<String, String> safeVars = variables != null ? variables : Map.of();
        try {
            PreviewEmailTemplateResponse rendered = validationService.renderPreview(
                    template.getSubject(),
                    template.getBody(),
                    safeVars,
                    template.getVariables()
            );
            if (rendered != null && rendered.error() == null) {
                return rendered;
            }
            log.warn("Email template {} render lỗi ({}), fallback về bản mặc định",
                    upperCode, rendered != null ? rendered.error() : "null");
        } catch (Exception ex) {
            log.warn("Email template {} render exception ({}), fallback về bản mặc định",
                    upperCode, ex.getMessage());
        }

        return validationService.renderPreview(
                template.getDefaultSubject(),
                template.getDefaultBody(),
                safeVars,
                template.getVariables()
        );
    }

    @Transactional
    public EmailTemplateDto resetTemplate(String code, UUID actorId) {
        String upperCode = code.toUpperCase();
        EmailTemplate template = templateRepository.findById(upperCode)
                .orElseThrow(() -> new IllegalArgumentException("Template không tồn tại: " + code));

        // Check if already at default
        if (template.getSubject().equals(template.getDefaultSubject())
                && template.getBody().equals(template.getDefaultBody())) {
            log.info("Template {} đã ở trạng thái mặc định, vẫn ghi audit", upperCode);
        }

        String oldSubject = template.getSubject();
        String oldBody = template.getBody();

        template.setSubject(template.getDefaultSubject());
        template.setBody(template.getDefaultBody());
        template.setUpdatedBy(actorId);
        template.setUpdatedAt(OffsetDateTime.now());

        template = templateRepository.save(template);
        log.info("Đã khôi phục email template code={} về mặc định by={}", upperCode, actorId);

        // Audit log
        auditLogClient.recordEvent(
                java.util.UUID.randomUUID(),
                "notification-service",
                "ADMIN",
                actorId,
                "EMAIL_TEMPLATE_UPDATED",
                "EMAIL_TEMPLATE",
                null,
                null,
                OffsetDateTime.now(),
                Map.of(
                        "templateCode", upperCode,
                        "oldSubject", oldSubject,
                        "newSubject", template.getDefaultSubject(),
                        "action", "RESET_TO_DEFAULT",
                        "changedFields", List.of("subject", "body")
                )
        );

        return EmailTemplateDto.from(template);
    }
}