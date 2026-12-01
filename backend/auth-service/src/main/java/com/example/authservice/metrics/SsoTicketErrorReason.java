package com.example.authservice.metrics;

import com.example.authservice.exception.ErrorCode;

public enum SsoTicketErrorReason {
    EXPIRED("expired"),
    BAD_SIGNATURE("bad_signature"),
    LMS_UNREACHABLE("lms_unreachable");

    private final String value;

    SsoTicketErrorReason(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static SsoTicketErrorReason fromErrorCode(ErrorCode errorCode) {
        if (errorCode == null) {
            return BAD_SIGNATURE;
        }
        return switch (errorCode) {
            case TICKET_EXPIRED -> EXPIRED;
            case EXTERNAL_UNAVAILABLE, LMS_ERROR -> LMS_UNREACHABLE;
            case TICKET_INVALID, TICKET_ALREADY_USED, LMS_UNAUTHORIZED, INVALID_ROLE -> BAD_SIGNATURE;
            default -> BAD_SIGNATURE;
        };
    }
}
