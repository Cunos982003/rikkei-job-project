package com.example.authservice.service;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.client.InAppNotificationClient;
import com.example.authservice.dto.CreateHrAccountAdminRequest;
import com.example.authservice.dto.HrAccountAdminResponse;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.TokenRevocationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;

@Service
public class HrAccountAdminService {

    private static final Logger log = LoggerFactory.getLogger(HrAccountAdminService.class);

    private static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    private static final String DIGITS = "0123456789";
    private static final String SPECIAL = "@#$!%&*";
    private static final String ALL_CHARS = UPPER + LOWER + DIGITS + SPECIAL;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String REVOKED_USER_KEY_PREFIX = "auth:revoked-user:";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final String fromEmail;
    private final long jwtExpirationSeconds;
    private final boolean simulateLocal;
    private final boolean emailEnabled;
    private com.example.authservice.metrics.EmailMetrics emailMetrics;
    private AuditLogClient auditLogClient;
    private TokenRevocationService tokenRevocationService;
    private InAppNotificationClient inAppNotificationClient;
    private Executor asyncExecutor;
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

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("authAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired(required = false)
    public void setEmailMetrics(com.example.authservice.metrics.EmailMetrics emailMetrics) {
        this.emailMetrics = emailMetrics;
    }

    @Autowired(required = false)
    public void setAuditLogClient(AuditLogClient auditLogClient) {
        this.auditLogClient = auditLogClient;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    @Autowired(required = false)
    public void setInAppNotificationClient(InAppNotificationClient inAppNotificationClient) {
        this.inAppNotificationClient = inAppNotificationClient;
    }

    public HrAccountAdminService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            String fromEmail) {
        this(userRepository, passwordEncoder, mailSenderProvider, null, fromEmail, 28800L, false, true);
    }

    public HrAccountAdminService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<StringRedisTemplate> redisProvider,
            String fromEmail,
            long jwtExpirationSeconds) {
        this(userRepository, passwordEncoder, mailSenderProvider, redisProvider, fromEmail, jwtExpirationSeconds, false, true);
    }

