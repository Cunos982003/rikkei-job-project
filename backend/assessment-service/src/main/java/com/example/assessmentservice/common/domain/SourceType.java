package com.example.assessmentservice.common.domain;

import java.util.Arrays;
import java.util.Objects;

public enum SourceType {
    LMS("LMS"),
    EXAM("EXAM"),
    INTERNSHIP("INTERNSHIP"),
    MENTOR("MENTOR"),
    SELF("SELF");

    private final String value;

    SourceType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static SourceType of(String value) {
        return Arrays.stream(values())
            .filter(v -> v.value.equalsIgnoreCase(value))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Invalid source type: " + value));
    }

    /**
     * Chuẩn hóa tên nguồn để đối chiếu với bảng trọng số {@code score_weights}:
     * dữ liệu đồng bộ từ hệ thống quản lý thực tập ({@code PM}) dùng chung trọng số {@code INTERNSHIP}.
     */
    public static String normalizeWeightSource(String rawSource) {
        if (rawSource == null || rawSource.isBlank()) {
            return "";
        }
        String upper = rawSource.trim().toUpperCase(java.util.Locale.ROOT);
        if ("PM".equals(upper)) {
            return INTERNSHIP.value;
        }
        return upper;
    }

    @Override
    public String toString() {
        return value;
    }
}