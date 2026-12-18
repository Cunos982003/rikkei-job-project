package com.example.authservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.authservice.dto.LoginRequest;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class PasswordUpgradeTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Task 8: Unprefixed legacy BCrypt hash logs in and lazily upgrades to {argon2}")
    void legacyBcryptHash_logsInAndUpgradesToArgon2() throws Exception {
        String rawPassword = "LegacyPassword123!";
        String rawBcryptHash = new BCryptPasswordEncoder().encode(rawPassword);
        assertThat(rawBcryptHash).startsWith("$2a$");

        User legacyUser = new User(
                null,
                "legacy-hr@rikkei.vn",
                "Legacy HR",
                "ROLE_HR",
                rawBcryptHash,
                Instant.now(),
                Instant.now());
        legacyUser.setStatus(UserStatus.ACTIVE);
        userRepository.save(legacyUser);

        // First login succeeds with raw BCrypt hash and upgrades stored hash to {argon2}
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("legacy-hr@rikkei.vn", rawPassword))))
                .andExpect(status().isOk());

        User upgraded = userRepository.findByEmailIgnoreCase("legacy-hr@rikkei.vn").orElseThrow();
        assertThat(upgraded.getPasswordHash()).startsWith("{argon2}");

        // Second login works with the upgraded {argon2} hash
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("legacy-hr@rikkei.vn", rawPassword))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Task 8: JwtTokenProvider rejects blank secret in prod, warns by default for legacy shared secret, and fails fast when enforceStrongSecret=true")
    void jwtTokenProvider_prodSecretGuardBehavior() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        // Blank secret always fails fast in prod
        assertThatThrownBy(() -> new JwtTokenProvider("   ", 28800L, prodEnv, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        // With enforceStrongSecret=true, default or short secret fails fast
        assertThatThrownBy(() -> new JwtTokenProvider(
                "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                28800L,
                prodEnv,
                true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        assertThatThrownBy(() -> new JwtTokenProvider("short-secret", 28800L, prodEnv, true))
                .isInstanceOf(IllegalStateException.class);

        // With enforceStrongSecret=false (default during rolling deploy before rotating all 9 services),
        // default secret logs CRITICAL warning without crashing container startup
        JwtTokenProvider rollingCompat = new JwtTokenProvider(
                "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                28800L,
                prodEnv,
                false);
        assertThat(rollingCompat.getExpirationSeconds()).isEqualTo(28800L);

        // Strong >=32-byte secret always passes even with enforceStrongSecret=true
        JwtTokenProvider validProd = new JwtTokenProvider(
                "ProdSuperStrongSecretKeyMaterial2026_9876543210ABCDEF",
                28800L,
                prodEnv,
                true);
        assertThat(validProd.getExpirationSeconds()).isEqualTo(28800L);
    }
}
