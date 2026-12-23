package com.example.authservice.controller;

import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.dto.ApiResponse;
import com.example.authservice.dto.AuthResponse;
import com.example.authservice.dto.ChangePasswordRequest;
import com.example.authservice.dto.FirstTimePasswordRequest;
import com.example.authservice.dto.ForgotPasswordRequest;
import com.example.authservice.dto.LoginRequest;
import com.example.authservice.dto.MessageResponse;
import com.example.authservice.dto.ResetPasswordRequest;
import com.example.authservice.dto.SsoRequest;
import com.example.authservice.dto.UserDto;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.metrics.AuthEndpoint;
import com.example.authservice.metrics.AuthMetricsService;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.example.authservice.security.TokenRevocationService;
import com.example.authservice.service.HrAuthService;
import com.example.authservice.service.LoginHistoryService;
import com.example.authservice.service.SsoService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping({"/api/v1/auth", "/auth"})
public class AuthController {

    public static final String REFRESH_COOKIE_NAME = "rikkei_refresh_token";
    private static final String REFRESH_COOKIE_PATH = "/";

    private final SsoService ssoService;
    private final HrAuthService hrAuthService;
    private final UserRepository userRepository;
    private final AuthMetricsService authMetricsService;
    private final LoginHistoryService loginHistoryService;
    private final JwtTokenProvider jwtTokenProvider;
    private TokenRevocationService tokenRevocationService;
    private CompanyStatusClient companyStatusClient;

    @Autowired(required = false)
    public void setCompanyStatusClient(CompanyStatusClient companyStatusClient) {
        this.companyStatusClient = companyStatusClient;
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    public AuthController(
        SsoService ssoService,
        HrAuthService hrAuthService,
        UserRepository userRepository,
        AuthMetricsService authMetricsService,
        LoginHistoryService loginHistoryService,
        JwtTokenProvider jwtTokenProvider
    ) {
        this.ssoService = ssoService;
        this.hrAuthService = hrAuthService;
        this.userRepository = userRepository;
        this.authMetricsService = authMetricsService;
        this.loginHistoryService = loginHistoryService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Operation(summary = "Tạo mới / gửi SSO login")
    @PostMapping("/sso")
    public ResponseEntity<ApiResponse<AuthResponse>> ssoLogin(
            @Valid @RequestBody SsoRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        String ticket = request.ticket() == null ? null : request.ticket().trim();
        AuthResponse response = ssoService.authenticateWithTicket(ticket);
        if (response != null && response.user() != null) {
            loginHistoryService.recordSuccess(response.user().id(), response.user().email(), servletRequest);
            issueRefreshCookieForAuth(servletRequest, servletResponse, response);
        }
        authMetricsService.recordSuccess(AuthEndpoint.SSO);
        return ResponseEntity.ok(ApiResponse.success("Đăng nhập SSO thành công", response));
    }

    @Operation(summary = "Tạo mới / gửi HR login")
    @PostMapping({"/login", "/hr/login"})
    public ResponseEntity<ApiResponse<AuthResponse>> hrLogin(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        try {
            AuthResponse response = hrAuthService.login(request);
            if (response != null && response.user() != null) {
                loginHistoryService.recordSuccess(response.user().id(), response.user().email(), servletRequest);
                issueRefreshCookieForAuth(servletRequest, servletResponse, response);
            }
            AuthEndpoint endpoint = AuthEndpoint.fromUri(servletRequest != null ? servletRequest.getRequestURI() : null);
            authMetricsService.recordSuccess(endpoint != null ? endpoint : AuthEndpoint.LOGIN);
            return ResponseEntity.ok(ApiResponse.success("Đăng nhập thành công", response));
        } catch (SsoException ex) {
            loginHistoryService.recordFailure(request != null ? request.email() : null, ex.getMessage(), servletRequest);
            throw ex;
        }
    }

    @Operation(summary = "Yêu cầu đặt lại mật khẩu")
    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<MessageResponse>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authMetricsService.recordPasswordResetRequest();
        MessageResponse response = hrAuthService.forgotPassword(request);
        return ResponseEntity.ok(ApiResponse.success("Yêu cầu đặt lại mật khẩu đã được xử lý", response));
    }

    @Operation(summary = "Thay đổi mật khẩu")
    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<AuthResponse>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        User user = resolveAuthenticatedUser(authentication);
        AuthResponse response = hrAuthService.changePassword(user.getEmail(), request.currentPassword(), request.newPassword());
        if (response != null && response.user() != null) {
            issueRefreshCookieForAuth(servletRequest, servletResponse, response);
        }
        return ResponseEntity.ok(ApiResponse.success("Đổi mật khẩu thành công", response));
    }

