package com.example.authservice;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.example.authservice.security.TokenRevocationService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKey;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(SecurityIntegrationTest.TestEndpointConfig.class)
class SecurityIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private TokenRevocationService tokenRevocationService;

    @Value("${app.jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}")
    private String jwtSecret;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    private final Map<String, String> redisStore = new ConcurrentHashMap<>();

    @TestConfiguration
    static class TestEndpointConfig {
        @RestController
        @RequestMapping("/api/v1/test")
        static class TestSecuredController {
            @GetMapping("/admin-only")
            @PreAuthorize("hasRole('ADMIN')")
            public ResponseEntity<Map<String, String>> adminEndpoint() {
                return ResponseEntity.ok(Map.of("status", "SUCCESS", "role", "ROLE_ADMIN"));
            }

            @GetMapping("/hr-only")
            @PreAuthorize("hasRole('HR')")
            public ResponseEntity<Map<String, String>> hrEndpoint() {
                return ResponseEntity.ok(Map.of("status", "SUCCESS", "role", "ROLE_HR"));
            }
        }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        redisStore.clear();
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenAnswer(inv -> redisStore.get(inv.<String>getArgument(0)));
        when(valueOps.multiGet(anyList())).thenAnswer(inv -> {
            List<String> keys = inv.getArgument(0);
            return keys.stream().map(redisStore::get).toList();
        });
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            String v = inv.getArgument(1);
            return redisStore.putIfAbsent(k, v) == null;
        });
        org.mockito.Mockito.doAnswer(inv -> {
            redisStore.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(redisTemplate.hasKey(anyString())).thenAnswer(inv -> redisStore.containsKey(inv.<String>getArgument(0)));
        when(redisTemplate.delete(anyString())).thenAnswer(inv -> redisStore.remove(inv.<String>getArgument(0)) != null);

        mockMvc = MockMvcBuilders
            .webAppContextSetup(context)
            .apply(SecurityMockMvcConfigurers.springSecurity())
            .build();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("1. Không có JWT truy cập endpoint bảo vệ - trả 401 UNAUTHORIZED")
    void protectedEndpointWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
            .andExpect(jsonPath("$.status", is(401)));
    }

    @Test
    @DisplayName("2. JWT có chữ ký hoặc định dạng không hợp lệ - trả 401 UNAUTHORIZED")
    void protectedEndpointWithInvalidSignatureReturns401() throws Exception {
        String forgedToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4ifQ.invalid_sig";

        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + forgedToken))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));
    }

    @Test
    @DisplayName("3. JWT đã hết hạn - trả 401 UNAUTHORIZED")
    void protectedEndpointWithExpiredTokenReturns401() throws Exception {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);

        String expiredToken = Jwts.builder()
            .subject(UUID.randomUUID().toString())
            .claim("role", "ROLE_CANDIDATE")
            .issuedAt(Date.from(Instant.now().minusSeconds(7200)))
            .expiration(Date.from(Instant.now().minusSeconds(3600)))
            .signWith(key)
            .compact();

        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));
    }

    @Test
    @DisplayName("4. User có role không đủ quyền - trả 403 FORBIDDEN")
    void userWithInsufficientRoleReturns403() throws Exception {
        User candidate = new User(
            "lms-cand-01",
            "candidate@rikkei.vn",
            "Candidate User",
            "ROLE_CANDIDATE",
            Instant.now(),
            Instant.now()
        );
        candidate = userRepository.save(candidate);

        String token = jwtTokenProvider.generateToken(candidate);

        mockMvc.perform(get("/api/v1/test/admin-only")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code", is("FORBIDDEN")))
            .andExpect(jsonPath("$.status", is(403)));
    }

    @Test
    @DisplayName("5. User có role phù hợp - truy cập thành công 200 OK")
    void userWithMatchingRoleReturns200() throws Exception {
        User admin = new User(
            "lms-admin-01",
            "admin@rikkei.vn",
            "Administrator",
            "ROLE_ADMIN",
            Instant.now(),
            Instant.now()
        );
        admin = userRepository.save(admin);

        String token = jwtTokenProvider.generateToken(admin);

        mockMvc.perform(get("/api/v1/test/admin-only")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status", is("SUCCESS")))
            .andExpect(jsonPath("$.role", is("ROLE_ADMIN")));
    }

    @Test
    @DisplayName("6. Endpoint public không yêu cầu JWT - không bị từ chối bởi Spring Security")
    void publicEndpointsAccessibleWithoutAuth() throws Exception {
        // Validation error on missing body (400), but NOT 401 Unauthorized
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));

        mockMvc.perform(post("/api/v1/auth/sso")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    @DisplayName("7. Preflight CORS OPTIONS request được cho phép mà không cần xác thực")
    void corsOptionsPreflightAllowed() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isOk())
            .andExpect(header().exists("Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("8. JWT claims không chứa thông tin nhạy cảm và bao gồm cấu trúc roles hợp lệ")
    void jwtClaimsDoNotContainSensitiveData() {
        User hrUser = new User(
            null,
            "sec_hr@rikkei.vn",
            "Security HR",
            "ROLE_HR",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        );
        hrUser.setId(UUID.randomUUID());

        String token = jwtTokenProvider.generateToken(hrUser);
        var claims = jwtTokenProvider.getClaims(token);

        org.assertj.core.api.Assertions.assertThat(claims.get("password")).isNull();
        org.assertj.core.api.Assertions.assertThat(claims.get("passwordHash")).isNull();
        org.assertj.core.api.Assertions.assertThat(claims.get("lockedUntil")).isNull();
        org.assertj.core.api.Assertions.assertThat(claims.get("failedLoginCount")).isNull();
        org.assertj.core.api.Assertions.assertThat(claims.get("role")).isEqualTo("ROLE_HR");
        org.assertj.core.api.Assertions.assertThat(claims.get("roles")).isNotNull();
    }

    @Test
    @DisplayName("9. Refresh token không thể dùng làm Bearer access token và /refresh + /logout hoạt động với HttpOnly cookie")
    void refreshAndLogoutUseHttpOnlyCookieAndRejectRefreshAsBearer() throws Exception {
        User saved = userRepository.save(new User(
            null,
            "refresh_hr@rikkei.vn",
            "Refresh HR",
            "ROLE_HR",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        ));

        String refreshToken = jwtTokenProvider.generateRefreshToken(saved.getId(), Instant.now());

        // 1. Refresh token KHÔNG được phép dùng làm Authorization: Bearer cho API
        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken))
            .andExpect(status().isUnauthorized());

        // 2. Thiếu cookie -> /refresh trả 401
        mockMvc.perform(post("/api/v1/auth/refresh"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("REFRESH_TOKEN_MISSING")));

        // 3. Có cookie hợp lệ -> /refresh cấp accessToken mới và gia hạn HttpOnly cookie
        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("rikkei_refresh_token=")))
            .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("HttpOnly")));

        // 4. /logout xóa cookie (Max-Age=0) ngay cả khi không còn access token
        mockMvc.perform(post("/api/v1/auth/logout")
                .cookie(new Cookie("rikkei_refresh_token", refreshToken)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
    }

    @Test
    @DisplayName("AUTH-01: Refresh token rotation revokes prior refresh token and rejects replay")
    void refreshTokenRotationRevokesUsedTokenAndRejectsReplay() throws Exception {
        User saved = userRepository.save(new User(
            null,
            "rotate_hr@rikkei.vn",
            "Rotate HR",
            "ROLE_HR",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        ));

        String refreshA = jwtTokenProvider.generateRefreshToken(saved.getId(), Instant.now().minusSeconds(5));

        MvcResult firstResult = mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshA)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andReturn();

        String setCookie = firstResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains("rikkei_refresh_token=").contains("Path=/;");
        String refreshB = setCookie.substring(setCookie.indexOf("rikkei_refresh_token=") + "rikkei_refresh_token=".length(), setCookie.indexOf(';'));

        // Replay refreshA must fail with 401 TOKEN_REVOKED
        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshA)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("TOKEN_REVOKED")));

        // Using refreshB succeeds
        mockMvc.perform(post("/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshB)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
    }

    @Test
    @DisplayName("AUTH-09: Refresh cookie uses root path '/' so /auth/refresh and /auth/logout work seamlessly")
    void authPrefixRefreshAndLogoutUseRootCookiePath() throws Exception {
        User saved = userRepository.save(new User(
            null,
            "cookie_hr@rikkei.vn",
            "Cookie HR",
            "ROLE_HR",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        ));

        String refreshToken = jwtTokenProvider.generateRefreshToken(saved.getId(), Instant.now().minusSeconds(2));
        mockMvc.perform(post("/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshToken)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Path=/;")));
    }

    @Test
    @DisplayName("Logout on one device session (sid) revokes only that session without logging out other devices")
    void logoutRevokesOnlyCurrentSessionWithoutKickingOtherDevices() throws Exception {
        User saved = userRepository.save(new User(
            null,
            "multi_device@rikkei.vn",
            "Multi Device HR",
            "ROLE_HR",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        ));

        Instant iat = Instant.now().minusSeconds(5);
        String accessSidA = jwtTokenProvider.generateToken(saved, iat, "sid-A");
        String refreshSidA = jwtTokenProvider.generateRefreshToken(saved.getId(), iat, "sid-A");
        String accessSidB = jwtTokenProvider.generateToken(saved, iat, "sid-B");
        String refreshSidB = jwtTokenProvider.generateRefreshToken(saved.getId(), iat, "sid-B");

        mockMvc.perform(post("/api/v1/auth/logout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessSidA)
                .cookie(new Cookie("rikkei_refresh_token", refreshSidA)))
            .andExpect(status().isOk());

        // Session A bị thu hồi
        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessSidA))
            .andExpect(status().isUnauthorized());

        // Session B (trình duyệt / thiết bị khác) vẫn hoạt động và refresh bình thường
        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessSidB))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(new Cookie("rikkei_refresh_token", refreshSidB)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
    }

    @Test
    @DisplayName("AUTH-12: grafana-sso token is rejected by JwtTokenProvider.validateToken and protected endpoints")
    void grafanaSsoTokenCannotBeUsedAsAccessToken() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String grafanaToken = Jwts.builder()
            .subject(UUID.randomUUID().toString())
            .claim("type", "grafana-sso")
            .claim("role", "ROLE_ADMIN")
            .issuedAt(Date.from(Instant.now()))
            .expiration(Date.from(Instant.now().plusSeconds(600)))
            .signWith(key)
            .compact();

        assertThat(jwtTokenProvider.validateToken(grafanaToken)).isFalse();

        mockMvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + grafanaToken))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));
    }

    @Test
    @DisplayName("LOCKED or Redis-revoked Admin cannot bypass filter on admin /login-history or /reset-password")
    void lockedAndRevokedAdminRejectedOnAdminLoginHistoryAndResetPassword() throws Exception {
        User target = new User(
            null,
            "target-user@rikkei.vn",
            "Target User",
            "ROLE_STAFF",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        );
        target = userRepository.save(target);

        User lockedAdmin = new User(
            null,
            "locked-sec-admin@rikkei.vn",
            "Locked Admin",
            "ROLE_ADMIN",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        );
        lockedAdmin.setStatus(UserStatus.LOCKED);
        lockedAdmin = userRepository.save(lockedAdmin);
        String lockedToken = jwtTokenProvider.generateToken(lockedAdmin);

        mockMvc.perform(get("/api/v1/admin/users/{id}/login-history", target.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + lockedToken))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code", is("ACCOUNT_LOCKED")));

        mockMvc.perform(post("/api/v1/admin/users/{id}/reset-password", target.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + lockedToken))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code", is("ACCOUNT_LOCKED")));

        User activeAdmin = new User(
            null,
            "revoked-sec-admin@rikkei.vn",
            "Revoked Admin",
            "ROLE_ADMIN",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        );
        activeAdmin.setStatus(UserStatus.ACTIVE);
        activeAdmin = userRepository.save(activeAdmin);
        String revokedToken = jwtTokenProvider.generateToken(activeAdmin);
        tokenRevocationService.markUserRevoked(activeAdmin.getId());

        mockMvc.perform(get("/api/v1/admin/users/{id}/login-history", target.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + revokedToken))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("TOKEN_REVOKED")));

        mockMvc.perform(post("/api/v1/admin/users/{id}/reset-password", target.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + revokedToken))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code", is("TOKEN_REVOKED")));
    }

    @Test
    @DisplayName("Public auth paths remain permitted even when a stale or locked token is attached")
    void publicAuthPathsRemainPermittedWithoutTriggeringLockOrRevocationBlock() throws Exception {
        User lockedUser = new User(
            null,
            "locked-public-path@rikkei.vn",
            "Locked Public",
            "ROLE_CANDIDATE",
            "$2a$10$hashedPasswordHere1234567890",
            Instant.now(),
            Instant.now()
        );
        lockedUser.setStatus(UserStatus.LOCKED);
        lockedUser = userRepository.save(lockedUser);
        String lockedToken = jwtTokenProvider.generateToken(lockedUser);

        for (String path : List.of(
                "/api/v1/auth/login",
                "/auth/login",
                "/api/v1/auth/hr/login",
                "/auth/hr/login",
                "/api/v1/auth/reset-password",
                "/auth/reset-password",
                "/api/v1/auth/forgot-password",
                "/auth/forgot-password",
                "/api/v1/auth/sso",
                "/auth/sso",
                "/api/v1/auth/sso/callback")) {
            int statusCode = mockMvc.perform(post(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + lockedToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
                .andReturn()
                .getResponse()
                .getStatus();
            assertThat(statusCode)
                .as("Public path %s should not be rejected with 403 ACCOUNT_LOCKED", path)
                .isNotIn(403);
        }

        for (String path : List.of(
                "/api/v1/auth/refresh",
                "/auth/refresh",
                "/api/v1/auth/logout",
                "/auth/logout")) {
            int statusCode = mockMvc.perform(post(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + lockedToken))
                .andReturn()
                .getResponse()
                .getStatus();
            assertThat(statusCode)
                .as("Public path %s should not be rejected with 403 ACCOUNT_LOCKED", path)
                .isNotIn(403);
        }
    }
}

