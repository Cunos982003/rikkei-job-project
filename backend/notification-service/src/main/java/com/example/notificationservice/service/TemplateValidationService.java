package com.example.notificationservice.service;

import com.example.notificationservice.dto.PreviewEmailTemplateResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Slf4j
@Service
public class TemplateValidationService {

    private static final Pattern RAW_BRACE_PATTERN = Pattern.compile("\\{\\{([^}]*)\\}\\}");
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*\\}\\}");
    private static final Pattern HREF_ATTR_VARIABLE_PATTERN = Pattern.compile(
            "(?is)(href\\s*=\\s*[\"'])\\s*\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*\\}\\}(\\s*[\"'])");
    private static final Pattern UNSAFE_ATTR_PREFIX_PATTERN = Pattern.compile(
            "(?is)(?:href|src)\\s*=\\s*[\"']\\s*(?:javascript|data|vbscript)\\s*:");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final String URL_SENTINEL_PREFIX = "https://template-placeholder.invalid/TPL_URL_";
    private static final String TEXT_SENTINEL_PREFIX = "__TPL_TEXT_VAR_";
    private static final Pattern RESTORE_URL_SENTINEL = Pattern.compile(
            Pattern.quote(URL_SENTINEL_PREFIX) + "([A-Za-z0-9_-]+)");
    private static final Pattern RESTORE_TEXT_SENTINEL = Pattern.compile(
            Pattern.quote(TEXT_SENTINEL_PREFIX) + "([A-Za-z0-9_-]+)__");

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
        Set<String> allowedSet = allowedVariables != null ? new HashSet<>(allowedVariables) : Set.of();

        if (body == null) {
            return new ValidationResult(false, List.of("Body không được null"), foundVariables);
        }

        Matcher matcher = RAW_BRACE_PATTERN.matcher(body);
        while (matcher.find()) {
            String var = matcher.group(1).trim();
            if (var.isEmpty() || !var.matches("[a-zA-Z0-9_.-]+")) {
                errors.add("Cú pháp biến không hợp lệ: {{" + matcher.group(1) + "}}");
                continue;
            }
            foundVariables.add(var);
            if (!allowedSet.contains(var)) {
                errors.add("Biến không hợp lệ: " + var + " (cho phép: " + String.join(", ", allowedSet) + ")");
            }
        }

        return new ValidationResult(errors.isEmpty(), errors, foundVariables);
    }

    public String sanitizeTemplateSubject(String subject) {
        if (subject == null) {
            return "";
        }
        String singleLine = subject.replaceAll("[\\r\\n]+", " ").trim();
        if (HTML_TAG_PATTERN.matcher(singleLine).find()
                || UNSAFE_ATTR_PREFIX_PATTERN.matcher(singleLine).find()) {
            throw new IllegalArgumentException("Tiêu đề email không được chứa thẻ HTML hoặc nội dung nguy hiểm");
        }
        return singleLine;
    }

    public String sanitizeTemplateBody(String body) {
        if (body == null) {
            return "";
        }
        if (UNSAFE_ATTR_PREFIX_PATTERN.matcher(body).find()) {
            throw new IllegalArgumentException("HTML chứa liên kết giao thức không an toàn");
        }

        StringBuilder withUrlSentinels = new StringBuilder();
        Matcher hrefMatcher = HREF_ATTR_VARIABLE_PATTERN.matcher(body);
        while (hrefMatcher.find()) {
            String token = encodeToken(hrefMatcher.group(2).trim());
            hrefMatcher.appendReplacement(
                    withUrlSentinels,
                    Matcher.quoteReplacement(hrefMatcher.group(1) + URL_SENTINEL_PREFIX + token + hrefMatcher.group(3)));
        }
        hrefMatcher.appendTail(withUrlSentinels);

        StringBuilder withAllSentinels = new StringBuilder();
        Matcher textVarMatcher = VARIABLE_PATTERN.matcher(withUrlSentinels.toString());
        while (textVarMatcher.find()) {
            String token = encodeToken(textVarMatcher.group(1).trim());
            textVarMatcher.appendReplacement(
                    withAllSentinels,
                    Matcher.quoteReplacement(TEXT_SENTINEL_PREFIX + token + "__"));
        }
        textVarMatcher.appendTail(withAllSentinels);

        String sanitized = sanitizeHtml(withAllSentinels.toString());

        StringBuffer restoredUrls = new StringBuffer();
        Matcher restoreHref = RESTORE_URL_SENTINEL.matcher(sanitized);
        while (restoreHref.find()) {
            String varName = decodeToken(restoreHref.group(1));
            restoreHref.appendReplacement(restoredUrls, Matcher.quoteReplacement("{{" + varName + "}}"));
        }
        restoreHref.appendTail(restoredUrls);

        StringBuffer restoredAll = new StringBuffer();
        Matcher restoreText = RESTORE_TEXT_SENTINEL.matcher(restoredUrls.toString());
        while (restoreText.find()) {
            String varName = decodeToken(restoreText.group(1));
            restoreText.appendReplacement(restoredAll, Matcher.quoteReplacement("{{" + varName + "}}"));
        }
        restoreText.appendTail(restoredAll);

        return restoredAll.toString();
    }

    public String sanitizeHtml(String html) {
        if (html == null) {
            return "";
        }
        String sanitized = SANITIZER.sanitize(html);
        String lower = sanitized.toLowerCase(Locale.ROOT);
        if (lower.contains("<script")
                || lower.contains("onerror")
                || lower.contains("onload")
                || lower.contains("onclick")
                || lower.contains("onmouseover")) {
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

            String safeSubjectTemplate = sanitizeTemplateSubject(subject);
            String safeBodyTemplate = sanitizeTemplateBody(body);

            Map<String, String> safeVars = variables != null ? variables : Map.of();
            String renderedSubject = renderSubjectSinglePass(safeSubjectTemplate, safeVars);
            String renderedBody = renderBodySinglePass(safeBodyTemplate, safeVars);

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

    private String renderSubjectSinglePass(String subjectTemplate, Map<String, String> variables) {
        Matcher matcher = VARIABLE_PATTERN.matcher(subjectTemplate);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1).trim();
            String raw = variables.getOrDefault(key, "");
            String sanitizedValue = raw != null ? raw.replaceAll("[\\r\\n]+", " ") : "";
            matcher.appendReplacement(out, Matcher.quoteReplacement(sanitizedValue));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String renderBodySinglePass(String bodyTemplate, Map<String, String> variables) {
        Matcher matcher = VARIABLE_PATTERN.matcher(bodyTemplate);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1).trim();
            String raw = variables.getOrDefault(key, "");
            String value = raw != null ? raw : "";

            String before = bodyTemplate.substring(0, matcher.start());
            if (isInsideHrefAttribute(before)) {
                String trimmedUrl = value.trim();
                if (!isAllowedUrl(trimmedUrl)) {
                    throw new IllegalArgumentException("Liên kết không hợp lệ cho biến " + key + " (chỉ hỗ trợ http/https/mailto)");
                }
                matcher.appendReplacement(out, Matcher.quoteReplacement(HtmlUtils.htmlEscape(trimmedUrl)));
            } else {
                matcher.appendReplacement(out, Matcher.quoteReplacement(HtmlUtils.htmlEscape(value)));
            }
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static boolean isInsideHrefAttribute(String beforeText) {
        int lastQuote = Math.max(beforeText.lastIndexOf('"'), beforeText.lastIndexOf('\''));
        if (lastQuote < 0) {
            return false;
        }
        String tail = beforeText.substring(lastQuote + 1);
        if (!tail.isBlank()) {
            return false;
        }
        int lookbackStart = Math.max(0, lastQuote - 32);
        String attrSegment = beforeText.substring(lookbackStart, lastQuote);
        return attrSegment.matches("(?is).*\\bhref\\s*=\\s*$");
    }

    private static boolean isAllowedUrl(String url) {
        if (url.isEmpty()) {
            return true;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://")
                || lower.startsWith("http://")
                || lower.startsWith("mailto:")
                || url.startsWith("/");
    }

    private static String encodeToken(String varName) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(varName.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeToken(String encoded) {
        return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
    }
}
