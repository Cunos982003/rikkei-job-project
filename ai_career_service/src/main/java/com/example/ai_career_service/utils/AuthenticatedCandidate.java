package com.example.ai_career_service.utils;

import java.security.Principal;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

public final class AuthenticatedCandidate {

    private AuthenticatedCandidate() {
    }

    public static UUID requireUserId(Principal principal) {
        return requireUserId(principal, null, null);
    }

    public static UUID requireUserId(Principal principal, String headerUserId, String headerRole) {
        if (principal instanceof Authentication auth) {
            if (!auth.isAuthenticated()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập tài khoản ứng viên");
            }
            boolean isCandidate = auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .anyMatch(role -> "ROLE_CANDIDATE".equalsIgnoreCase(role));
            if (!isCandidate) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chức năng này chỉ dành cho ứng viên (CANDIDATE)");
            }
            return parseUuid(auth.getName());
        }

        if (headerRole != null && !headerRole.isBlank()) {
            String normalized = headerRole.trim().toUpperCase(Locale.ROOT);
            if (normalized.startsWith("ROLE_")) {
                normalized = normalized.substring(5);
            }
            if (!"CANDIDATE".equals(normalized)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chức năng này chỉ dành cho ứng viên (CANDIDATE)");
            }
        } else if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập tài khoản ứng viên");
        }

        String rawId = (principal != null && principal.getName() != null && !principal.getName().isBlank())
                ? principal.getName().trim()
                : (headerUserId != null && !headerUserId.isBlank() ? headerUserId.trim() : null);
        return parseUuid(rawId);
    }

    private static UUID parseUuid(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated candidate is required");
        }
        String trimmed = rawId.trim();
        try {
            UUID userId = UUID.fromString(trimmed);
            if (!userId.toString().equalsIgnoreCase(trimmed)) {
                throw new IllegalArgumentException("Invalid UUID format");
            }
            return userId;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated candidate ID must be a UUID",
                    exception);
        }
    }
}
