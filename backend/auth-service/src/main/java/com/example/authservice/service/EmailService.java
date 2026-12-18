package com.example.authservice.service;

public interface EmailService {
    void sendPasswordResetEmail(String toEmail, String resetToken);

    default void sendPasswordResetEmail(String toEmail, String userName, String resetToken) {
        sendPasswordResetEmail(toEmail, resetToken);
    }

    default void sendSecurityNoticeEmail(String toEmail, String subject, String body) {
        // optional no-op for legacy test doubles
    }
}

