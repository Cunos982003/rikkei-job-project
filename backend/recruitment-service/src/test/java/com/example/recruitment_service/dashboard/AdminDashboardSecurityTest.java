package com.example.recruitment_service.dashboard;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardAlertsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardSummaryResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardTrendsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AiHealthBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AlertThresholdsSnapshot;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.CompaniesBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.JobsBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.RecruitmentBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.UsersBlock;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest
@ActiveProfiles("test")
class AdminDashboardSecurityTest {

    private static final String JWT_SECRET = "test-only-signing-key-not-for-production";

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @MockitoBean
    private AdminDashboardService adminDashboardService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    @Test
    void summaryTrendsAlerts_requireAdminRole() throws Exception {
        for (String role : List.of("CANDIDATE", "HR", "STAFF", "MENTOR")) {
            String token = jwt(UUID.randomUUID(), role);
            mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/dashboard/trends")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/dashboard/alerts")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void summaryTrendsAlerts_allowAdminRole() throws Exception {
        when(adminDashboardService.getSummary()).thenReturn(new AdminDashboardSummaryResponse(
                new UsersBlock(false, null, 10L, 9L, 1L, Map.of("CANDIDATE", 8L), Map.of("ACTIVE", 9L)),
                new CompaniesBlock(false, null, 3L, 3L, 0L),
                new JobsBlock(false, null, 6L, 0L, 1L, 4L, 0L, 1L, 0L),
                new RecruitmentBlock(false, null, 5L, Map.of(), 2L, 1L, 1L, 0L, 1L, 1L, 0L, 0L, 0L, 0L),
                new AiHealthBlock(false, null, "mock", true, 0L, 0L, 0L, 0L, 0L, 0.0),
                false,
                false,
                Instant.now(),
                45));
        when(adminDashboardService.getTrends("week")).thenReturn(new AdminDashboardTrendsResponse(
                "week", LocalDate.now().minusDays(6), LocalDate.now(),
                5L, 2L, 1L, 0L, 40.0, 20.0, 0.0, List.of(), false, null, false, Instant.now(), 45));
        when(adminDashboardService.getAlerts()).thenReturn(new AdminDashboardAlertsResponse(
                List.of(),
                new AlertThresholdsSnapshot(48, 72, 24, 15.0, 5, 1),
                Map.of(),
                false,
                false,
                Instant.now(),
                45));

        String adminToken = jwt(UUID.randomUUID(), "ADMIN");

        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.users.total").value(10));

        mockMvc.perform(get("/api/v1/admin/dashboard/trends")
                        .param("range", "week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.range").value("week"));

        mockMvc.perform(get("/api/v1/admin/dashboard/alerts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.degraded").value(false));
    }

    private static String jwt(UUID userId, String role) {
        return Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000L))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}

