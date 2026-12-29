package com.example.recruitment_service.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.repository.RecruitmentRepository;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest
@ActiveProfiles("test")
class JobServiceResilienceIntegrationTest {
    private static final String JWT_SECRET = "test-only-signing-key-not-for-production";

    private static final int CLOSED_PORT = findClosedPort();

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("app.integrations.job-service-url", () -> "http://127.0.0.1:" + CLOSED_PORT);
        registry.add("app.resilience.retry-max-attempts", () -> 2);
        registry.add("app.resilience.retry-wait-millis", () -> 10);
    }

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private RecruitmentRepository recruitmentRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
        recruitmentRepository.deleteAll();
    }

    @Test
    void transitionReturns503InsteadOf500WhenJobServiceIsDown() throws Exception {
        UUID companyId = UUID.randomUUID();
        Recruitment recruitment = new Recruitment();
        recruitment.setJob_id(UUID.randomUUID());
        recruitment.setCompany_id(companyId);
        recruitment.setUser_id(UUID.randomUUID());
        recruitment.setStatus(RecruitmentStatus.SUBMITTED);
        recruitment = recruitmentRepository.save(recruitment);

        mockMvc.perform(post("/api/v1/recruitments/" + recruitment.getId() + "/transition")
                        .header(HttpHeaders.AUTHORIZATION, hrToken(companyId))
                        .contentType("application/json")
                        .content("{\"toStatus\":\"SCREENING\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").exists());
    }

    private static int findClosedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            return 59999;
        }
    }

    private String hrToken(UUID companyId) {
        String token = Jwts.builder()
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", "HR")
                .claim("companyId", companyId.toString())
                .claim("email", "hr@example.test")
                .expiration(new java.util.Date(System.currentTimeMillis() + 300_000L))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return "Bearer " + token;
    }
}
