package com.example.authservice.controller;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.dto.ApiResponse;
import com.example.authservice.dto.SystemSettingDto;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.example.authservice.security.TokenRevocationService;
import com.example.authservice.service.SystemSettingService;
import com.example.authservice.service.UserAccountAdminService;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/auth/internal")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
public class InternalUserLookupController {

    private final UserRepository userRepository;
    private JwtTokenProvider jwtTokenProvider;
    private UserAccountAdminService userAccountAdminService;
    private SystemSettingService systemSettingService;
    private TokenRevocationService tokenRevocationService;
    private JdbcTemplate jdbcTemplate;
    private AuditLogClient auditLogClient;

    public InternalUserLookupController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setAuditLogClient(AuditLogClient auditLogClient) {
        this.auditLogClient = auditLogClient;
    }

    @Autowired(required = false)
    public void setSystemSettingService(SystemSettingService systemSettingService) {
        this.systemSettingService = systemSettingService;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    @Autowired(required = false)
    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Operation(summary = "Xóa và ẩn danh tài khoản theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserAuthData(@PathVariable UUID userId) {
        User existing = userRepository.findById(userId).orElse(null);
        if (existing != null) {
            if (existing.getRole() == UserRole.ADMIN
                    && userRepository.findActiveUsersByRoleForUpdate(UserRole.ADMIN, UserStatus.ACTIVE).size() <= 1) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Không thể xóa hoặc ẩn danh tài khoản Admin hoạt động cuối cùng");
            }
            existing.setEmail("deleted-" + userId + "@erased.local");
            existing.setFullName("Người dùng đã xóa");
            existing.setPasswordHash(null);
            existing.setLmsUserId(null);
            existing.setCompanyId(null);
            existing.setStatus(UserStatus.LOCKED);
            existing.setLockedReason("GDPR_ERASURE");
            existing.setLockedAt(Instant.now());
            existing.setLockedUntil(null);
            userRepository.save(existing);
        }
        if (jdbcTemplate != null) {
            jdbcTemplate.update("DELETE FROM password_reset_tokens WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM login_histories WHERE user_id = ?", userId);
        }
        if (auditLogClient != null) {
            auditLogClient.recordAdminAction(
                    null,
                    "GDPR_ERASURE_AUTH",
                    "USER_ACCOUNT",
                    userId,
                    Map.of("erased", existing != null));
        }
        if (tokenRevocationService != null) {
            Runnable revokeTokens = () -> {
                tokenRevocationService.markUserRevoked(userId);
                tokenRevocationService.markRevokedBeforeNow(userId);
            };
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                revokeTokens.run();
                            }
                        });
            } else {
                revokeTokens.run();
            }
        }
        return ResponseEntity.ok(ApiResponse.ok("Đã ẩn danh tài khoản và thu hồi phiên đăng nhập", null));
    }

    @Operation(summary = "Lấy cấu hình hệ thống theo khóa (nội bộ)")
    @GetMapping("/settings/{key}")
    public ResponseEntity<ApiResponse<SystemSettingDto>> getSystemSettingInternal(@PathVariable String key) {
        if (systemSettingService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ cấu hình chưa sẵn sàng");
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy cấu hình hệ thống thành công",
                systemSettingService.getSettingByKey(key)));
    }

    @Autowired(required = false)
    public void setJwtTokenProvider(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Autowired(required = false)
    public void setUserAccountAdminService(UserAccountAdminService userAccountAdminService) {
        this.userAccountAdminService = userAccountAdminService;
    }

    @Operation(summary = "Lấy người dùng thống kê")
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

    @Operation(summary = "Tìm kiếm danh sách userId theo tên hoặc email (nội bộ)")
    @GetMapping("/users/search-ids")
    public ResponseEntity<ApiResponse<List<UUID>>> searchUserIds(
            @RequestParam(required = false, defaultValue = "") String keyword) {
        String q = keyword == null ? "" : keyword.trim();
        if (q.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.ok("OK", List.of()));
        }
        List<UUID> ids = userRepository.searchUsers(null, null, q, PageRequest.of(0, 500))
                .getContent()
                .stream()
                .map(User::getId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", ids));
    }

    @Operation(summary = "Lấy người dùng theo ID")
    @GetMapping("/users/{userId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserById(@PathVariable UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null,
                user.getLmsUserId())));
    }

    @Operation(summary = "Lấy danh sách người dùng theo danh sách ID")
    @PostMapping("/users/batch")
    public ResponseEntity<ApiResponse<List<InternalUserSummary>>> getUsersBatch(@RequestBody(required = false) List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.ok("OK", List.of()));
        }
        List<UUID> distinctIds = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .limit(200)
                .toList();
        if (distinctIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.ok("OK", List.of()));
        }
        List<InternalUserSummary> users = userRepository.findAllById(distinctIds).stream()
                .map(u -> new InternalUserSummary(
                        u.getId(),
                        u.getEmail(),
                        u.getFullName(),
                        u.getRole() != null ? u.getRole().name() : null,
                        u.getLmsUserId()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", users));
    }

    @Operation(summary = "Lấy người dùng theo email")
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
                user.getRole() != null ? user.getRole().name() : null,
                user.getLmsUserId())));
    }

    @Operation(summary = "Lấy danh sách Mentor")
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
                        u.getRole() != null ? u.getRole().name() : null,
                        u.getLmsUserId()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", mentors));
    }

    @Operation(summary = "Lấy danh sách đang hoạt động Quản trị viên danh sách ID")
    @GetMapping("/users/admins")
    public ResponseEntity<ApiResponse<List<UUID>>> listActiveAdminIds() {
        List<UUID> adminIds = userRepository.findUserIdsByRoles(Set.of(UserRole.ADMIN));
        return ResponseEntity.ok(ApiResponse.ok("OK", adminIds));
    }

    @Operation(summary = "Lấy danh sách đang hoạt động reviewer danh sách ID")
    @GetMapping("/users/reviewers")
    public ResponseEntity<ApiResponse<List<UUID>>> listActiveReviewerIds() {
        List<UUID> reviewerIds = userRepository.findUserIdsByRoles(Set.of(UserRole.ADMIN, UserRole.STAFF));
        return ResponseEntity.ok(ApiResponse.ok("OK", reviewerIds));
    }

    @Operation(summary = "Lấy người dùng theo LMS ID")
    @GetMapping("/users/by-lms-id")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserByLmsId(@RequestParam String lmsUserId) {
        if (lmsUserId == null || lmsUserId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "lmsUserId is required");
        }
        String trimmed = lmsUserId.trim();
        User user = userRepository.findByLmsUserId(trimmed).orElse(null);
        if (user == null) {
            try {
                user = userRepository.findById(UUID.fromString(trimmed)).orElse(null);
            } catch (IllegalArgumentException ignored) {
                user = null;
            }
        }
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found for lmsUserId");
        }
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null,
                user.getLmsUserId())));
    }

    public record MentorSessionRequest(String email, String fullName) {}

    public record MentorSessionResponse(
            UUID userId,
            String email,
            String fullName,
            String role,
            String accessToken
    ) {}

    @Operation(summary = "Cấp Mentor phiên")
    @PostMapping("/users/mentor-session")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<MentorSessionResponse>> issueMentorSession(
            @RequestBody MentorSessionRequest request) {
        if (request == null || request.email() == null || request.email().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email is required");
        }
        String cleanEmail = request.email().trim().toLowerCase();
        int atIndex = cleanEmail.indexOf('@');
        if (atIndex <= 0 || atIndex == cleanEmail.length() - 1
                || cleanEmail.chars().filter(ch -> ch == '@').count() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email Mentor không hợp lệ");
        }
        Instant now = Instant.now();
        User mentor = userRepository.findByEmailIgnoreCase(cleanEmail).orElse(null);
        if (mentor == null) {
            String displayName = (request.fullName() != null && !request.fullName().isBlank())
                    ? request.fullName().trim()
                    : cleanEmail.substring(0, atIndex);
            mentor = new User(
                    null,
                    cleanEmail,
                    displayName,
                    UserRole.MENTOR,
                    now,
                    now
            );
            mentor = userRepository.save(mentor);
        } else if (mentor.getRole() == null) {
            mentor.setRole(UserRole.MENTOR);
            mentor = userRepository.save(mentor);
        } else if (mentor.getRole() != UserRole.MENTOR) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Email này thuộc tài khoản không có quyền Mentor (" + mentor.getRole().name() + ")");
        }

        if (mentor.getStatus() == UserStatus.LOCKED) {
            if (mentor.getLockedReason() == null
                    && mentor.getLockedUntil() != null
                    && !mentor.getLockedUntil().isAfter(now)) {
                mentor.setStatus(UserStatus.ACTIVE);
                mentor.setFailedLoginCount(0);
                mentor.setLockedUntil(null);
                mentor.setUpdatedAt(now);
                mentor = userRepository.save(mentor);
            } else {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản Mentor đang bị khóa");
            }
        }
        if (jwtTokenProvider == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "JwtTokenProvider unavailable");
        }

        Instant issuedAt = tokenRevocationService != null
                ? tokenRevocationService.nextValidIssuedAt(mentor.getId())
                : now;
        String accessToken = jwtTokenProvider.generateToken(mentor, issuedAt);
        return ResponseEntity.ok(ApiResponse.ok("OK", new MentorSessionResponse(
                mentor.getId(),
                mentor.getEmail(),
                mentor.getFullName(),
                mentor.getRole() != null ? mentor.getRole().name() : UserRole.MENTOR.name(),
                accessToken
        )));
    }

    public record InternalUserSummary(UUID id, String email, String fullName, String role, String lmsUserId) {
        public InternalUserSummary(UUID id, String email, String fullName, String role) {
            this(id, email, fullName, role, null);
        }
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

    @Operation(summary = "Lấy người dùng counts theo vai trò")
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

    @Operation(summary = "Lấy người dùng danh sách ID theo vai trò")
    @GetMapping("/user-ids-by-roles")
    public ResponseEntity<ApiResponse<List<String>>> getUserIdsByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String rolesParam) {
        Set<UserRole> roles = parseUserRoles(rolesParam);
        List<UUID> userIds = userRepository.findUserIdsByRoles(roles);
        List<String> userIdStrings = userIds.stream().map(UUID::toString).toList();
        return ResponseEntity.ok(ApiResponse.ok("OK", userIdStrings));
    }

    @Operation(summary = "Khóa người dùng nội bộ")
    @PostMapping("/users/{id}/lock")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> lockUserInternal(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String reason = body != null && body.get("reason") != null && !body.get("reason").isBlank()
                ? body.get("reason").trim()
                : "Khóa tài khoản do vi phạm";
        UUID actorId = null;
        if (body != null && body.get("actorId") != null && !body.get("actorId").isBlank()) {
            try {
                actorId = UUID.fromString(body.get("actorId").trim());
            } catch (IllegalArgumentException ignored) {
                actorId = null;
            }
        }
        if (userAccountAdminService != null) {
            userAccountAdminService.lockUser(id, reason, actorId);
        } else {
            User user = userRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
            user.setStatus(UserStatus.LOCKED);
            user.setLockedReason(reason);
            user.setLockedAt(Instant.now());
            user.setLockedUntil(Instant.parse("9999-12-31T23:59:59Z"));
            user.setUpdatedAt(Instant.now());
            userRepository.save(user);
        }
        return ResponseEntity.ok(ApiResponse.ok("Đã khóa tài khoản vi phạm", Map.of("userId", id.toString(), "status", UserStatus.LOCKED.name())));
    }

    @Operation(summary = "Lấy đang hoạt động người dùng theo vai trò")
    @GetMapping("/active-users-by-roles")
    public ResponseEntity<ApiResponse<List<ActiveUserRecipient>>> getActiveUsersByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String rolesParam,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        Set<UserRole> roles = parseUserRoles(rolesParam);
        List<Object[]> rows;
        if (page != null && size != null) {
            int safePage = Math.max(0, page);
            int safeSize = Math.min(1000, Math.max(1, size));
            rows = userRepository.findActiveUserIdAndRoleByRoles(roles, PageRequest.of(safePage, safeSize))
                    .getContent();
        } else {
            rows = userRepository.findActiveUserIdAndRoleByRoles(roles);
        }
        List<ActiveUserRecipient> recipients = rows.stream()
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
