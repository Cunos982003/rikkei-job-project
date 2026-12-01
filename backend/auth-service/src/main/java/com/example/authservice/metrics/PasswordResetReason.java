package com.example.authservice.metrics;

import com.example.authservice.exception.ErrorCode;

public enum PasswordResetReason {
    NONE("none"),
    INVALID_TOKEN("invalid_token"),
    EXPIRED_TOKEN("expired_token"),
    ALREADY_USED("already_used"),
    WEAK_PASSWORD("weak_password"),
    USER_NOT_FOUND("user_not_found"),
    VALIDATION_ERROR("validation_error"),
    INTERNAL_ERROR("internal_error");

    private final String value;

    PasswordResetReason(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static PasswordResetReason fromErrorCode(ErrorCode errorCode) {
        if (errorCode == null) {
            return INTERNAL_ERROR;
        }
        return switch (errorCode) {
            case RESET_TOKEN_EXPIRED -> EXPIRED_TOKEN;
            case RESET_TOKEN_ALREADY_USED -> ALREADY_USED;
            case RESET_TOKEN_INVALID -> INVALID_TOKEN;
            case INVALID_CREDENTIALS -> WEAK_PASSWORD;
            default -> INTERNAL_ERROR;
        };
    }
}
