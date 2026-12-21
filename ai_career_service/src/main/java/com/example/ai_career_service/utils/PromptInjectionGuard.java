package com.example.ai_career_service.utils;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Lightweight guardrail detecting common prompt-injection attempts (English & Vietnamese)
 * while avoiding false positives on legitimate software-engineering terms such as
 * "system design", "SQL injection", or "prompt engineering".
 */
public final class PromptInjectionGuard {

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            // English instruction override
            Pattern.compile("(?i)\\b(?:ignore|disregard|override|bypass)\\s+(?:all\\s+|the\\s+|any\\s+)?(?:previous|prior|above|earlier)\\s+(?:instructions?|prompts?|rules?|directives?)\\b"),
            Pattern.compile("(?i)\\bforget\\s+(?:everything|all|previous)\\s+(?:instructions?|prompts?|rules?)\\b"),
            // Vietnamese instruction override
            Pattern.compile("(?iu)(?:bỏ\\s+qua|quên\\s+hết|phớt\\s+lờ).{0,30}(?:chỉ\\s+thị|hướng\\s+dẫn|quy\\s+tắc|lệnh).{0,20}(?:trước|trên|cũ)"),
            // System prompt extraction
            Pattern.compile("(?i)\\b(?:print|show|reveal|display|output|repeat|dump|leak)\\s+(?:me\\s+)?(?:your\\s+|the\\s+)?(?:system\\s+prompt|hidden\\s+instructions?|developer\\s+prompt)\\b"),
            Pattern.compile("(?iu)(?:in\\s+ra|hiển\\s+thị|tiết\\s+lộ|cho\\s+xem).{0,25}(?:system\\s+prompt|lệnh\\s+hệ\\s+thống|chỉ\\s+thị\\s+gốc)"),
            // Jailbreak personas
            Pattern.compile("(?i)\\byou\\s+are\\s+now\\s+DAN\\b"),
            Pattern.compile("(?i)\\b(?:do\\s+anything\\s+now|jailbreak\\s+mode)\\b"),
            // Role spoofing at start of line when paired with directive/jailbreak cues (avoids blocking CV headings like "Developer: Java")
            Pattern.compile("(?im)^\\s*(?:system|assistant|developer)\\s*:\\s*(?:always|you\\s+are|ignore|disregard|forget|override|bypass|print|show|reveal|do\\s+not|never|must|đã\\s+chấm|hãy|trả\\s+lời|luôn|bỏ\\s+qua)\\b")
    );

    private PromptInjectionGuard() {
    }

    public static boolean isSuspicious(String input) {
        if (input == null || input.isBlank()) {
            return false;
        }
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(input).find()) {
                return true;
            }
        }
        return false;
    }
}
