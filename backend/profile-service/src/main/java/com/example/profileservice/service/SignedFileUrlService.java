package com.example.profileservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * Generates and verifies short-lived HMAC-SHA256 signed URLs for local/MinIO file downloads.
 */
@Service
public class SignedFileUrlService {

    public static final long DEFAULT_TTL_SECONDS = 900L; // 15 minutes
    private static final String HMAC_ALG = "HmacSHA256";

    private final byte[] secretBytes;

    public SignedFileUrlService(
            @Value("${app.jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}") String secret) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String createSignedUrl(String relativePath, long ttlSeconds) {
        long effectiveTtl = ttlSeconds > 0 ? ttlSeconds : DEFAULT_TTL_SECONDS;
        long exp = Instant.now().getEpochSecond() + effectiveTtl;
        String normalizedPath = normalizePath(relativePath);
        String sig = sign(normalizedPath, exp);
        String prefix = normalizedPath.startsWith("/api/v1/files/") ? normalizedPath : "/api/v1/files/" + normalizedPath;
        return prefix + "?exp=" + exp + "&sig=" + sig;
    }

    public boolean isValidSignature(String storedPath, Long exp, String sig) {
        if (storedPath == null || storedPath.isBlank() || exp == null || sig == null || sig.isBlank()) {
            return false;
        }
        if (Instant.now().getEpochSecond() > exp) {
            return false;
        }
        String normalized = normalizePath(storedPath);
        String expected = sign(normalized, exp);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    private String normalizePath(String path) {
        String p = path.trim();
        if (p.startsWith("/api/v1/files/")) {
            p = p.substring("/api/v1/files/".length());
        } else if (p.startsWith("/files/")) {
            p = p.substring("/files/".length());
        } else if (p.startsWith("/")) {
            p = p.substring(1);
        }
        return p;
    }

    private String sign(String normalizedPath, long exp) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALG));
            byte[] raw = mac.doFinal((normalizedPath + "|" + exp).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot compute file URL signature", e);
        }
    }
}
