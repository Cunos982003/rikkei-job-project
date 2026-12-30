package com.example.authservice.service;

import com.example.authservice.entity.LoginHistory;
import com.example.authservice.entity.User;
import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class LoginHistoryService {

    private static final Logger log = LoggerFactory.getLogger(LoginHistoryService.class);
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private final LoginHistoryRepository loginHistoryRepository;
    private final UserRepository userRepository;

    public LoginHistoryService(
            LoginHistoryRepository loginHistoryRepository,
            UserRepository userRepository) {
        this.loginHistoryRepository = loginHistoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void recordSuccess(UUID userId, String email, HttpServletRequest request) {
        saveSafely(userId, email, STATUS_SUCCESS, null, request);
    }

    @Transactional
    public void recordFailure(String email, String failureReason, HttpServletRequest request) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isEmpty()) {
            return;
        }
        UUID userId = null;
        try {
            userId = userRepository.findByEmailIgnoreCase(normalizedEmail)
                    .map(User::getId)
                    .orElse(null);
        } catch (Exception ex) {
            log.debug("Could not resolve userId for failed login history: {}", ex.getMessage());
        }
        saveSafely(userId, normalizedEmail, STATUS_FAILED, failureReason, request);
    }

    @Transactional
    public void recordFailure(UUID userId, String email, String failureReason, HttpServletRequest request) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isEmpty() && userId == null) {
            return;
        }
        saveSafely(userId, normalizedEmail.isEmpty() ? "unknown" : normalizedEmail, STATUS_FAILED, failureReason, request);
    }

    private void saveSafely(
            UUID userId,
            String email,
            String status,
            String failureReason,
            HttpServletRequest explicitRequest) {
        try {
            String normalizedEmail = normalizeEmail(email);
            if (normalizedEmail.isEmpty()) {
                return;
            }
            HttpServletRequest req = explicitRequest != null ? explicitRequest : resolveCurrentRequest();
            String ipAddress = truncate(extractClientIp(req), 50);
            String userAgent = truncate(req != null ? req.getHeader("User-Agent") : null, 500);
            String safeReason = truncate(failureReason, 255);

            LoginHistory entry = new LoginHistory(
                    userId,
                    truncate(normalizedEmail, 255),
                    ipAddress,
                    userAgent,
                    status,
                    safeReason);
            loginHistoryRepository.saveAndFlush(entry);
        } catch (Exception ex) {
            log.warn("Failed to persist login history (status={}): {}", status, ex.getMessage());
        }
    }

    private HttpServletRequest resolveCurrentRequest() {
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servletAttrs) {
                return servletAttrs.getRequest();
            }
        } catch (Exception ignored) {
            // No active servlet request bound to current thread
        }
        return null;
    }

    static String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String remoteAddr = request.getRemoteAddr();
        String trimmedRemote = (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : null;

        if (isTrustedProxy(trimmedRemote)) {
            String forwardedFor = request.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                // M1-07: Duyệt X-Forwarded-For từ phải sang trái để bỏ qua trusted proxies và tránh spoof đầu chuỗi
                String[] parts = forwardedFor.split(",");
                String fallback = null;
                for (int i = parts.length - 1; i >= 0; i--) {
                    String candidate = parts[i].trim();
                    if (candidate.isBlank()) {
                        continue;
                    }
                    if (fallback == null) {
                        fallback = candidate;
                    }
                    if (!isTrustedProxy(candidate)) {
                        return candidate;
                    }
                }
                if (fallback != null) {
                    return fallback;
                }
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return realIp.trim();
            }
        }
        return trimmedRemote;
    }

    static boolean isTrustedProxy(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        try {
            InetAddress addr = InetAddress.getByName(remoteAddr);
            if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()) {
                return true;
            }
            byte[] raw = addr.getAddress();
            // IPv6 Unique Local Address (fc00::/7)
            return raw.length == 16 && (raw[0] & 0xfe) == 0xfc;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }
}
