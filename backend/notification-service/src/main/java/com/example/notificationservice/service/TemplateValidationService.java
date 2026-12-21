package com.example.notificationservice.service;

import com.example.notificationservice.dto.PreviewEmailTemplateRequest;
import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import lombok.extern.slf4j.Slf4j;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TemplateValidationService {

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{([^}]+)\\}\\}");
    private static final PolicyFactory SANITIZER = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "b", "em", "i", "u", "a", "ul", "ol", "li", "div", "span", "h1", "h2", "h3", "h4", "h5", "h6")
            .allowAttributes("href").onElements("a")
            .allowAttributes("style", "class").onElements("p", "div", "span", "strong", "em", "a")
            .allowUrlProtocols("https", "http", "mailto")
            .toFactory();

    public record ValidationResult(
            boolean valid,
            List<String> errors,
            Set<String> foundVariables
    ) {}

    public ValidationResult validateVariables(String body, List<String> allowedVariables) {
        List<String> errors = new ArrayList<>();
        Set<String> foundVariables = new HashSet<>();
        Set<String> allowedSet = new HashSet<>(allowedVariables);

        if (body == null) {
            return new ValidationResult(false, List.of("Body không được null"), foundVariables);
        }

        Matcher matcher = VARIABLE_PATTERN.matcher(body);
        while (matcher.find()) {
            String var = matcher.group(1).trim();
            foundVariables.add(var);
            if (!allowedSet.contains(var)) {
                errors.add("Biến không hợp lệ: " + var + " (cho phép: " + String.join(", ", allowedVariables) + ")");
            }
        }

        return new ValidationResult(errors.isEmpty(), errors, foundVariables);
    }

    public String sanitizeHtml(String html) {
        if (html == null) return "";
        String sanitized = SANITIZER.sanitize(html);
        // Additional check for script tags and event handlers that might slip through
        if (sanitized.toLowerCase().contains("<script")
                || sanitized.toLowerCase().contains("onerror")
                || sanitized.toLowerCase().contains("onload")
                || sanitized.toLowerCase().contains("onclick")
                || sanitized.toLowerCase().contains("onmouseover")) {
            throw new IllegalArgumentException("HTML chứa nội dung không an toàn (script/event handlers)");
        }
        return sanitized;
    }

    public PreviewEmailTemplateResponse renderPreview(
            String subject,
            String body,
            Map<String, String> variables,
            List<String> allowedVariables
    ) {
        try {
            // Validate variables in both subject and body
            ValidationResult subjectValidation = validateVariables(subject != null ? subject : "", allowedVariables);
            if (!subjectValidation.valid()) {
                return PreviewEmailTemplateResponse.builder()
                        .subject(subject)
                        .body(body)
                        .error(String.join("; ", subjectValidation.errors()))
                        .build();
            }
            ValidationResult validation = validateVariables(body, allowedVariables);
            if (!validation.valid()) {
                return PreviewEmailTemplateResponse.builder()
                        .subject(subject)
                        .body(body)
                        .error(String.join("; ", validation.errors()))
                        .build();
            }

            // Ensure template itself has no unsafe script/event handlers
            sanitizeHtml(body);
            sanitizeHtml(subject);

            // Replace variables first, then sanitize the rendered HTML so {{var}} in text/href is not mangled
            String renderedSubject = replaceVariables(subject, variables);
            String renderedBody = sanitizeHtml(replaceVariables(body, variables));

            return PreviewEmailTemplateResponse.builder()
                    .subject(renderedSubject)
                    .body(renderedBody)
                    .error(null)
                    .build();

        } catch (IllegalArgumentException ex) {
            return PreviewEmailTemplateResponse.builder()
                    .subject(subject)
                    .body(body)
                    .error(ex.getMessage())
                    .build();
        }
    }

    private String replaceVariables(String template, Map<String, String> variables) {
        if (template == null || variables == null) return template;
        String result = template;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            String value = entry.getValue() != null ? entry.getValue() : "";
            result = result.replace("{{" + entry.getKey() + "}}", value);
        }
        return result;
    }
}