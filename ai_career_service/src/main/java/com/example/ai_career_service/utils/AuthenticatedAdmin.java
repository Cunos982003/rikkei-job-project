package com.example.ai_career_service.utils;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class AuthenticatedAdmin {

    private AuthenticatedAdmin() {
    }

    public static UUID requireAdminId(Principal principal, String headerUserId, String headerRole) {
        if (headerRole == null || headerRole.isBlank()
                || (!headerRole.trim().equalsIgnoreCase("ADMIN")
                        && !headerRole.trim().equalsIgnoreCase("ROLE_ADMIN"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only ADMIN can access AI governance endpoints");
        }
        String rawId = (principal != null && principal.getName() != null && !principal.getName().isBlank())
                ? principal.getName().trim()
                : (headerUserId != null && !headerUserId.isBlank() ? headerUserId.trim() : null);
        if (rawId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated admin is required");
        }
        try {
            UUID userId = UUID.fromString(rawId);
            if (!userId.toString().equalsIgnoreCase(rawId)) {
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
