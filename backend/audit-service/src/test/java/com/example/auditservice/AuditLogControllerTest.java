package com.example.auditservice;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class AuditLogControllerTest {

    private static final String TEST_JWT_SECRET = "test-only-audit-jwt-signing-key-32-bytes-minimum";

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    private String jwt(UUID userId, String role) {
        return Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("role", "ROLE_" + role)
                .claim("roles", List.of("ROLE_" + role))
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(TEST_JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private String forgedJwt(UUID userId, String role) {
        return Jwts.builder()
                .subject(userId.toString())
                .claim("role", "ROLE_" + role)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor("wrong-signing-key-attacker-controlled-32bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void recordEvent_requiresValidInternalToken_andAdminOrStaffJwtCanQueryAndExport() throws Exception {
        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        String adminToken = jwt(actorId, "ADMIN");
        String staffToken = jwt(UUID.randomUUID(), "STAFF");
        String candidateToken = jwt(UUID.randomUUID(), "CANDIDATE");

        Map<String, Object> payload = Map.of(
                "eventId", UUID.randomUUID().toString(),
                "sourceService", "evidence-service",
                "actorType", "ADMIN",
                "actorId", actorId.toString(),
                "action", "SCORE_OVERRIDE_APPROVED",
                "targetType", "SKILL_OVERRIDE",
                "targetId", targetId.toString(),
                "traceId", "trace-abc-123",
                "detail", Map.of("reason", "Xác minh lại chứng chỉ gốc")
        );

        // Missing internal token -> 401
        mockMvc.perform(post("/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        // Valid internal token -> 201
        String firstBody = mockMvc.perform(post("/events")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.action").value("SCORE_OVERRIDE_APPROVED"))
                .andExpect(jsonPath("$.data.sourceService").value("evidence-service"))
                .andExpect(jsonPath("$.data.traceId").value("trace-abc-123"))
                .andReturn().getResponse().getContentAsString();

        String firstId = objectMapper.readTree(firstBody).path("data").path("id").asText();

        // Retry with same eventId -> idempotent, returns same record id (no duplicate row)
        mockMvc.perform(post("/events")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(firstId));

        // Escaped wildcard '%' in keyword should not match unrelated logs
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("keyword", "%%%NOT_MATCHING%%%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(0)));

        // Spoofed X-User-Role: ADMIN without JWT -> 401
        mockMvc.perform(get("/logs")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());

        // Forged JWT signature -> 401
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + forgedJwt(actorId, "ADMIN")))
                .andExpect(status().isUnauthorized());

        // Valid CANDIDATE JWT even with spoofed X-User-Role: ADMIN -> 403
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + candidateToken)
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        // Valid ADMIN JWT with traceId filter -> 200
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("action", "SCORE_OVERRIDE")
                        .param("traceId", "trace-abc-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data.items[0].action").value("SCORE_OVERRIDE_APPROVED"));

        // Valid STAFF JWT -> 200
        mockMvc.perform(get("/logs/summary")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalLogs", greaterThanOrEqualTo(1)));

        // Admin CSV export -> 200
        mockMvc.perform(get("/logs/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SCORE_OVERRIDE_APPROVED")))
                .andExpect(content().string(containsString("actorName,actorEmail")));

        // Admin summary -> 200
        mockMvc.perform(get("/logs/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalLogs", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.adminAndStaffActions", greaterThanOrEqualTo(1)));
    }

    @Test
    void searchAndExportLogs_handlesNullActorIdForSystemEvents() throws Exception {
        UUID adminId = UUID.randomUUID();
        String adminToken = jwt(adminId, "ADMIN");

        Map<String, Object> systemPayload = Map.of(
                "eventId", UUID.randomUUID().toString(),
                "sourceService", "ai-career-service",
                "actorType", "SYSTEM",
                "action", "AI_LOGS_RETENTION_CLEANUP",
                "targetType", "AI_USAGE_LOG",
                "detail", Map.of("deletedCount", 12)
        );

        mockMvc.perform(post("/events")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(systemPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.actorType").value("SYSTEM"))
                .andExpect(jsonPath("$.data.actorId").value(nullValue()));

        // Filter only SYSTEM events (actorMap is Map.of()) -> must not throw NPE
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("actorType", "SYSTEM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data.items[0].action").value("AI_LOGS_RETENTION_CLEANUP"))
                .andExpect(jsonPath("$.data.items[0].actorId").value(nullValue()))
                .andExpect(jsonPath("$.data.items[0].actorName").value(nullValue()));

        // Export SYSTEM events (actorMap is Map.of()) -> must not throw NPE
        mockMvc.perform(get("/logs/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("actorType", "SYSTEM")
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("AI_LOGS_RETENTION_CLEANUP")));
    }

    @Test
    void rejectsRefreshAndGrafanaSsoTokensAndNeutralizesCsvFormulas() throws Exception {
        UUID adminId = UUID.randomUUID();
        String refreshToken = Jwts.builder()
                .subject(adminId.toString())
                .claim("userId", adminId.toString())
                .claim("role", "ROLE_ADMIN")
                .claim("tokenUse", "refresh")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(TEST_JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        String grafanaSsoToken = Jwts.builder()
                .subject(adminId.toString())
                .claim("userId", adminId.toString())
                .claim("role", "ROLE_ADMIN")
                .claim("type", "grafana-sso")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(TEST_JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        mockMvc.perform(get("/logs").header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/logs").header("Authorization", "Bearer " + grafanaSsoToken))
                .andExpect(status().isUnauthorized());

        String adminToken = jwt(adminId, "ADMIN");
        Map<String, Object> formulaPayload = Map.of(
                "eventId", UUID.randomUUID().toString(),
                "actorType", "ADMIN",
                "actorId", adminId.toString(),
                "action", "=cmd|' /C calc'!A0",
                "targetType", "+DANGEROUS_TARGET",
                "detail", Map.of("note", "@SUM(1,2)")
        );
        mockMvc.perform(post("/events")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(formulaPayload)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/logs/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"'=cmd|' /C calc'!A0\"")))
                .andExpect(content().string(containsString("\"'+DANGEROUS_TARGET\"")));
    }
}
