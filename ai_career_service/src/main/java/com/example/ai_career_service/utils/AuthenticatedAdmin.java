package com.example.ai_career_service.utils;

import java.security.Principal;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

public final class AuthenticatedAdmin {

    private AuthenticatedAdmin() {
    }

    public static UUID requireAdminId(Principal principal, String headerUserId, String headerRole) {
        if (principal instanceof Authentication auth) {
            if (!auth.isAuthenticated()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated admin is required");
            }
            boolean isAdmin = auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .anyMatch(role -> "ROLE_ADMIN".equalsIgnoreCase(role));
            if (!isAdmin) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only ADMIN can access AI governance endpoints");
            }
            return parseUuid(auth.getName());
        }

        if (headerRole == null || headerRole.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only ADMIN can access AI governance endpoints");
        }
        String normalized = headerRole.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only ADMIN can access AI governance endpoints");
        }

        String rawId = (principal != null && principal.getName() != null && !principal.getName().isBlank())
                ? principal.getName().trim()
                : (headerUserId != null && !headerUserId.isBlank() ? headerUserId.trim() : null);
        return parseUuid(rawId);
    }

    private static UUID parseUuid(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated admin is required");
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
                    "Authenticated admin ID must be a UUID",
                    exception);
        }
    }
}
