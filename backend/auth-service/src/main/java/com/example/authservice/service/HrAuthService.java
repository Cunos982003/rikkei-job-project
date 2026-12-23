package com.example.authservice.service;

import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.client.InAppNotificationClient;
import com.example.authservice.dto.AuthResponse;
import com.example.authservice.dto.ForgotPasswordRequest;
import com.example.authservice.dto.LoginRequest;
import com.example.authservice.dto.MessageResponse;
import com.example.authservice.dto.ResetPasswordRequest;
import com.example.authservice.dto.UserDto;
import com.example.authservice.entity.PasswordResetToken;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.repository.PasswordResetTokenRepository;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.example.authservice.security.TokenRevocationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class HrAuthService {

    private static final Logger log = LoggerFactory.getLogger(HrAuthService.class);
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MINUTES = 15L;
    private static final long RESET_TOKEN_EXPIRATION_MINUTES = 30L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final EmailService emailService;
    private TokenRevocationService tokenRevocationService;
    private InAppNotificationClient inAppNotificationClient;
    private TransactionTemplate transactionTemplate;
    private CompanyStatusClient companyStatusClient;

    @Autowired(required = false)
    public void setCompanyStatusClient(CompanyStatusClient companyStatusClient) {
        this.companyStatusClient = companyStatusClient;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    @Autowired(required = false)
    public void setInAppNotificationClient(InAppNotificationClient inAppNotificationClient) {
        this.inAppNotificationClient = inAppNotificationClient;
    }

    public HrAuthService(
            UserRepository userRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            EmailService emailService) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.emailService = emailService;
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.email() != null ? request.email().trim().toLowerCase(Locale.ROOT) : "";
        User snapshot = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"));

        if (snapshot.getPasswordHash() == null || snapshot.getPasswordHash().isBlank()) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác");
        }

        final String snapshotHash = snapshot.getPasswordHash();
        final boolean snapshotMatches = passwordEncoder.matches(request.password(), snapshotHash);
        final String preEncodedUpgrade = (snapshotMatches && passwordEncoder.upgradeEncoding(snapshotHash))
                ? passwordEncoder.encode(request.password())
                : null;

        record LoginOutcome(User user, SsoException error, User autoLockedUser) {}

        LoginOutcome outcome = executeInTx(() -> {
            User user = userRepository.findByEmailForUpdate(email)
                    .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"));

            if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
                return new LoginOutcome(null,
                        new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"),
                        null);
            }

            Instant now = Instant.now();
            boolean matches = snapshotHash.equals(user.getPasswordHash())
                    ? snapshotMatches
                    : passwordEncoder.matches(request.password(), user.getPasswordHash());

            if (user.getStatus() == UserStatus.LOCKED && user.getLockedReason() != null) {
                if (!matches) {
                    return new LoginOutcome(null,
                            new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"),
                            null);
                }
                log.warn("Login attempt for manually locked account (userId={})", user.getId());
                return new LoginOutcome(null,
                        new SsoException(
                                ErrorCode.ACCOUNT_LOCKED,
                                "Tài khoản đã bị khoá. Vui lòng liên hệ cán bộ để được mở khoá."),
                        null);
            }

            if (user.getStatus() == UserStatus.LOCKED
                    || (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now))) {
                if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
                    long remainingMinutes = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
                    log.warn("Login attempt for locked account (userId={}), locked until {}", user.getId(), user.getLockedUntil());
                    return new LoginOutcome(null,
                            new SsoException(
                                    ErrorCode.ACCOUNT_LOCKED,
                                    "Tài khoản đã bị tạm khóa do nhập sai mật khẩu 5 lần liên tiếp. Vui lòng thử lại sau "
                                            + remainingMinutes + " phút."),
                            null);
                }
                if (user.getLockedReason() == null) {
                    user.setStatus(UserStatus.ACTIVE);
                    user.setFailedLoginCount(0);
                    user.setLockedUntil(null);
                }
            }

            if (!matches) {
                int failedAttempts = user.getFailedLoginCount() + 1;
                user.setFailedLoginCount(failedAttempts);

                if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                    user.setStatus(UserStatus.LOCKED);
                    user.setLockedUntil(now.plus(Duration.ofMinutes(LOCKOUT_DURATION_MINUTES)));
                    user.setFailedLoginCount(MAX_FAILED_ATTEMPTS);
                    User lockedUser = userRepository.saveAndFlush(user);
                    log.warn("Account (userId={}) exceeded max failed attempts, locked for 15 minutes", user.getId());
                    return new LoginOutcome(null,
                            new SsoException(
                                    ErrorCode.ACCOUNT_LOCKED,
                                    "Tài khoản đã bị tạm khóa 15 phút do nhập sai mật khẩu 5 lần liên tiếp."),
                            lockedUser);
                }

                userRepository.saveAndFlush(user);
                return new LoginOutcome(null,
                        new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"),
                        null);
            }

            if (snapshotHash.equals(user.getPasswordHash()) && preEncodedUpgrade != null) {
                user.setPasswordHash(preEncodedUpgrade);
            } else if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
                user.setPasswordHash(passwordEncoder.encode(request.password()));
            }

            user.setStatus(UserStatus.ACTIVE);
            user.setFailedLoginCount(0);
            user.setLockedUntil(null);
            user.setUpdatedAt(now);
            User saved = userRepository.saveAndFlush(user);
            return new LoginOutcome(saved, null, null);
        });

        if (outcome.autoLockedUser() != null) {
            User lockedUser = outcome.autoLockedUser();
            notifySecurityEvent(
                    lockedUser,
                    "Cảnh báo bảo mật: Tài khoản tạm khóa 15 phút",
                    "Tài khoản " + lockedUser.getEmail() + " vừa bị tạm khóa 15 phút do nhập sai mật khẩu 5 lần liên tiếp. "
                            + "Nếu không phải bạn thực hiện, vui lòng đổi mật khẩu ngay sau khi mở khóa.",
                    "ACCOUNT_AUTO_LOCKED");
        }
        if (outcome.error() != null) {
            throw outcome.error();
        }

        User saved = outcome.user();
        if (saved.getRole() == UserRole.HR && saved.getCompanyId() != null
                && companyStatusClient != null && companyStatusClient.isCompanyLocked(saved.getCompanyId())) {
            log.warn("Blocked login for HR userId={} because company {} is LOCKED", saved.getId(), saved.getCompanyId());
            throw new SsoException(
                    ErrorCode.ACCOUNT_LOCKED,
                    "Doanh nghiệp của bạn đang bị khóa. Vui lòng liên hệ Cán bộ vận hành để được hỗ trợ.");
        }

        Instant issuedAt = tokenRevocationService != null
                ? tokenRevocationService.nextValidIssuedAt(saved.getId())
                : Instant.now();
        String accessToken = jwtTokenProvider.generateToken(saved, issuedAt);
        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                UserDto.from(saved));
    }

    public AuthResponse changePassword(String email, String currentPassword, String newPassword) {
        if (newPassword == null || newPassword.length() < 8 || !newPassword.matches(".*[A-Za-z].*")
                || !newPassword.matches(".*[0-9].*")) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS,
                    "Mật khẩu phải có độ dài tối thiểu 8 ký tự, bao gồm cả chữ cái và chữ số");
        }

        User snapshot = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"));

        if (snapshot.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, snapshot.getPasswordHash())) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS, "Mật khẩu hiện tại không chính xác");
        }

        final String snapshotHash = snapshot.getPasswordHash();
        final String encodedPassword = passwordEncoder.encode(newPassword);

        User saved = executeInTx(() -> {
            User user = userRepository.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Email hoặc mật khẩu không chính xác"));
            if (user.getPasswordHash() == null
                    || (!snapshotHash.equals(user.getPasswordHash())
                            && !passwordEncoder.matches(currentPassword, user.getPasswordHash()))) {
                throw new SsoException(ErrorCode.INVALID_CREDENTIALS, "Mật khẩu hiện tại không chính xác");
            }
            user.setPasswordHash(encodedPassword);
            user.setMustChangePassword(false);
            user.setUpdatedAt(Instant.now());
            return userRepository.save(user);
        });

        Instant issuedAt = revokePreviousAndComputeNextIssuedAt(saved.getId());
        notifySecurityEvent(
                saved,
                "Mật khẩu tài khoản Rikkei Jobs vừa được thay đổi",
                "Mật khẩu cho tài khoản " + saved.getEmail() + " vừa được thay đổi thành công. "
                        + "Các phiên đăng nhập cũ đã tự động đăng xuất. Nếu không phải bạn thực hiện, hãy liên hệ quản trị viên ngay.",
                "PASSWORD_CHANGED");
        String newToken = jwtTokenProvider.generateToken(saved, issuedAt);
        return new AuthResponse(
                newToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                UserDto.from(saved));
    }

    public AuthResponse firstTimePassword(UUID userId, String newPassword) {
        if (newPassword == null || newPassword.length() < 8 || !newPassword.matches(".*[A-Za-z].*")
                || !newPassword.matches(".*[0-9].*")) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS,
                    "Mật khẩu phải có độ dài tối thiểu 8 ký tự, bao gồm cả chữ cái và chữ số");
        }

        final String encodedPassword = passwordEncoder.encode(newPassword);

        User saved = executeInTx(() -> {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Không tìm thấy tài khoản người dùng"));

            if (!user.isMustChangePassword()) {
                throw new SsoException(ErrorCode.CONFLICT, "Tài khoản đã thiết lập mật khẩu trước đó, vui lòng sử dụng chức năng đổi mật khẩu");
            }

            user.setPasswordHash(encodedPassword);
            user.setMustChangePassword(false);
            user.setUpdatedAt(Instant.now());
            return userRepository.save(user);
        });

        Instant issuedAt = revokePreviousAndComputeNextIssuedAt(saved.getId());
        notifySecurityEvent(
                saved,
                "Mật khẩu tài khoản Rikkei Jobs vừa được thay đổi",
                "Mật khẩu cho tài khoản " + saved.getEmail() + " vừa được thay đổi thành công. "
                        + "Các phiên đăng nhập cũ đã tự động đăng xuất. Nếu không phải bạn thực hiện, hãy liên hệ quản trị viên ngay.",
                "PASSWORD_CHANGED");
        String newToken = jwtTokenProvider.generateToken(saved, issuedAt);
        return new AuthResponse(
                newToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                UserDto.from(saved));
    }

    public MessageResponse forgotPassword(ForgotPasswordRequest request) {
        String email = request.email() != null ? request.email().trim().toLowerCase(Locale.ROOT) : "";

        userRepository.findByEmailIgnoreCase(email).ifPresent(user -> {
            if (user.getPasswordHash() != null && !user.getPasswordHash().isBlank()) {
                String rawToken = generateSecureToken();
                String tokenHash = hashToken(rawToken);
                Instant now = Instant.now();
                Instant expiresAt = now.plus(Duration.ofMinutes(RESET_TOKEN_EXPIRATION_MINUTES));

                PasswordResetToken savedToken = executeInTx(() ->
                        passwordResetTokenRepository.save(new PasswordResetToken(user.getId(), tokenHash, expiresAt, now)));

                try {
                    emailService.sendPasswordResetEmail(user.getEmail(), rawToken);
                    log.info("Security audit: Password reset email dispatched. userId={}, traceId={}",
                            user.getId(), org.slf4j.MDC.get("traceId"));
                } catch (RuntimeException ex) {
                    if (savedToken != null && savedToken.getId() != null) {
                        executeInTx(() -> {
                            passwordResetTokenRepository.deleteById(savedToken.getId());
                            return null;
                        });
                    }
                    throw ex;
                }
            }
        });

        return new MessageResponse("Nếu email tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi.");
    }

    public MessageResponse resetPassword(ResetPasswordRequest request) {
        String rawToken = request.token() != null ? request.token().trim() : "";
        if (rawToken.isBlank()) {
            throw new SsoException(ErrorCode.RESET_TOKEN_INVALID, "Mã đặt lại mật khẩu không được để trống");
        }

        if (request.newPassword() == null || request.newPassword().length() < 8
                || !request.newPassword().matches(".*[A-Za-z].*") || !request.newPassword().matches(".*[0-9].*")) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS,
                    "Mật khẩu phải có độ dài tối thiểu 8 ký tự, bao gồm cả chữ cái và chữ số");
        }

        final String tokenHash = hashToken(rawToken);
        final String encodedPassword = passwordEncoder.encode(request.newPassword());

        User savedUser = executeInTx(() -> {
            PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHashForUpdate(tokenHash)
                    .orElseThrow(() -> new SsoException(ErrorCode.RESET_TOKEN_INVALID,
                            "Mã đặt lại mật khẩu không hợp lệ"));

            if (resetToken.isUsed()) {
                throw new SsoException(ErrorCode.RESET_TOKEN_ALREADY_USED, "Mã đặt lại mật khẩu đã được sử dụng");
            }

            if (resetToken.isExpired()) {
                throw new SsoException(ErrorCode.RESET_TOKEN_EXPIRED,
                        "Mã đặt lại mật khẩu đã hết hạn (chỉ có hiệu lực trong 30 phút)");
            }

            User user = userRepository.findById(resetToken.getUserId())
                    .orElseThrow(() -> new SsoException(ErrorCode.RESET_TOKEN_INVALID,
                            "Không tìm thấy tài khoản tương ứng với mã đặt lại mật khẩu"));

            Instant now = Instant.now();
            user.setPasswordHash(encodedPassword);
            user.setMustChangePassword(false);
            user.setUpdatedAt(now);

            boolean manuallyLocked = user.getLockedReason() != null || user.getLockedAt() != null;
            if (!manuallyLocked) {
                user.setStatus(UserStatus.ACTIVE);
                user.setFailedLoginCount(0);
                user.setLockedUntil(null);
            }
            User updated = userRepository.save(user);

            resetToken.setUsedAt(now);
            passwordResetTokenRepository.save(resetToken);
            passwordResetTokenRepository.invalidateAllUnusedTokensForUser(updated.getId(), now);
            return updated;
        });

        if (tokenRevocationService != null) {
            tokenRevocationService.markRevokedBeforeNow(savedUser.getId());
        }

        if (savedUser.getId() != null) {
            org.slf4j.MDC.put("userId", savedUser.getId().toString());
        }
        log.info("Security audit: Password reset completed successfully. userId={}, traceId={}",
                savedUser.getId(), org.slf4j.MDC.get("traceId"));
        notifySecurityEvent(
                savedUser,
                "Đặt lại mật khẩu tài khoản Rikkei Jobs thành công",
                "Mật khẩu cho tài khoản " + savedUser.getEmail() + " vừa được đặt lại thành công. "
                        + "Tất cả phiên đăng nhập trước đó đã bị thu hồi.",
                "PASSWORD_RESET_COMPLETED");

        return new MessageResponse("Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới.");
    }

    private <T> T executeInTx(java.util.function.Supplier<T> action) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    private void notifySecurityEvent(User user, String title, String body, String kind) {
        if (user == null) return;
        String greeting = (user.getFullName() != null && !user.getFullName().isBlank()) ? user.getFullName().trim() : user.getEmail();
        try {
            emailService.sendSecurityNoticeEmail(
                    user.getEmail(),
                    "[Rikkei Jobs] " + title,
                    "Xin chào " + greeting + ",\n\n" + body + "\n\nTrân trọng,\nĐội ngũ Rikkei Jobs");
        } catch (Exception ex) {
            log.warn("Không gửi được email cảnh báo bảo mật ({}): {}", kind, ex.getMessage());
        }
        if (inAppNotificationClient != null && user.getId() != null) {
            inAppNotificationClient.sendNotificationAsync(
                    user.getId(),
                    user.getRole() != null ? user.getRole().name() : null,
                    "ACCOUNT_SECURITY",
                    title,
                    body,
                    null,
                    java.util.Map.of("kind", kind),
                    null);
        }
    }

    private Instant revokePreviousAndComputeNextIssuedAt(UUID userId) {
        if (tokenRevocationService != null) {
            long revokedAt = tokenRevocationService.markRevokedBeforeNow(userId);
            return Instant.ofEpochSecond(revokedAt + 1);
        }
        return Instant.now();
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private String hashToken(String token) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
