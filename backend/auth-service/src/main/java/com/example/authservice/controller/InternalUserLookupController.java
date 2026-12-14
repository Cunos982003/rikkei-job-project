package com.example.authservice.controller;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.dto.ApiResponse;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;

@RestController
@RequestMapping("/api/v1/auth/internal/users")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
public class InternalUserLookupController {

    private final UserRepository userRepository;

    public InternalUserLookupController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/stats")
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

    @GetMapping("/{userId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserById(@PathVariable UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null)));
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
}
