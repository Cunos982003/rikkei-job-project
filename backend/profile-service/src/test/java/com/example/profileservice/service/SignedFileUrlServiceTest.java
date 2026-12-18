package com.example.profileservice.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SignedFileUrlServiceTest {

    private final SignedFileUrlService service = new SignedFileUrlService("test-secret-key-for-hmac-sha256-signing");

    @Test
    void validSignedUrl_passesVerification() {
        String signedUrl = service.createSignedUrl("/api/v1/files/1234.pdf", 300);
        String query = signedUrl.substring(signedUrl.indexOf('?') + 1);
        Long exp = null;
        String sig = null;
        for (String part : query.split("&")) {
            if (part.startsWith("exp=")) exp = Long.parseLong(part.substring(4));
            if (part.startsWith("sig=")) sig = part.substring(4);
        }

        assertThat(service.isValidSignature("1234.pdf", exp, sig)).isTrue();
        assertThat(service.isValidSignature("other.pdf", exp, sig)).isFalse();
        assertThat(service.isValidSignature("1234.pdf", exp != null ? exp + 1 : 0L, sig)).isFalse();
    }

    @Test
    void expiredSignedUrl_failsVerification() {
        String signedUrl = service.createSignedUrl("1234.pdf", 1);
        String query = signedUrl.substring(signedUrl.indexOf('?') + 1);
        String sig = query.split("&")[1].substring(4);

        assertThat(service.isValidSignature("1234.pdf", 1000L, sig)).isFalse();
    }
}
