package com.example.ai_career_service.utils;

import java.util.regex.Pattern;

/**
 * Masks personal identifiable information (PII) before sending prompts to external AI models
 * and before persisting prompt_masked into ai_logs.
 */
public final class AiPiiMasker {

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");

    // 12-digit Vietnamese citizen ID (CCCD), bounded so UUID segments or longer numbers are not matched.
    private static final Pattern CCCD_PATTERN = Pattern.compile(
            "(?<![\\dA-Za-z-])\\d{12}(?![\\dA-Za-z-])");

    // Vietnamese mobile numbers: 0xx..., +84xx..., 84xx... with optional separators (space, dot, hyphen).
    private static final Pattern VN_PHONE_PATTERN = Pattern.compile(
            "(?<![\\dA-Za-z-])(?:\\+?84|0)[.\\s-]?(?:3[2-9]|5[25689]|7[06-9]|8[1-9]|9[0-9])(?:[.\\s-]?\\d){7}(?![\\dA-Za-z-])");

    private AiPiiMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String result = EMAIL_PATTERN.matcher(input).replaceAll("[EMAIL]");
        result = CCCD_PATTERN.matcher(result).replaceAll("[ID]");
        result = VN_PHONE_PATTERN.matcher(result).replaceAll("[PHONE]");
        return result;
    }
}
