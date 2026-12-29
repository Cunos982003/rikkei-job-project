package com.example.authservice.service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.client.InAppNotificationClient;
import com.example.authservice.client.ProfileVisibilityClient;
import com.example.authservice.dto.AdminUserResponse;
import com.example.authservice.dto.AdminUserSummaryResponse;
import com.example.authservice.dto.CreateInternalUserRequest;
import com.example.authservice.dto.LoginHistoryItemResponse;
import com.example.authservice.entity.LoginHistory;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.TokenRevocationService;

@Service
public class UserAccountAdminService {
    private static final Logger log = LoggerFactory.getLogger(UserAccountAdminService.class);
    private static final String REVOKED_USER_KEY_PREFIX = "auth:revoked-user:";
    private static final String REVOKED_BEFORE_KEY_PREFIX = "auth:revoked-before:";
    private static final Set<UserRole> INTERNAL_CREATABLE_ROLES = Set.of(
            UserRole.STAFF, UserRole.MENTOR, UserRole.ADMIN);

    private final UserRepository userRepository;
    private final LoginHistoryRepository loginHistoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final AuditLogClient auditLogClient;
    private final String fromEmail;
    private final long jwtExpirationSeconds;
    private final boolean simulateLocal;
    private final boolean emailEnabled;
    private com.example.authservice.metrics.EmailMetrics emailMetrics;
    private TokenRevocationService tokenRevocationService;
    private InAppNotificationClient inAppNotificationClient;
    private ProfileVisibilityClient profileVisibilityClient;
    private CompanyStatusClient companyStatusClient;
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    public void setTransactionManager(org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    @Autowired(required = false)
    public void setCompanyStatusClient(CompanyStatusClient companyStatusClient) {
        this.companyStatusClient = companyStatusClient;
    }
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("authAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired(required = false)
    public void setProfileVisibilityClient(ProfileVisibilityClient profileVisibilityClient) {
        this.profileVisibilityClient = profileVisibilityClient;
    }

    @Autowired(required = false)
    public void setEmailMetrics(com.example.authservice.metrics.EmailMetrics emailMetrics) {
        this.emailMetrics = emailMetrics;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    @Autowired(required = false)
    public void setInAppNotificationClient(InAppNotificationClient inAppNotificationClient) {
        this.inAppNotificationClient = inAppNotificationClient;
    }

    public UserAccountAdminService(
            UserRepository userRepository,
            LoginHistoryRepository loginHistoryRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<StringRedisTemplate> redisProvider,
            AuditLogClient auditLogClient,
            String fromEmail,
            long jwtExpirationSeconds) {
        this(userRepository, loginHistoryRepository, passwordEncoder, mailSenderProvider, redisProvider,
                auditLogClient, fromEmail, jwtExpirationSeconds, false, true);
    }

    @Autowired
    public UserAccountAdminService(
            UserRepository userRepository,
            LoginHistoryRepository loginHistoryRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<StringRedisTemplate> redisProvider,
            AuditLogClient auditLogClient,
            @Value("${app.mail.from:no-reply@rikkeijobs.local}") String fromEmail,
            @Value("${app.jwt.expiration-seconds:28800}") long jwtExpirationSeconds,
            @Value("${app.mail.simulate-local:true}") boolean simulateLocal,
            @Value("${app.mail.enabled:true}") boolean emailEnabled) {
        this.userRepository = userRepository;
        this.loginHistoryRepository = loginHistoryRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSenderProvider = mailSenderProvider;
        this.redisProvider = redisProvider;
        this.auditLogClient = auditLogClient;
        this.fromEmail = fromEmail;
        this.jwtExpirationSeconds = jwtExpirationSeconds;
        this.simulateLocal = simulateLocal;
        this.emailEnabled = emailEnabled;
    }

    @Transactional(readOnly = true)
    public Page<AdminUserResponse> listUsers(
            UserRole role,
            UserStatus status,
            String query,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String trimmedQuery = query != null ? query.trim() : null;
        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<User> userPage = userRepository.searchUsers(role, status, trimmedQuery, pageable);
        List<UUID> userIds = userPage.getContent().stream().map(User::getId).toList();
        Map<UUID, Instant> lastLoginByUserId = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            for (Object[] row : loginHistoryRepository.findLastLoginAtByUserIds(userIds)) {
                if (row[0] instanceof UUID uid && row[1] instanceof Instant ts) {
                    lastLoginByUserId.put(uid, ts);
                }
            }
        }
        return userPage.map(user -> toResponse(user, null, false, lastLoginByUserId.get(user.getId())));
    }

    @Transactional(readOnly = true)
    public AdminUserSummaryResponse getSummary() {
        Map<String, Long> byRole = new LinkedHashMap<>();
        for (UserRole r : UserRole.values()) {
            byRole.put(r.name(), 0L);
        }
        long totalFromRoles = 0L;
        for (Object[] row : userRepository.countUsersGroupByRole()) {
            if (row[0] instanceof UserRole role && row[1] instanceof Number count) {
                long value = count.longValue();
                byRole.put(role.name(), value);
                totalFromRoles += value;
            }
        }

        long activeUsers = 0L;
        long lockedUsers = 0L;
        for (Object[] row : userRepository.countUsersGroupByStatus()) {
            if (row[0] instanceof UserStatus status && row[1] instanceof Number count) {
                if (status == UserStatus.ACTIVE) {
                    activeUsers = count.longValue();
                } else if (status == UserStatus.LOCKED) {
                    lockedUsers = count.longValue();
                }
            }
        }

        long totalUsers = Math.max(totalFromRoles, activeUsers + lockedUsers);
        return new AdminUserSummaryResponse(totalUsers, activeUsers, lockedUsers, byRole);
    }

    @Transactional(readOnly = true)
    public List<LoginHistoryItemResponse> getLoginHistory(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        List<LoginHistory> entries = loginHistoryRepository
                .findTop50ByUserIdOrEmailIgnoreCaseOrderByCreatedAtDesc(user.getId(), user.getEmail());
        if (entries == null) {
            entries = List.of();
        }
        return entries.stream()
                .map(lh -> new LoginHistoryItemResponse(
                        lh.getId(),
                        lh.getEmail(),
                        lh.getIpAddress(),
                        lh.getUserAgent(),
                        lh.getStatus(),
                        lh.getFailureReason(),
                        lh.getCreatedAt()))
                .toList();
    }

    @Transactional
    public AdminUserResponse createInternalUser(CreateInternalUserRequest request, UUID actorId) {
        if (!INTERNAL_CREATABLE_ROLES.contains(request.role())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chỉ hỗ trợ tạo trực tiếp tài khoản nội bộ (STAFF, MENTOR, ADMIN)");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã tồn tại trong hệ thống");
        }

        String tempPassword = HrAccountAdminService.generateTemporaryPassword();
        User user = new User();
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setMustChangePassword(true);
        user.setFailedLoginCount(0);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());

        User saved = userRepository.save(user);

        boolean emailDispatched = shouldDispatchEmail();
        if (emailDispatched) {
            AfterCommitSupport.runAsyncAfterCommit(asyncExecutor, () -> sendAccountEmail(
                    email,
                    saved.getFullName(),
                    saved.getRole().name(),
                    tempPassword,
                    false));
        } else {
            AfterCommitSupport.runAfterCommit(() -> recordSkippedAccountEmail(email));
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("after", Map.of("role", saved.getRole().name(), "status", saved.getStatus().name()));
        detail.put("metadata", Map.of("email", saved.getEmail()));
        auditLogClient.recordAdminAction(actorId, "USER_CREATED", "USER_ACCOUNT", saved.getId(), detail);

        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    saved.getRole().name(),
                    "ACCOUNT_SECURITY",
                    "Chào mừng bạn đến với Rikkei Jobs",
                    "Tài khoản nội bộ với vai trò " + saved.getRole().name()
                            + " của bạn đã được khởi tạo. Vui lòng đổi mật khẩu trong lần đăng nhập đầu tiên.",
                    null,
                    Map.of("kind", "ACCOUNT_CREATED", "role", saved.getRole().name()),
                    "user-created:" + saved.getId()));
        }

        return toResponse(saved, tempPassword, emailDispatched);
    }

    @Transactional
    public AdminUserResponse lockUser(UUID targetUserId, String reason, UUID actorId) {
        if (actorId != null && actorId.equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tự khóa tài khoản của chính mình");
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        if (user.getRole() == UserRole.ADMIN
                && userRepository.findActiveUsersByRoleForUpdate(UserRole.ADMIN, UserStatus.ACTIVE).size() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể khóa tài khoản Admin cuối cùng");
        }

        UserStatus prevStatus = user.getStatus();
        user.setStatus(UserStatus.LOCKED);
        user.setLockedReason(reason.trim());
        user.setLockedAt(Instant.now());
        user.setLockedUntil(Instant.parse("9999-12-31T23:59:59Z"));
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.save(user);

        AfterCommitSupport.runAfterCommit(() -> markUserRevokedInRedis(saved.getId()));
        forceProfilePrivateAfterCommit(saved.getId(), "USER_LOCKED");

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", reason.trim());
        detail.put("before", Map.of("status", prevStatus.name()));
        detail.put("after", Map.of("status", saved.getStatus().name()));
        auditLogClient.recordAdminAction(actorId, "USER_LOCKED", "USER_ACCOUNT", saved.getId(), detail);

        dispatchLifecycleEmail(
                saved.getEmail(),
                "[Rikkei Jobs] Thông báo khóa tài khoản",
                "Xin chào " + saved.getFullName() + ",\n\n"
                        + "Tài khoản Rikkei Jobs (" + saved.getEmail() + ") của bạn đã bị Quản trị viên tạm khóa.\n"
                        + "Lý do: " + reason.trim() + "\n\n"
                        + "Nếu có thắc mắc, vui lòng liên hệ quản trị viên hệ thống.");

        return toResponse(saved, null, false);
    }

    public AdminUserResponse unlockUser(UUID targetUserId, UUID actorId) {
        User snapshot = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        // M1-09: Kiểm tra doanh nghiệp ngoài DB transaction để không giữ connection Hikari khi chờ HTTP
        if (snapshot.getRole() == UserRole.HR && snapshot.getCompanyId() != null
                && companyStatusClient != null && companyStatusClient.isCompanyLocked(snapshot.getCompanyId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Doanh nghiệp chủ quản đang bị khóa, vui lòng mở khóa doanh nghiệp trước");
        }
        return runInTx(() -> unlockUserInTx(targetUserId, actorId));
    }

    private AdminUserResponse unlockUserInTx(UUID targetUserId, UUID actorId) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));

        UserStatus prevStatus = user.getStatus();
        user.setStatus(UserStatus.ACTIVE);
        user.setLockedReason(null);
        user.setLockedAt(null);
        user.setLockedUntil(null);
        user.setFailedLoginCount(0);
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.save(user);

        AfterCommitSupport.runAfterCommit(() -> clearUserRevokedInRedis(saved.getId()));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", Map.of("status", prevStatus.name()));
        detail.put("after", Map.of("status", saved.getStatus().name()));
        auditLogClient.recordAdminAction(actorId, "USER_UNLOCKED", "USER_ACCOUNT", saved.getId(), detail);

        dispatchLifecycleEmail(
                saved.getEmail(),
                "[Rikkei Jobs] Tài khoản của bạn đã được mở khóa",
                "Xin chào " + saved.getFullName() + ",\n\n"
                        + "Quản trị viên đã mở khóa tài khoản Rikkei Jobs (" + saved.getEmail() + ") của bạn. "
                        + "Bạn đã có thể đăng nhập và sử dụng hệ thống bình thường.");
        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    saved.getRole().name(),
                    "ACCOUNT_SECURITY",
                    "Tài khoản của bạn đã được mở khóa",
                    "Quản trị viên đã mở khóa tài khoản của bạn. Bạn có thể tiếp tục sử dụng đầy đủ tính năng trên hệ thống.",
                    null,
                    Map.of("kind", "ACCOUNT_UNLOCKED"),
                    null));
        }

        return toResponse(saved, null, false);
    }

    @Transactional
    public AdminUserResponse resetPassword(UUID targetUserId, UUID actorId) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));

        String tempPassword = HrAccountAdminService.generateTemporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setMustChangePassword(true);
        user.setFailedLoginCount(0);
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.save(user);

        AfterCommitSupport.runAfterCommit(() -> markRevokedBeforeNowInRedis(saved.getId()));

        boolean emailDispatched = shouldDispatchEmail();
        if (emailDispatched) {
            AfterCommitSupport.runAsyncAfterCommit(asyncExecutor, () -> sendAccountEmail(
                    saved.getEmail(),
                    saved.getFullName(),
                    saved.getRole().name(),
                    tempPassword,
                    true));
        } else {
            AfterCommitSupport.runAfterCommit(() -> recordSkippedAccountEmail(saved.getEmail()));
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", "Admin cấp lại mật khẩu tạm thời");
        detail.put("metadata", Map.of("mustChangePassword", true));
        auditLogClient.recordAdminAction(actorId, "USER_PASSWORD_RESET", "USER_ACCOUNT", saved.getId(), detail);

        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    saved.getRole().name(),
                    "ACCOUNT_SECURITY",
                    "Mật khẩu tài khoản vừa được Quản trị viên cấp lại",
                    "Quản trị viên vừa cấp lại mật khẩu tạm thời cho tài khoản của bạn. Vui lòng đổi mật khẩu ở lần đăng nhập kế tiếp.",
                    null,
                    Map.of("kind", "ADMIN_PASSWORD_RESET"),
                    null));
        }

        return toResponse(saved, tempPassword, emailDispatched);
    }

    @Transactional
    public AdminUserResponse changeRole(UUID targetUserId, UserRole newRole, String reason, UUID actorId) {
        if (actorId != null && actorId.equals(targetUserId) && newRole != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tự hạ quyền Admin của chính mình");
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        if (user.getRole() == UserRole.ADMIN && newRole != UserRole.ADMIN
                && userRepository.findActiveUsersByRoleForUpdate(UserRole.ADMIN, UserStatus.ACTIVE).size() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể hạ quyền tài khoản Admin cuối cùng");
        }

        UserRole prevRole = user.getRole();
        if (prevRole == newRole) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vai trò mới phải khác vai trò hiện tại");
        }
        user.setRole(newRole);
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.save(user);

        AfterCommitSupport.runAfterCommit(() -> markRevokedBeforeNowInRedis(saved.getId()));
        if (prevRole == UserRole.CANDIDATE && saved.getRole() != UserRole.CANDIDATE) {
            forceProfilePrivateAfterCommit(saved.getId(), "ROLE_CHANGED_TO_" + saved.getRole().name());
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        if (reason != null && !reason.isBlank()) {
            detail.put("reason", reason.trim());
        }
        detail.put("before", Map.of("role", prevRole.name()));
        detail.put("after", Map.of("role", saved.getRole().name()));
        auditLogClient.recordAdminAction(actorId, "USER_ROLE_CHANGED", "USER_ACCOUNT", saved.getId(), detail);

        String reasonLine = (reason != null && !reason.isBlank()) ? " Lý do: " + reason.trim() : "";
        String roleMsg = "Quản trị viên đã thay đổi vai trò tài khoản của bạn từ "
                + prevRole.name() + " sang " + saved.getRole().name() + "." + reasonLine
                + " Vui lòng đăng nhập lại để cập nhật quyền hạn mới.";
        dispatchLifecycleEmail(
                saved.getEmail(),
                "[Rikkei Jobs] Vai trò tài khoản của bạn đã được cập nhật",
                "Xin chào " + saved.getFullName() + ",\n\n" + roleMsg);
        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    saved.getRole().name(),
                    "ACCOUNT_SECURITY",
                    "Vai trò tài khoản của bạn đã thay đổi",
                    roleMsg,
                    null,
                    Map.of("kind", "USER_ROLE_CHANGED", "fromRole", prevRole.name(), "toRole", saved.getRole().name()),
                    null));
        }

        return toResponse(saved, null, false);
    }

    private void dispatchLifecycleEmail(String toEmail, String subject, String body) {
        if (toEmail == null || toEmail.isBlank()) return;
        if (!shouldDispatchEmail()) {
            AfterCommitSupport.runAfterCommit(() -> recordSkippedAccountEmail(toEmail));
            return;
        }
        AfterCommitSupport.runAsyncAfterCommit(asyncExecutor, () -> {
            JavaMailSender sender = mailSenderProvider.getIfAvailable();
            if (sender == null) return;
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromEmail);
                msg.setTo(toEmail);
                msg.setSubject(subject);
                msg.setText(body);
                if (emailMetrics != null) {
                    emailMetrics.execute(
                            com.example.authservice.metrics.EmailMetrics.EmailTemplate.ADMIN_ACCOUNT,
                            () -> sender.send(msg));
                } else {
                    sender.send(msg);
                }
            } catch (Exception ex) {
                log.warn("Failed to send lifecycle email to {}: [{}] {}",
                        com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail),
                        ex.getClass().getSimpleName(),
                        com.example.authservice.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
            }
        });
    }

    private void markUserRevokedInRedis(UUID userId) {
        if (tokenRevocationService != null) {
            tokenRevocationService.markUserRevoked(userId);
            return;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            redis.opsForValue().set(
                    REVOKED_USER_KEY_PREFIX + userId,
                    "1",
                    Duration.ofSeconds(Math.max(604_800L, jwtExpirationSeconds)));
        } catch (Exception ex) {
            log.warn("Could not write revoked user key to Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    private void clearUserRevokedInRedis(UUID userId) {
        if (tokenRevocationService != null) {
            tokenRevocationService.clearUserRevoked(userId);
            return;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            redis.delete(REVOKED_USER_KEY_PREFIX + userId);
        } catch (Exception ex) {
            log.warn("Could not delete revoked user key from Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    private void markRevokedBeforeNowInRedis(UUID userId) {
        if (tokenRevocationService != null) {
            tokenRevocationService.markRevokedBeforeNow(userId);
            return;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            redis.opsForValue().set(
                    REVOKED_BEFORE_KEY_PREFIX + userId,
                    String.valueOf(Instant.now().getEpochSecond()),
                    Duration.ofSeconds(Math.max(604_800L, jwtExpirationSeconds)));
        } catch (Exception ex) {
            log.warn("Could not write revoked-before key to Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    private boolean shouldDispatchEmail() {
        return emailEnabled && !simulateLocal && mailSenderProvider.getIfAvailable() != null;
    }

    private void recordSkippedAccountEmail(String toEmail) {
        if (emailMetrics != null) {
            emailMetrics.recordSkipped(com.example.authservice.metrics.EmailMetrics.EmailTemplate.ADMIN_ACCOUNT);
        }
        if (simulateLocal || !emailEnabled) {
            log.info("[DEV MOCK] Bypassing SMTP admin account email to {} (simulate-local={}, email-enabled={}).",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail), simulateLocal, emailEnabled);
        }
    }

    private void sendAccountEmail(String toEmail, String fullName, String role, String tempPassword, boolean isReset) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(com.example.authservice.metrics.EmailMetrics.EmailTemplate.ADMIN_ACCOUNT);
            }
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(fromEmail);
            msg.setTo(toEmail);
            msg.setSubject(isReset
                    ? "[Rikkei Jobs] Mật khẩu tài khoản của bạn đã được cấp lại"
                    : "[Rikkei Jobs] Tài khoản nội bộ (" + role + ") đã được tạo");
            msg.setText("Xin chào " + fullName + ",\n\n"
                    + (isReset
                            ? "Quản trị viên đã cấp lại mật khẩu tạm thời cho tài khoản của bạn trên Rikkei Jobs.\n"
                            : "Quản trị viên đã tạo tài khoản nội bộ với vai trò " + role + " cho bạn trên Rikkei Jobs.\n")
                    + "Email đăng nhập: " + toEmail + "\n"
                    + "Mật khẩu tạm thời: " + tempPassword + "\n\n"
                    + "Vui lòng đăng nhập và đổi mật khẩu ngay trong lần sử dụng tiếp theo.");
            if (emailMetrics != null) {
                emailMetrics.execute(
                        com.example.authservice.metrics.EmailMetrics.EmailTemplate.ADMIN_ACCOUNT,
                        () -> sender.send(msg));
            } else {
                sender.send(msg);
            }
        } catch (Exception ex) {
            log.warn("Failed to send account email to {}: [{}] {}",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail),
                    ex.getClass().getSimpleName(),
                    com.example.authservice.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
        }
    }

    private AdminUserResponse toResponse(User user, String temporaryPassword, boolean emailSent) {
        Instant lastLoginAt = loginHistoryRepository
                .findFirstByUserIdAndStatusOrderByCreatedAtDesc(user.getId(), LoginHistoryService.STATUS_SUCCESS)
                .map(LoginHistory::getCreatedAt)
                .orElse(null);
        return toResponse(user, temporaryPassword, emailSent, lastLoginAt);
    }

    private void forceProfilePrivateAfterCommit(UUID userId, String reason) {
        if (profileVisibilityClient == null || userId == null) {
            return;
        }
        Runnable dispatch = () -> profileVisibilityClient.forcePrivateAsync(userId, reason);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            dispatch.run();
                        }
                    });
        } else {
            dispatch.run();
        }
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        return new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(status -> action.get());
    }

    private AdminUserResponse toResponse(User user, String temporaryPassword, boolean emailSent, Instant lastLoginAt) {
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getCompanyId(),
                user.getLmsUserId(),
                user.isMustChangePassword(),
                user.getLockedReason(),
                user.getLockedAt(),
                lastLoginAt,
                user.getCreatedAt(),
                user.getUpdatedAt(),
                temporaryPassword,
                emailSent);
    }
}
