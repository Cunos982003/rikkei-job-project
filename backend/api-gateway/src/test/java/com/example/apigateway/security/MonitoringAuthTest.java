package com.example.apigateway.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MonitoringAuthTest {

    private static final String TEST_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Autowired
    private MockMvc mockMvc;

    private String issueToken(String userId, String role) {
        return Jwts.builder()
                .subject(userId)
                .claim("userId", userId)
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void authProxyRequiresAuthenticationAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/monitoring/auth-proxy"))
                .andExpect(status().isUnauthorized());

        String candidateToken = issueToken("cand-1", "ROLE_CANDIDATE");
        mockMvc.perform(get("/api/v1/monitoring/auth-proxy")
                        .cookie(new Cookie(MonitoringAuthController.GRAFANA_COOKIE_NAME, candidateToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesScoped8HourSsoCookieAndAuthProxyReturnsWebAuthUser() throws Exception {
        String adminToken = issueToken("admin-123", "ROLE_ADMIN");

        MvcResult sessionResult = mockMvc.perform(post("/api/v1/monitoring/session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .header("X-Forwarded-Proto", "https"))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = sessionResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains(MonitoringAuthController.GRAFANA_COOKIE_NAME + "=")
                .contains("Max-Age=28800")
                .contains("Path=/grafana")
                .contains("HttpOnly")
                .contains("Secure");

        String ssoToken = setCookie
                .substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
        assertThat(ssoToken).isNotEqualTo(adminToken);

        mockMvc.perform(get("/api/v1/monitoring/auth-proxy")
                        .cookie(new Cookie(MonitoringAuthController.GRAFANA_COOKIE_NAME, ssoToken)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-WEBAUTH-USER", "admin-admin-123"))
                .andExpect(header().string("X-WEBAUTH-ROLE", "Admin"));

        // Scoped grafana-sso token must be rejected on non-monitoring endpoints
        mockMvc.perform(get("/api/v1/profiles/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ssoToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clearSessionExpiresCookie() throws Exception {
        MvcResult result = mockMvc.perform(delete("/api/v1/monitoring/session"))
                .andExpect(status().isNoContent())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains(MonitoringAuthController.GRAFANA_COOKIE_NAME + "=")
                .contains("Max-Age=0")
                .contains("Path=/grafana");
    }

    @Test
    void clearSessionWithExpiredOrMalformedBearerDoesNotFailWith401() throws Exception {
        MvcResult result = mockMvc.perform(delete("/api/v1/monitoring/session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.expired.jwt"))
                .andExpect(status().isNoContent())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains(MonitoringAuthController.GRAFANA_COOKIE_NAME + "=")
                .contains("Max-Age=0")
                .contains("Path=/grafana");
    }

    @Test
    void prodProfileRejectsDefaultOrShortJwtSecretWhenEnforced() {
        org.springframework.mock.env.MockEnvironment prodEnv = new org.springframework.mock.env.MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                SecurityConfig.validateGatewaySecretIfProd(
                        prodEnv,
                        "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                        true));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                SecurityConfig.validateGatewaySecretIfProd(prodEnv, "too-short", true));
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() ->
                SecurityConfig.validateGatewaySecretIfProd(
                        prodEnv,
                        "StrongGatewayProdKey2026_Minimum32BytesRequired!",
                        true));
    }
}
