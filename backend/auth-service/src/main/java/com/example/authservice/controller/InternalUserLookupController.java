package com.example.authservice.controller;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.dto.ApiResponse;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;

@RestController
@RequestMapping("/api/v1/auth/internal")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
public class InternalUserLookupController {

    private final UserRepository userRepository;

    public InternalUserLookupController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/users/stats")
    public ResponseEntity<ApiResponse<InternalUserStatsResponse>> getUserStats() {
        Map<String, Long> byRole = new LinkedHashMap<>();
        for (UserRole role : UserRole.values()) {
            byRole.put(role.name(), 0L);
        }
        for (Object[] row : userRepository.countUsersGroupByRole()) {
            if (row[0] != null && row[1] instanceof Number count) {
                byRole.put(row[0].toString(), count.longValue());
            }
        }

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (UserStatus status : UserStatus.values()) {
            byStatus.put(status.name(), 0L);
        }
        long total = 0L;
        for (Object[] row : userRepository.countUsersGroupByStatus()) {
            if (row[0] != null && row[1] instanceof Number count) {
                long value = count.longValue();
                byStatus.put(row[0].toString(), value);
                total += value;
            }
        }

        long lockedCount = byStatus.getOrDefault(UserStatus.LOCKED.name(), 0L);
        List<LockedUserItem> recentLocked = userRepository.findRecentLockedUsers(PageRequest.of(0, 5))
                .stream()
                .map(u -> new LockedUserItem(
                        u.getId(),
                        u.getEmail(),
                        u.getFullName(),
                        u.getRole() != null ? u.getRole().name() : null,
                        u.getLockedReason(),
                        u.getLockedAt(),
                        u.getLockedUntil()))
                .toList();

        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserStatsResponse(
                total,
                byRole,
                byStatus,
                lockedCount,
                recentLocked)));
    }

    @GetMapping("/users/{userId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserById(@PathVariable UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null)));
    }

    @GetMapping("/users/by-email")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserByEmail(@RequestParam String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email is required");
        }
        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null)));
    }

    @GetMapping("/users/mentors")
    public ResponseEntity<ApiResponse<List<InternalUserSummary>>> listMentors(
            @RequestParam(required = false) String q) {
        String query = q == null ? "" : q.trim();
        List<InternalUserSummary> mentors = userRepository
                .searchUsers(UserRole.MENTOR, UserStatus.ACTIVE, query, PageRequest.of(0, 100))
                .getContent()
                .stream()
                .map(u -> new InternalUserSummary(
                        u.getId(),
                        u.getEmail(),
                        u.getFullName(),
                        u.getRole() != null ? u.getRole().name() : null))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", mentors));
    }

    @GetMapping("/users/admins")
    public ResponseEntity<ApiResponse<List<UUID>>> listActiveAdminIds() {
        List<UUID> adminIds = userRepository.findUserIdsByRoles(Set.of(UserRole.ADMIN));
        return ResponseEntity.ok(ApiResponse.ok("OK", adminIds));
    }

    public record InternalUserSummary(UUID id, String email, String fullName, String role) {
    }

    public record InternalUserStatsResponse(
            long total,
            Map<String, Long> byRole,
            Map<String, Long> byStatus,
            long lockedCount,
            List<LockedUserItem> recentLockedUsers) {
    }

    public record LockedUserItem(
            UUID id,
            String email,
            String fullName,
            String role,
            String lockedReason,
            Instant lockedAt,
            Instant lockedUntil) {
    }

    @GetMapping("/user-counts-by-roles")
    public ResponseEntity<ApiResponse<UserCountResponse>> getUserCountsByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String rolesParam) {
        Set<UserRole> requestedRoles = parseUserRoles(rolesParam);
        Map<String, Long> byRole = new LinkedHashMap<>();
        for (UserRole role : requestedRoles) {
            byRole.put(role.name(), 0L);
        }
        for (Object[] row : userRepository.countActiveUsersGroupByRole()) {
            if (row[0] instanceof UserRole role && row[1] instanceof Number count) {
                if (requestedRoles.contains(role)) {
                    byRole.put(role.name(), count.longValue());
                }
            }
        }
        long total = byRole.values().stream().mapToLong(Long::longValue).sum();
        return ResponseEntity.ok(ApiResponse.ok("OK", new UserCountResponse(total, byRole)));
    }

    @GetMapping("/user-ids-by-roles")
    public ResponseEntity<ApiResponse<List<String>>> getUserIdsByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String rolesParam) {
        Set<UserRole> roles = parseUserRoles(rolesParam);
        List<UUID> userIds = userRepository.findUserIdsByRoles(roles);
        List<String> userIdStrings = userIds.stream().map(UUID::toString).toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", userIdStrings));
    }

    @GetMapping("/active-users-by-roles")
    public ResponseEntity<ApiResponse<List<ActiveUserRecipient>>> getActiveUsersByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String rolesParam) {
        Set<UserRole> roles = parseUserRoles(rolesParam);
        List<ActiveUserRecipient> recipients = userRepository.findActiveUserIdAndRoleByRoles(roles)
                .stream()
                .filter(row -> row[0] instanceof UUID && row[1] instanceof UserRole)
                .map(row -> new ActiveUserRecipient(((UUID) row[0]).toString(), ((UserRole) row[1]).name()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", recipients));
    }

    private Set<UserRole> parseUserRoles(String rolesParam) {
        Set<String> raw = parseRoles(rolesParam);
        if (raw.isEmpty()) {
            return java.util.EnumSet.allOf(UserRole.class);
        }
        try {
            return raw.stream()
                    .map(UserRole::valueOf)
                    .collect(java.util.stream.Collectors.toCollection(() -> java.util.EnumSet.noneOf(UserRole.class)));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vai trò không hợp lệ: " + rolesParam);
        }
    }

    private Set<String> parseRoles(String rolesParam) {
        if (rolesParam == null || rolesParam.isBlank()) {
            return Set.of();
        }
        return java.util.Arrays.stream(rolesParam.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .collect(java.util.stream.Collectors.toSet());
    }

    public record UserCountResponse(long total, Map<String, Long> byRole) {
    }

    public record ActiveUserRecipient(String userId, String role) {
    }
}
