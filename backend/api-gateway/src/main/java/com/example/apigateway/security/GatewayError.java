package com.example.apigateway.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import jakarta.servlet.http.HttpServletResponse;

public record GatewayError(
        boolean success,
        int statusCode,
        String message,
        Object data,
        String timestamp
) {
    public static GatewayError of(int statusCode, String message) {
        return new GatewayError(
                false,
                statusCode,
                message,
                null,
                Instant.now().toString()
        );
    }

    public static void write(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        GatewayError error = GatewayError.of(status, message);
        response.getWriter().write(error.toJson());
    }

    public String toJson() {
        return "{\"success\":false,\"statusCode\":%d,\"message\":\"%s\",\"data\":null,\"timestamp\":\"%s\"}"
                .formatted(statusCode, escapeJson(message), timestamp);
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
