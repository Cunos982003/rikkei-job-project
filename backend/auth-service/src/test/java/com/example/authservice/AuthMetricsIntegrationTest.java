package com.example.authservice;

import com.example.authservice.client.lms.LmsClient;
import com.example.authservice.client.lms.LmsUserResponse;
import com.example.authservice.dto.ForgotPasswordRequest;
import com.example.authservice.dto.LoginRequest;
import com.example.authservice.dto.ResetPasswordRequest;
import com.example.authservice.dto.SsoRequest;
import com.example.authservice.entity.PasswordResetToken;
import com.example.authservice.entity.UsedSsoTicket;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.metrics.AuthEndpoint;
import com.example.authservice.metrics.AuthMetricsService;
import com.example.authservice.metrics.AuthReason;
import com.example.authservice.metrics.AuthResult;
import com.example.authservice.metrics.PasswordResetReason;
import com.example.authservice.metrics.SsoTicketErrorReason;
import com.example.authservice.repository.PasswordResetTokenRepository;
import com.example.authservice.repository.UsedSsoTicketRepository;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.service.EmailService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AuthMetricsIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UsedSsoTicketRepository usedSsoTicketRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthMetricsService authMetricsService;

    @Autowired
    private MeterRegistry meterRegistry;

    @MockitoBean
    private EmailService emailService;

    @MockitoBean
    private LmsClient lmsClient;

    private static final String TEST_EMAIL = "metrics-test@rikkei.vn";
    private static final String TEST_PASSWORD = "Password123@";

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        usedSsoTicketRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private User createActiveUser(String email, String role) {
        User user = new User(
                null,
                email,
                "Metrics User",
                role,
                passwordEncoder.encode(TEST_PASSWORD),
                Instant.now(),
                Instant.now()
        );
        user.setStatus(UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    @Test
    @DisplayName("AUTH-01: Login thành công qua /api/v1/auth/login tăng counter endpoint=login, result=success, reason=none")
    void testLoginSuccessMetric() throws Exception {
        createActiveUser(TEST_EMAIL, "ROLE_CANDIDATE");
        double initialCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.SUCCESS, AuthReason.NONE);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(TEST_EMAIL, TEST_PASSWORD))))
                .andExpect(status().isOk());

        double newCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.SUCCESS, AuthReason.NONE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: Login thành công qua /api/v1/auth/hr/login tăng counter endpoint=hr_login, result=success, reason=none")
    void testHrLoginSuccessMetric() throws Exception {
        createActiveUser("hr-metric@rikkei.vn", "ROLE_HR");
        double initialCount = authMetricsService.getCount(AuthEndpoint.HR_LOGIN, AuthResult.SUCCESS, AuthReason.NONE);

        mockMvc.perform(post("/api/v1/auth/hr/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("hr-metric@rikkei.vn", TEST_PASSWORD))))
                .andExpect(status().isOk());

        double newCount = authMetricsService.getCount(AuthEndpoint.HR_LOGIN, AuthResult.SUCCESS, AuthReason.NONE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: Login thất bại do sai mật khẩu tăng counter result=failure, reason=invalid_credentials")
    void testLoginFailureInvalidCredentials() throws Exception {
        createActiveUser(TEST_EMAIL, "ROLE_CANDIDATE");
        double initialCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.INVALID_CREDENTIALS);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(TEST_EMAIL, "WrongPass123!"))))
                .andExpect(status().isUnauthorized());

        double newCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.INVALID_CREDENTIALS);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: Login thất bại do tài khoản bị khóa tăng counter result=failure, reason=account_locked")
    void testLoginFailureAccountLocked() throws Exception {
        User lockedUser = createActiveUser(TEST_EMAIL, "ROLE_CANDIDATE");
        lockedUser.setStatus(UserStatus.LOCKED);
        lockedUser.setLockedReason("Manual lock");
        userRepository.save(lockedUser);

        double initialCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.ACCOUNT_LOCKED);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(TEST_EMAIL, TEST_PASSWORD))))
                .andExpect(status().isLocked());

        double newCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.ACCOUNT_LOCKED);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: Login thất bại do lỗi validate dữ liệu tăng counter result=failure, reason=validation_error")
    void testLoginFailureValidationError() throws Exception {
        double initialCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.VALIDATION_ERROR);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"invalid-email-format\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());

        double newCount = authMetricsService.getCount(AuthEndpoint.LOGIN, AuthResult.FAILURE, AuthReason.VALIDATION_ERROR);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: SSO thành công tăng counter endpoint=sso, result=success, reason=none")
    void testSsoSuccessMetric() throws Exception {
        String ticket = "ticket-metric-success-01";
        when(lmsClient.verifyTicket(eq(ticket))).thenReturn(new LmsUserResponse(
                "lms-metric-1",
                "student-metric@rikkei.edu.vn",
                "Student Metric",
                "CANDIDATE",
                Instant.now().toString()
        ));

        double initialCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.SUCCESS, AuthReason.NONE);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isOk());

        double newCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.SUCCESS, AuthReason.NONE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: SSO thất bại do vé đã sử dụng tăng counter result=failure, reason=ticket_already_used")
    void testSsoFailureTicketAlreadyUsed() throws Exception {
        String ticket = "ticket-already-used-metric";
        usedSsoTicketRepository.save(new UsedSsoTicket(ticket, Instant.now()));

        double initialCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_ALREADY_USED);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isUnauthorized());

        double newCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_ALREADY_USED);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: SSO thất bại do vé hết hạn tăng counter result=failure, reason=ticket_expired")
    void testSsoFailureTicketExpired() throws Exception {
        String ticket = "ticket-expired-metric";
        when(lmsClient.verifyTicket(eq(ticket))).thenReturn(new LmsUserResponse(
                "lms-metric-2",
                "student-metric2@rikkei.edu.vn",
                "Student Metric 2",
                "CANDIDATE",
                Instant.now().minus(10, ChronoUnit.MINUTES).toString()
        ));

        double initialCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_EXPIRED);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isUnauthorized());

        double newCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_EXPIRED);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01: SSO thất bại do vé không hợp lệ tăng counter result=failure, reason=ticket_invalid")
    void testSsoFailureTicketInvalid() throws Exception {
        String ticket = "ticket-invalid-metric";
        when(lmsClient.verifyTicket(eq(ticket))).thenThrow(new SsoException(ErrorCode.TICKET_INVALID, "Invalid ticket"));

        double initialCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_INVALID);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isBadRequest());

        double newCount = authMetricsService.getCount(AuthEndpoint.SSO, AuthResult.FAILURE, AuthReason.TICKET_INVALID);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-01 AC: /actuator/prometheus xuất metric auth_login_total và tuyệt đối KHÔNG chứa email hay username")
    void testPrometheusScrapeOutputAndNoPii() throws Exception {
        // Thực hiện 1 login thành công và 1 login thất bại
        createActiveUser(TEST_EMAIL, "ROLE_CANDIDATE");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(TEST_EMAIL, TEST_PASSWORD))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(TEST_EMAIL, "WrongPass"))))
                .andExpect(status().isUnauthorized());

        MvcResult result = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();

        // 1. Kiểm tra tồn tại metric auth_login_total với các label chuẩn
        assertThat(body).contains("auth_login_total");
        assertThat(body).contains("endpoint=\"login\"");
        assertThat(body).contains("result=\"success\"");
        assertThat(body).contains("result=\"failure\"");
        assertThat(body).contains("reason=\"none\"");
        assertThat(body).contains("reason=\"invalid_credentials\"");

        // 2. Kiểm tra PII: Tuyệt đối không chứa email hoặc username
        assertThat(body).doesNotContain(TEST_EMAIL);
        assertThat(body).doesNotContain("haikhac");
        assertThat(body).doesNotContain("Nguyen Van");
        assertThat(body).doesNotContain("Metrics User");
    }

    // =========================================================================
    // AUTH-02: METRICS SSO TICKET ERRORS & PASSWORD RESET
    // =========================================================================

    @Test
    @DisplayName("AUTH-02 AC: Lỗi vé SSO hết hạn tăng counter sso_ticket_errors_total{reason=expired}")
    void testSsoTicketErrorExpiredMetric() throws Exception {
        String ticket = "ticket-expired-auth02";
        when(lmsClient.verifyTicket(eq(ticket))).thenReturn(new LmsUserResponse(
                "lms-auth02-exp",
                "student-exp@rikkei.edu.vn",
                "Student Exp",
                "CANDIDATE",
                Instant.now().minus(10, ChronoUnit.MINUTES).toString()
        ));

        double initialCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.EXPIRED);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isUnauthorized());

        double newCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.EXPIRED);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02 AC: Lỗi vé SSO không hợp lệ / sai chữ ký tăng counter sso_ticket_errors_total{reason=bad_signature}")
    void testSsoTicketErrorBadSignatureInvalidTicket() throws Exception {
        String ticket = "ticket-bad-signature-auth02";
        when(lmsClient.verifyTicket(eq(ticket))).thenThrow(new SsoException(ErrorCode.TICKET_INVALID, "Bad signature / invalid"));

        double initialCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.BAD_SIGNATURE);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isBadRequest());

        double newCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.BAD_SIGNATURE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02 AC: Lỗi vé SSO đã sử dụng (Replay) tăng counter sso_ticket_errors_total{reason=bad_signature}")
    void testSsoTicketErrorBadSignatureReplay() throws Exception {
        String ticket = "ticket-replayed-auth02";
        usedSsoTicketRepository.save(new UsedSsoTicket(ticket, Instant.now()));

        double initialCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.BAD_SIGNATURE);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isUnauthorized());

        double newCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.BAD_SIGNATURE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02 AC: Lỗi Mock LMS không thể truy cập / timeout tăng counter sso_ticket_errors_total{reason=lms_unreachable}")
    void testSsoTicketErrorLmsUnreachable() throws Exception {
        String ticket = "ticket-unreachable-auth02";
        when(lmsClient.verifyTicket(eq(ticket))).thenThrow(new SsoException(ErrorCode.EXTERNAL_UNAVAILABLE, "Mock LMS service is unavailable or timed out"));

        double initialCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.LMS_UNREACHABLE);

        mockMvc.perform(post("/api/v1/auth/sso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SsoRequest(ticket))))
                .andExpect(status().isServiceUnavailable());

        double newCount = authMetricsService.getSsoTicketErrorCount(SsoTicketErrorReason.LMS_UNREACHABLE);
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02: Yêu cầu reset password tăng counter auth_password_reset_requests_total")
    void testPasswordResetRequestCounter() throws Exception {
        createActiveUser("reset-req@rikkei.vn", "ROLE_HR");
        double initialCount = authMetricsService.getPasswordResetRequestsCount();

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ForgotPasswordRequest("reset-req@rikkei.vn"))))
                .andExpect(status().isOk());

        double newCount = authMetricsService.getPasswordResetRequestsCount();
        assertThat(newCount).isEqualTo(initialCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02: Hoàn tất reset password thành công tăng counter auth_password_reset_completions_total{result=success, reason=none}")
    void testPasswordResetCompletionSuccessCounter() throws Exception {
        User user = createActiveUser("reset-ok@rikkei.vn", "ROLE_HR");
        String rawToken = "valid-reset-token-1234567890abcdef";
        String tokenHash = hashToken(rawToken);
        Instant now = Instant.now();
        passwordResetTokenRepository.save(new PasswordResetToken(user.getId(), tokenHash, now.plus(Duration.ofMinutes(30)), now));

        double initialSuccessCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.SUCCESS, PasswordResetReason.NONE);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResetPasswordRequest(rawToken, "NewValidPass123@"))))
                .andExpect(status().isOk());

        double newSuccessCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.SUCCESS, PasswordResetReason.NONE);
        assertThat(newSuccessCount).isEqualTo(initialSuccessCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02: Hoàn tất reset password thất bại do token hết hạn tăng counter result=failure, reason=expired_token")
    void testPasswordResetCompletionExpiredTokenCounter() throws Exception {
        User user = createActiveUser("reset-exp@rikkei.vn", "ROLE_HR");
        String rawToken = "expired-reset-token-1234567890abcdef";
        String tokenHash = hashToken(rawToken);
        Instant past = Instant.now().minus(Duration.ofMinutes(45));
        passwordResetTokenRepository.save(new PasswordResetToken(user.getId(), tokenHash, past.plus(Duration.ofMinutes(30)), past));

        double initialFailureCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.FAILURE, PasswordResetReason.EXPIRED_TOKEN);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResetPasswordRequest(rawToken, "NewValidPass123@"))))
                .andExpect(status().isBadRequest());

        double newFailureCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.FAILURE, PasswordResetReason.EXPIRED_TOKEN);
        assertThat(newFailureCount).isEqualTo(initialFailureCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02: Hoàn tất reset password thất bại do token không hợp lệ tăng counter result=failure, reason=invalid_token")
    void testPasswordResetCompletionInvalidTokenCounter() throws Exception {
        double initialFailureCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.FAILURE, PasswordResetReason.INVALID_TOKEN);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResetPasswordRequest("non-existent-token", "NewValidPass123@"))))
                .andExpect(status().isBadRequest());

        double newFailureCount = authMetricsService.getPasswordResetCompletionsCount(AuthResult.FAILURE, PasswordResetReason.INVALID_TOKEN);
        assertThat(newFailureCount).isEqualTo(initialFailureCount + 1.0);
    }

    @Test
    @DisplayName("AUTH-02 AC: /actuator/prometheus xuất đủ metrics sso_ticket_errors_total, auth_password_reset_* và tuyệt đối KHÔNG chứa token hay PII")
    void testPrometheusScrapeAuth02MetricsAndNoTokenPii() throws Exception {
        testSsoTicketErrorExpiredMetric();
        testPasswordResetRequestCounter();

        MvcResult result = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();

        // 1. Kiểm tra tồn tại metric sso_ticket_errors_total
        assertThat(body).contains("sso_ticket_errors_total");
        assertThat(body).contains("reason=\"expired\"");

        // 2. Kiểm tra tồn tại metric auth_password_reset_requests_total
        assertThat(body).contains("auth_password_reset_requests_total");

        // 3. Kiểm tra bảo mật PII & Tokens: Tuyệt đối không chứa token hay secret
        assertThat(body).doesNotContain("ticket-expired-auth02");
        assertThat(body).doesNotContain("valid-reset-token");
        assertThat(body).doesNotContain("NewValidPass123@");
    }
}