    @Operation(summary = "Tạo mới / gửi first time mật khẩu")
    @PostMapping("/first-time-password")
    public ResponseEntity<ApiResponse<AuthResponse>> firstTimePassword(
            @Valid @RequestBody FirstTimePasswordRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        User user = resolveAuthenticatedUser(authentication);
        AuthResponse response = hrAuthService.firstTimePassword(user.getId(), request.newPassword());
        if (response != null && response.user() != null) {
            issueRefreshCookieForAuth(servletRequest, servletResponse, response);
        }
        return ResponseEntity.ok(ApiResponse.success("Đặt mật khẩu lần đầu thành công", response));
    }

    private ResponseEntity<ApiResponse<?>> unauthorizedRefresh(
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse,
            String code,
            String message
    ) {
        clearRefreshCookie(servletRequest, servletResponse);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, code, message));
    }

    @Operation(summary = "Làm mới phiên")
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<?>> refreshSession(
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        String rawRefreshToken = extractCookie(servletRequest, REFRESH_COOKIE_NAME);
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "REFRESH_TOKEN_MISSING", "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại");
        }

        Claims claims;
        try {
            claims = jwtTokenProvider.parseRefreshClaims(rawRefreshToken);
        } catch (JwtException | IllegalArgumentException ex) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "REFRESH_TOKEN_INVALID", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn");
        }

        String jti = claims.getId();
        if (jti == null || jti.isBlank()) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "REFRESH_TOKEN_INVALID", "Phiên đăng nhập không hợp lệ");
        }
        if (tokenRevocationService != null && tokenRevocationService.isRefreshTokenRevoked(jti)) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "TOKEN_REVOKED", "Phiên đăng nhập đã bị thu hồi, vui lòng đăng nhập lại");
        }

        UUID userId;
        try {
            String rawUserId = claims.get("userId", String.class);
            if (rawUserId == null || rawUserId.isBlank()) {
                rawUserId = claims.getSubject();
            }
            userId = UUID.fromString(rawUserId);
        } catch (Exception ex) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "REFRESH_TOKEN_INVALID", "Phiên đăng nhập không hợp lệ");
        }

        String sessionId = claims.get("sid", String.class);
        if (tokenRevocationService != null) {
            String revocationReason = tokenRevocationService.checkTokenRevocation(userId, claims.getIssuedAt(), sessionId);
            if (revocationReason != null) {
                return unauthorizedRefresh(servletRequest, servletResponse, "TOKEN_REVOKED", revocationReason);
            }
        }

        User user = userRepository.findById(userId).orElse(null);
        Instant now = Instant.now();
        if (user == null || (user.getStatus() == UserStatus.LOCKED
                && (user.getLockedUntil() == null || user.getLockedUntil().isAfter(now)))) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "ACCOUNT_UNAVAILABLE", "Tài khoản không khả dụng hoặc đã bị khóa");
        }
        if (user.getRole() == UserRole.HR && user.getCompanyId() != null
                && companyStatusClient != null && companyStatusClient.isCompanyLocked(user.getCompanyId())) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "ACCOUNT_UNAVAILABLE", "Doanh nghiệp của bạn đang bị khóa, vui lòng liên hệ Cán bộ vận hành");
        }

        if (tokenRevocationService != null
                && !tokenRevocationService.tryRevokeRefreshToken(jti, claims.getExpiration())) {
            return unauthorizedRefresh(servletRequest, servletResponse,
                    "TOKEN_REVOKED", "Phiên đăng nhập đã bị thu hồi, vui lòng đăng nhập lại");
        }

        Instant issuedAt = tokenRevocationService != null
                ? tokenRevocationService.nextValidIssuedAt(user.getId())
                : now;
        String activeSid = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : UUID.randomUUID().toString();
        String newAccessToken = jwtTokenProvider.generateToken(user, issuedAt, activeSid);
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(user.getId(), issuedAt, activeSid);
        writeRefreshCookie(servletRequest, servletResponse, newRefreshToken);

        AuthResponse response = new AuthResponse(
                newAccessToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                UserDto.from(user)
        );
        return ResponseEntity.ok(ApiResponse.success("Làm mới phiên đăng nhập thành công", response));
    }

    @Operation(summary = "Đăng xuất xác thực")
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            Authentication authentication,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        UUID userId = null;
        if (authentication != null && authentication.getName() != null) {
            try {
                userId = UUID.fromString(authentication.getName().trim());
            } catch (IllegalArgumentException ignored) {
                userId = userRepository.findByEmailIgnoreCase(authentication.getName().trim())
                        .map(User::getId)
                        .orElse(null);
            }
        }

        String rawRefreshToken = extractCookie(servletRequest, REFRESH_COOKIE_NAME);
        String sessionId = null;
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            try {
                Claims refreshClaims = jwtTokenProvider.parseRefreshClaims(rawRefreshToken);
                sessionId = refreshClaims.get("sid", String.class);
                if (tokenRevocationService != null) {
                    tokenRevocationService.revokeRefreshToken(refreshClaims.getId(), refreshClaims.getExpiration());
                }
                if (userId == null) {
                    String rawUid = refreshClaims.get("userId", String.class);
                    if (rawUid == null || rawUid.isBlank()) {
                        rawUid = refreshClaims.getSubject();
                    }
                    if (rawUid != null && !rawUid.isBlank()) {
                        userId = UUID.fromString(rawUid.trim());
                    }
                }
            } catch (Exception ignored) {
                // Cookie hết hạn/không hợp lệ vẫn tiếp tục xóa cookie ở trình duyệt
            }
        }

        if ((userId == null || sessionId == null || sessionId.isBlank()) && servletRequest != null) {
            String authHeader = servletRequest.getHeader(HttpHeaders.AUTHORIZATION);
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String bearerToken = authHeader.substring(7).trim();
                if (!bearerToken.isBlank()) {
                    try {
                        Claims accessClaims = jwtTokenProvider.getClaims(bearerToken);
                        if (sessionId == null || sessionId.isBlank()) {
                            sessionId = accessClaims.get("sid", String.class);
                        }
                        if (userId == null) {
                            String rawUid = accessClaims.get("userId", String.class);
                            if (rawUid == null || rawUid.isBlank()) {
                                rawUid = accessClaims.getSubject();
                            }
                            if (rawUid != null && !rawUid.isBlank()) {
                                userId = UUID.fromString(rawUid.trim());
                            }
                        }
                    } catch (Exception ignored) {
                        // Bỏ qua token đã hết hạn khi đăng xuất
                    }
                }
            }
        }

        // Chỉ thu hồi phiên hiện tại (sid) khi đăng xuất để không đá các thiết bị khác; chỉ fallback toàn user cho token cũ không có sid
        if (tokenRevocationService != null) {
            if (sessionId != null && !sessionId.isBlank()) {
                tokenRevocationService.revokeSession(sessionId);
            } else if (userId != null) {
                tokenRevocationService.markRevokedBeforeNow(userId);
            }
        }

        clearRefreshCookie(servletRequest, servletResponse);
        return ResponseEntity.ok(ApiResponse.success("Đăng xuất thành công", null));
    }

    @Operation(summary = "Đặt lại mật khẩu")
    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<MessageResponse>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        MessageResponse response = hrAuthService.resetPassword(request);
        authMetricsService.recordPasswordResetSuccess();
        return ResponseEntity.ok(ApiResponse.success("Đặt lại mật khẩu thành công", response));
    }

    @Operation(summary = "Lấy hiện tại người dùng")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserDto>> getCurrentUser(Authentication authentication) {
        User user = resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(ApiResponse.success("Lấy thông tin tài khoản thành công", UserDto.from(user)));
    }

    private User resolveAuthenticatedUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new SsoException(ErrorCode.INVALID_CREDENTIALS, "Yêu cầu xác thực đăng nhập");
        }
        String principal = authentication.getName().trim();
        try {
            UUID userId = UUID.fromString(principal);
            User user = userRepository.findById(userId).orElse(null);
            if (user != null) {
                return user;
            }
        } catch (IllegalArgumentException ignored) {
            // principal may be an email instead of UUID
        }

        return userRepository.findByEmailIgnoreCase(principal)
            .orElseThrow(() -> new SsoException(ErrorCode.INVALID_CREDENTIALS, "Không tìm thấy tài khoản người dùng"));
    }

    private void issueRefreshCookieForAuth(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthResponse authResponse
    ) {
        if (response == null || authResponse == null || authResponse.user() == null) {
            return;
        }
        Instant issuedAt = Instant.now();
        String sessionId = null;
        if (authResponse.accessToken() != null && !authResponse.accessToken().isBlank()) {
            try {
                Claims claims = jwtTokenProvider.getClaims(authResponse.accessToken());
                var tokenIat = claims.getIssuedAt();
                if (tokenIat != null) {
                    issuedAt = tokenIat.toInstant();
                }
                sessionId = claims.get("sid", String.class);
            } catch (Exception ignored) {
                // fallback Instant.now()
            }
        }
        String refreshToken = jwtTokenProvider.generateRefreshToken(authResponse.user().id(), issuedAt, sessionId);
        writeRefreshCookie(request, response, refreshToken);
    }

    private void writeRefreshCookie(HttpServletRequest request, HttpServletResponse response, String token) {
        if (response == null || token == null || token.isBlank()) {
            return;
        }
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, token)
                .httpOnly(true)
                .secure(isSecureRequest(request))
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(jwtTokenProvider.getRefreshExpirationSeconds())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletRequest request, HttpServletResponse response) {
        if (response == null) {
            return;
        }
        boolean secure = isSecureRequest(request);
        for (String path : new String[] { REFRESH_COOKIE_PATH, "/api/v1/auth", "/auth" }) {
            ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                    .httpOnly(true)
                    .secure(secure)
                    .sameSite("Lax")
                    .path(path)
                    .maxAge(0)
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        }
    }

    private static boolean isSecureRequest(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        return request.isSecure() || "https".equalsIgnoreCase(forwardedProto);
    }

    private static String extractCookie(HttpServletRequest request, String name) {
        if (request == null || request.getCookies() == null || name == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
