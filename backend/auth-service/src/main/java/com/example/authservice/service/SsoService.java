package com.example.authservice.service;

import com.example.authservice.client.lms.LmsClient;
import com.example.authservice.client.lms.LmsUserResponse;
import com.example.authservice.dto.AuthResponse;
import com.example.authservice.dto.UserDto;
import com.example.authservice.entity.UsedSsoTicket;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.repository.UsedSsoTicketRepository;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.example.authservice.security.RoleMapper;
import com.example.authservice.security.TokenRevocationService;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SsoService {

    private static final Logger log = LoggerFactory.getLogger(SsoService.class);
    private static final long TICKET_EXPIRATION_SECONDS = 60L;

    private final LmsClient lmsClient;
    private final UsedSsoTicketRepository usedSsoTicketRepository;
    private final UserRepository userRepository;
    private final RoleMapper roleMapper;
    private final JwtTokenProvider jwtTokenProvider;
    private LoginHistoryService loginHistoryService;
    private SsoTicketConsumptionService ssoTicketConsumptionService;
    private TokenRevocationService tokenRevocationService;
    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    @Autowired(required = false)
    public void setLoginHistoryService(LoginHistoryService loginHistoryService) {
        this.loginHistoryService = loginHistoryService;
    }

    @Autowired(required = false)
    public void setSsoTicketConsumptionService(SsoTicketConsumptionService ssoTicketConsumptionService) {
        this.ssoTicketConsumptionService = ssoTicketConsumptionService;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    public SsoService(
            LmsClient lmsClient,
            UsedSsoTicketRepository usedSsoTicketRepository,
            UserRepository userRepository,
            RoleMapper roleMapper,
            JwtTokenProvider jwtTokenProvider) {
        this.lmsClient = lmsClient;
        this.usedSsoTicketRepository = usedSsoTicketRepository;
        this.userRepository = userRepository;
        this.roleMapper = roleMapper;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    public AuthResponse authenticateWithTicket(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new SsoException(ErrorCode.TICKET_INVALID, "Ticket is required and cannot be blank");
        }

        Instant now = Instant.now();

        if (usedSsoTicketRepository.existsByTicket(ticket)) {
            log.warn("Security audit: Rejected replayed SSO ticket. traceId={}", org.slf4j.MDC.get("traceId"));
            throw new SsoException(ErrorCode.TICKET_ALREADY_USED, "SSO ticket has already been used");
        }

        LmsUserResponse lmsResponse;
        try {
            lmsResponse = lmsClient.verifyTicket(ticket);
        } catch (SsoException ex) {
            log.warn("Mock LMS verification failed: {}. traceId={}", ex.getMessage(), org.slf4j.MDC.get("traceId"));
            throw ex;
        }

        if (lmsResponse == null || lmsResponse.lmsUserId() == null || lmsResponse.lmsUserId().isBlank()
                || lmsResponse.email() == null || lmsResponse.email().isBlank()
                || lmsResponse.fullName() == null || lmsResponse.fullName().isBlank()) {
            throw new SsoException(ErrorCode.TICKET_INVALID, "Mock LMS returned empty or invalid user data");
        }

        Instant issuedAt = lmsResponse.getIssuedAtInstant();
        if (issuedAt == null) {
            throw new SsoException(ErrorCode.TICKET_INVALID, "Mock LMS response is missing a valid issuedAt timestamp");
        }

        long ageInSeconds = Duration.between(issuedAt, now).getSeconds();
        if (ageInSeconds < -5 || ageInSeconds > TICKET_EXPIRATION_SECONDS) {
            log.warn("Security audit: SSO ticket expired or invalid timestamp: issuedAt={}, ageSeconds={}, traceId={}",
                    issuedAt, ageInSeconds, org.slf4j.MDC.get("traceId"));
            throw new SsoException(ErrorCode.TICKET_EXPIRED, "SSO ticket has expired (valid for 60 seconds)");
        }

        String role = roleMapper.mapAndValidateLmsRole(lmsResponse.role());

        if (ssoTicketConsumptionService != null) {
            ssoTicketConsumptionService.consumeTicket(ticket, now);
        } else {
            try {
                usedSsoTicketRepository.saveAndFlush(new UsedSsoTicket(ticket, now));
            } catch (DataIntegrityViolationException ex) {
                log.warn("Security audit: SSO ticket replay prevented in concurrent request. traceId={}",
                        org.slf4j.MDC.get("traceId"));
                throw new SsoException(ErrorCode.TICKET_ALREADY_USED, "Vé SSO đã được sử dụng");
            }
        }

        User user;
        try {
            user = executeInTx(() -> findOrCreateUser(lmsResponse, role, now));
        } catch (LockedUserRejectedException locked) {
            if (loginHistoryService != null) {
                loginHistoryService.recordFailure(locked.userId, locked.email, "Tài khoản đã bị khoá", null);
            }
            throw new SsoException(
                    ErrorCode.ACCOUNT_LOCKED,
                    "Tài khoản đã bị khoá. Vui lòng liên hệ cán bộ để được mở khoá.");
        }

        if (user.getId() != null) {
            org.slf4j.MDC.put("userId", user.getId().toString());
        }
        log.info("Security audit: SSO login successful. userId={}, role={}, traceId={}",
                user.getId(), user.getRole() != null ? user.getRole().withPrefix() : role, org.slf4j.MDC.get("traceId"));
        Instant tokenIssuedAt = tokenRevocationService != null
                ? tokenRevocationService.nextValidIssuedAt(user.getId())
                : Instant.now();
        String accessToken = jwtTokenProvider.generateToken(user, tokenIssuedAt);

        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                UserDto.from(user));
    }

    private User findOrCreateUser(LmsUserResponse lmsResponse, String role, Instant now) {
        String normalizedEmail = lmsResponse.email().trim().toLowerCase(Locale.ROOT);
        String trimmedFullName = lmsResponse.fullName().trim();

        return userRepository.findByLmsUserId(lmsResponse.lmsUserId())
                .map(existingUser -> {
                    if (isActiveLock(existingUser, now)) {
                        throw new LockedUserRejectedException(existingUser.getId(), existingUser.getEmail());
                    }
                    existingUser.setEmail(normalizedEmail);
                    existingUser.setFullName(trimmedFullName);
                    if (!isProtectedLocalRole(existingUser.getRole())) {
                        existingUser.setRole(role);
                    }
                    existingUser.setUpdatedAt(now);
                    existingUser.setFailedLoginCount(0);
                    if (existingUser.getPasswordHash() == null || existingUser.getPasswordHash().isBlank()) {
                        existingUser.setMustChangePassword(false);
                    }
                    return userRepository.save(existingUser);
                })
                .orElseGet(() -> userRepository.findByEmailIgnoreCase(normalizedEmail)
                        .map(existingEmailUser -> {
                            if (isActiveLock(existingEmailUser, now)) {
                                throw new LockedUserRejectedException(
                                        existingEmailUser.getId(),
                                        existingEmailUser.getEmail());
                            }
                            if (existingEmailUser.getPasswordHash() != null
                                    && !existingEmailUser.getPasswordHash().isBlank()) {
                                throw new SsoException(ErrorCode.TICKET_INVALID,
                                        "Email này đã được đăng ký cho tài khoản sử dụng mật khẩu riêng");
                            }
                            existingEmailUser.setEmail(normalizedEmail);
                            existingEmailUser.setLmsUserId(lmsResponse.lmsUserId());
                            existingEmailUser.setFullName(trimmedFullName);
                            if (!isProtectedLocalRole(existingEmailUser.getRole())) {
                                existingEmailUser.setRole(role);
                            }
                            existingEmailUser.setUpdatedAt(now);
                            existingEmailUser.setFailedLoginCount(0);
                            existingEmailUser.setMustChangePassword(false);
                            return userRepository.save(existingEmailUser);
                        })
                        .orElseGet(() -> {
                            User newUser = new User(
                                    lmsResponse.lmsUserId(),
                                    normalizedEmail,
                                    trimmedFullName,
                                    role,
                                    null,
                                    now,
                                    now);
                            newUser.setStatus(UserStatus.ACTIVE);
                            newUser.setMustChangePassword(false);
                            newUser.setFailedLoginCount(0);
                            newUser.setLockedUntil(null);
                            return userRepository.save(newUser);
                        }));
    }

    private static boolean isActiveLock(User user, Instant now) {
        if (user.getStatus() != UserStatus.LOCKED) {
            return false;
        }
        if (user.getLockedReason() == null
                && user.getLockedUntil() != null
                && !user.getLockedUntil().isAfter(now)) {
            user.setStatus(UserStatus.ACTIVE);
            user.setFailedLoginCount(0);
            user.setLockedUntil(null);
            return false;
        }
        return true;
    }

    private <T> T executeInTx(java.util.function.Supplier<T> action) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    private static final class LockedUserRejectedException extends RuntimeException {
        private final UUID userId;
        private final String email;

        private LockedUserRejectedException(UUID userId, String email) {
            this.userId = userId;
            this.email = email;
        }
    }

    private static boolean isProtectedLocalRole(UserRole currentRole) {
        return currentRole == UserRole.ADMIN || currentRole == UserRole.STAFF;
    }
}