    @Autowired
    public HrAccountAdminService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<StringRedisTemplate> redisProvider,
            @Value("${app.mail.from:no-reply@rikkei-jobs.vn}") String fromEmail,
            @Value("${app.jwt.expiration-seconds:28800}") long jwtExpirationSeconds,
            @Value("${app.mail.simulate-local:true}") boolean simulateLocal,
            @Value("${app.mail.enabled:true}") boolean emailEnabled) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSenderProvider = mailSenderProvider;
        this.redisProvider = redisProvider;
        this.fromEmail = fromEmail;
        this.jwtExpirationSeconds = jwtExpirationSeconds;
        this.simulateLocal = simulateLocal;
        this.emailEnabled = emailEnabled;
    }

    public static String generateTemporaryPassword() {
        List<Character> chars = new ArrayList<>();
        chars.add(UPPER.charAt(RANDOM.nextInt(UPPER.length())));
        chars.add(LOWER.charAt(RANDOM.nextInt(LOWER.length())));
        chars.add(DIGITS.charAt(RANDOM.nextInt(DIGITS.length())));
        chars.add(SPECIAL.charAt(RANDOM.nextInt(SPECIAL.length())));

        for (int i = 4; i < 12; i++) {
            chars.add(ALL_CHARS.charAt(RANDOM.nextInt(ALL_CHARS.length())));
        }
        Collections.shuffle(chars, RANDOM);
        StringBuilder sb = new StringBuilder();
        for (char c : chars) {
            sb.append(c);
        }
        return sb.toString();
    }

    public HrAccountAdminResponse createHrAccount(CreateHrAccountAdminRequest req) {
        return createHrAccount(req, null);
    }

    public HrAccountAdminResponse createHrAccount(CreateHrAccountAdminRequest req, UUID actorId) {
        // M1-09: Kiểm tra doanh nghiệp ngoài DB transaction để không giữ connection Hikari khi chờ HTTP
        if (companyStatusClient != null && req.companyId() != null
                && companyStatusClient.isCompanyLocked(req.companyId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Doanh nghiệp đang bị khóa, không thể thêm tài khoản HR mới");
        }
        return runInTx(() -> createHrAccountInTx(req, actorId));
    }

    private HrAccountAdminResponse createHrAccountInTx(CreateHrAccountAdminRequest req, UUID actorId) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã tồn tại");
        }

        String temporaryPassword = generateTemporaryPassword();

        User user = new User();
        user.setEmail(email);
        user.setFullName(req.fullName().trim());
        user.setCompanyId(req.companyId());
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setRole(UserRole.HR);
        user.setStatus(UserStatus.ACTIVE);
        user.setMustChangePassword(true);
        user.setFailedLoginCount(0);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());

        User saved = userRepository.save(user);

        log.info("Cấp tài khoản HR thành công cho userId: {}", saved.getId());

        boolean emailDispatched = shouldDispatchEmail();
        if (emailDispatched) {
            AfterCommitSupport.runAsyncAfterCommit(asyncExecutor, () ->
                    sendTemporaryPasswordEmail(email, req.fullName().trim(), temporaryPassword));
        } else {
            AfterCommitSupport.runAfterCommit(() -> recordSkippedHrEmail(email));
        }

        recordAudit(actorId, "HR_ACCOUNT_CREATED", saved.getId(), Map.of(
                "after", Map.of("role", UserRole.HR.name(), "status", saved.getStatus().name()),
                "metadata", Map.of(
                        "email", saved.getEmail(),
                        "companyId", saved.getCompanyId() != null ? saved.getCompanyId().toString() : "")));

        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    "HR",
                    "ACCOUNT_SECURITY",
                    "Chào mừng tài khoản HR đến với Rikkei Jobs",
                    "Tài khoản HR doanh nghiệp của bạn đã sẵn sàng. Vui lòng hoàn thiện hồ sơ doanh nghiệp và đổi mật khẩu ở lần đăng nhập đầu tiên.",
                    "/hr/company",
                    Map.of("kind", "HR_ACCOUNT_CREATED"),
                    "hr-created:" + saved.getId()));
        }

        return toResponse(saved, temporaryPassword, emailDispatched);
    }

    @Transactional
    public HrAccountAdminResponse lockHrAccount(UUID id, String reason) {
        return lockHrAccount(id, reason, null);
    }

    @Transactional
    public HrAccountAdminResponse lockHrAccount(UUID id, String reason, UUID actorId) {
        User user = userRepository.findById(id)
                .filter(this::isHrUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản HR"));

        UserStatus prevStatus = user.getStatus();
        user.setStatus(UserStatus.LOCKED);
        user.setLockedReason(reason);
        user.setLockedAt(Instant.now());
        user.setLockedUntil(Instant.parse("9999-12-31T23:59:59Z"));
        user.setUpdatedAt(Instant.now());

        User saved = userRepository.save(user);
        AfterCommitSupport.runAfterCommit(() -> markUserRevokedInRedis(saved.getId()));

        Map<String, Object> detail = new LinkedHashMap<>();
        if (reason != null && !reason.isBlank()) {
            detail.put("reason", reason.trim());
        }
        detail.put("before", Map.of("status", prevStatus != null ? prevStatus.name() : "ACTIVE"));
        detail.put("after", Map.of("status", saved.getStatus().name()));
        recordAudit(actorId, "HR_ACCOUNT_LOCKED", saved.getId(), detail);

        boolean companyLock = reason != null && reason.startsWith("[COMPANY_LOCK]");
        String cleanReason = companyLock ? reason.substring("[COMPANY_LOCK]".length()).trim() : (reason != null ? reason.trim() : "");
        dispatchHrLifecycleEmail(
                saved.getEmail(),
                companyLock ? "[Rikkei Jobs] Doanh nghiệp của bạn tạm thời bị khóa" : "[Rikkei Jobs] Tài khoản HR của bạn đã bị khóa",
                "Xin chào " + saved.getFullName() + ",\n\n"
                        + (companyLock
                                ? "Tài khoản doanh nghiệp mà bạn phụ trách đã bị Cán bộ vận hành tạm khóa, dẫn đến tài khoản HR của bạn tạm ngưng hoạt động.\n"
                                : "Tài khoản HR (" + saved.getEmail() + ") của bạn đã bị Cán bộ vận hành tạm khóa.\n")
                        + (!cleanReason.isBlank() ? "Lý do: " + cleanReason + "\n\n" : "\n")
                        + "Vui lòng liên hệ Cán bộ vận hành Rikkei Jobs để biết thêm chi tiết.");

        return toResponse(saved, null, false);
    }

    @Transactional
    public void deleteHrAccount(UUID id) {
        deleteHrAccount(id, null);
    }

    @Transactional
    public void deleteHrAccount(UUID id, UUID actorId) {
        User user = userRepository.findById(id)
                .filter(this::isHrUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản HR"));
        if (user.getCompanyId() != null) {
            long otherActiveHrs = userRepository.findHrAccountsByCompanyId(user.getCompanyId()).stream()
                    .filter(u -> !id.equals(u.getId()) && u.getStatus() == UserStatus.ACTIVE)
                    .count();
            if (otherActiveHrs == 0 && user.getStatus() == UserStatus.ACTIVE) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Không thể xóa tài khoản HR hoạt động cuối cùng của doanh nghiệp; vui lòng thêm HR thay thế hoặc khóa doanh nghiệp");
            }
        }
        String email = user.getEmail();
        String fullName = user.getFullName();
        userRepository.delete(user);
        AfterCommitSupport.runAfterCommit(() -> markUserRevokedInRedis(id));

        recordAudit(actorId, "HR_ACCOUNT_DELETED", id, Map.of(
                "metadata", Map.of("email", email != null ? email : "")));

        dispatchHrLifecycleEmail(
                email,
                "[Rikkei Jobs] Tài khoản HR của bạn đã bị xóa",
                "Xin chào " + (fullName != null ? fullName : email) + ",\n\n"
                        + "Tài khoản HR (" + email + ") của bạn trên hệ thống Rikkei Jobs đã được Cán bộ vận hành gỡ bỏ.\n"
                        + "Nếu bạn cần hỗ trợ, vui lòng liên hệ Cán bộ vận hành.");
    }

    public HrAccountAdminResponse unlockHrAccount(UUID id) {
        return unlockHrAccount(id, null);
    }

    public HrAccountAdminResponse unlockHrAccount(UUID id, UUID actorId) {
        UUID companyId = userRepository.findById(id)
                .filter(this::isHrUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản HR"))
                .getCompanyId();
        // M1-09: Kiểm tra doanh nghiệp ngoài DB transaction để không giữ connection Hikari khi chờ HTTP
        if (companyStatusClient != null && companyId != null
                && companyStatusClient.isCompanyLocked(companyId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Doanh nghiệp chủ quản đang bị khóa, vui lòng mở khóa doanh nghiệp trước");
        }
        return runInTx(() -> unlockHrAccountInTx(id, actorId));
    }

    private HrAccountAdminResponse unlockHrAccountInTx(UUID id, UUID actorId) {
        User user = userRepository.findById(id)
                .filter(this::isHrUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản HR"));

        UserStatus prevStatus = user.getStatus();
        user.setStatus(UserStatus.ACTIVE);
        user.setLockedReason(null);
        user.setLockedAt(null);
        user.setLockedUntil(null);
        user.setFailedLoginCount(0);
        user.setUpdatedAt(Instant.now());

        User saved = userRepository.save(user);
        AfterCommitSupport.runAfterCommit(() -> clearUserRevokedInRedis(saved.getId()));

        recordAudit(actorId, "HR_ACCOUNT_UNLOCKED", saved.getId(), Map.of(
                "before", Map.of("status", prevStatus != null ? prevStatus.name() : "LOCKED"),
                "after", Map.of("status", saved.getStatus().name())));

        dispatchHrLifecycleEmail(
                saved.getEmail(),
                "[Rikkei Jobs] Tài khoản HR của bạn đã được mở khóa",
                "Xin chào " + saved.getFullName() + ",\n\n"
                        + "Tài khoản HR (" + saved.getEmail() + ") của bạn đã được Cán bộ vận hành mở khóa. "
                        + "Bạn đã có thể đăng nhập và tiếp tục tuyển dụng trên Rikkei Jobs.");
        if (inAppNotificationClient != null) {
            AfterCommitSupport.runAfterCommit(() -> inAppNotificationClient.sendNotificationAsync(
                    saved.getId(),
                    "HR",
                    "ACCOUNT_SECURITY",
                    "Tài khoản HR của bạn đã được mở khóa",
                    "Cán bộ vận hành đã mở khóa tài khoản HR của bạn. Bạn có thể tiếp tục quản lý tin tuyển dụng ngay.",
                    "/hr/company",
                    Map.of("kind", "HR_ACCOUNT_UNLOCKED"),
                    null));
        }

        return toResponse(saved, null, false);
    }

    private void dispatchHrLifecycleEmail(String toEmail, String subject, String body) {
        if (toEmail == null || toEmail.isBlank()) return;
        if (!shouldDispatchEmail()) {
            AfterCommitSupport.runAfterCommit(() -> recordSkippedHrEmail(toEmail));
            return;
        }
        AfterCommitSupport.runAsyncAfterCommit(asyncExecutor, () -> {
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) return;
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromEmail);
                message.setTo(toEmail);
                message.setSubject(subject);
                message.setText(body);
                if (emailMetrics != null) {
                    emailMetrics.execute(
                            com.example.authservice.metrics.EmailMetrics.EmailTemplate.HR_ACCOUNT_CREATED,
                            () -> mailSender.send(message));
                } else {
                    mailSender.send(message);
                }
            } catch (Exception ex) {
                log.warn("Không gửi được email thông báo tài khoản HR tới {}: [{}] {}",
                        com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail),
                        ex.getClass().getSimpleName(),
                        com.example.authservice.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
            }
        });
    }

    private void recordAudit(UUID actorId, String action, UUID targetId, Map<String, Object> detail) {
        if (auditLogClient == null) {
            return;
        }
        auditLogClient.recordAdminAction(actorId, action, "HR_ACCOUNT", targetId, detail);
    }

    private boolean shouldDispatchEmail() {
        return emailEnabled && !simulateLocal && mailSenderProvider.getIfAvailable() != null;
    }

    private void recordSkippedHrEmail(String toEmail) {
        if (emailMetrics != null) {
            emailMetrics.recordSkipped(com.example.authservice.metrics.EmailMetrics.EmailTemplate.HR_ACCOUNT_CREATED);
        }
        if (simulateLocal || !emailEnabled) {
            log.info("[DEV MOCK] Bypassing SMTP HR account email to {} (simulate-local={}, email-enabled={}).",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail), simulateLocal, emailEnabled);
        }
    }

    private void markUserRevokedInRedis(UUID userId) {
        if (tokenRevocationService != null) {
            tokenRevocationService.markUserRevoked(userId);
            return;
        }
        if (redisProvider == null) return;
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            redis.opsForValue().set(
                    REVOKED_USER_KEY_PREFIX + userId,
                    "1",
                    java.time.Duration.ofSeconds(Math.max(604_800L, jwtExpirationSeconds)));
        } catch (Exception ex) {
            log.warn("Could not write revoked HR user key to Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    private void clearUserRevokedInRedis(UUID userId) {
        if (tokenRevocationService != null) {
            tokenRevocationService.clearUserRevoked(userId);
            return;
        }
        if (redisProvider == null) return;
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            redis.delete(REVOKED_USER_KEY_PREFIX + userId);
        } catch (Exception ex) {
            log.warn("Could not delete revoked HR user key from Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public HrAccountAdminResponse getHrAccount(UUID id) {
        User user = userRepository.findById(id)
                .filter(this::isHrUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản HR"));
        return toResponse(user, null, false);
    }

    @Transactional(readOnly = true)
    public List<HrAccountAdminResponse> listHrAccounts(UUID companyId) {
        List<User> hrUsers = userRepository.findHrAccountsByCompanyId(companyId);
        return hrUsers.stream()
                .map(u -> toResponse(u, null, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Long> countHrAccounts(List<UUID> companyIds) {
        if (companyIds == null || companyIds.isEmpty()) {
            return Collections.emptyMap();
        }
        if (companyIds.size() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng companyIds không được vượt quá 200");
        }

        Map<String, Long> result = new HashMap<>();
        for (UUID cid : companyIds) {
            result.put(cid.toString(), 0L);
        }

        List<Object[]> rows = userRepository.countHrAccountsByCompanyIds(companyIds);
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] != null) {
                UUID cid = (UUID) row[0];
                Long count = ((Number) row[1]).longValue();
                result.put(cid.toString(), count);
            }
        }
        return result;
    }

    private boolean isHrUser(User user) {
        return user != null && user.getRole() == UserRole.HR;
    }

    private boolean sendTemporaryPasswordEmail(String toEmail, String fullName, String temporaryPassword) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            if (emailMetrics != null) {
                emailMetrics.recordSkipped(com.example.authservice.metrics.EmailMetrics.EmailTemplate.HR_ACCOUNT_CREATED);
            }
            log.warn("⚠️ JavaMailSender chưa được cấu hình hoặc chưa khởi tạo bean. Bỏ qua gửi email tới {}",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail));
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("Thông tin tài khoản HR - Rikkei Jobs");
            message.setText("Xin chào " + fullName + ",\n\n"
                    + "Tài khoản HR của bạn tại Rikkei Jobs đã được tạo thành công.\n"
                    + "Thông tin đăng nhập:\n"
                    + "- Email: " + toEmail + "\n"
                    + "- Mật khẩu tạm thời: " + temporaryPassword + "\n\n"
                    + "Vui lòng đổi mật khẩu trong lần đăng nhập đầu tiên.\n\n"
                    + "Trân trọng,\nĐội ngũ Rikkei Jobs");
            if (emailMetrics != null) {
                emailMetrics.execute(
                        com.example.authservice.metrics.EmailMetrics.EmailTemplate.HR_ACCOUNT_CREATED,
                        () -> mailSender.send(message));
            } else {
                mailSender.send(message);
            }
            log.info("✅ Đã gửi email thông tin tài khoản HR thành công tới {}",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail));
            return true;
        } catch (Exception ex) {
            log.error("❌ Gửi email tới {} thất bại: [{}] {}",
                    com.example.authservice.metrics.EmailMetrics.maskEmail(toEmail),
                    ex.getClass().getSimpleName(),
                    com.example.authservice.metrics.EmailMetrics.sanitizeMessage(ex.getMessage()));
            return false;
        }
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        return new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(status -> action.get());
    }

    private HrAccountAdminResponse toResponse(User user, String temporaryPassword, boolean emailSent) {
        return new HrAccountAdminResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getCompanyId(),
                user.getStatus() != null ? user.getStatus().name() : "ACTIVE",
                user.getLockedReason(),
                user.getLockedAt(),
                user.isMustChangePassword(),
                user.getCreatedAt(),
                temporaryPassword,
                emailSent);
    }
}
