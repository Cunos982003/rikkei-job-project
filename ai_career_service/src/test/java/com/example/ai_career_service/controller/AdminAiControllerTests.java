package com.example.ai_career_service.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.model.AiLog;
import com.example.ai_career_service.repository.AiConfigRepository;
import com.example.ai_career_service.repository.AiLogRepository;
import com.example.ai_career_service.repository.AiUsageRepository;
import com.example.ai_career_service.repository.ChatConversationRepository;
import com.example.ai_career_service.repository.ChatMessageRepository;
import com.example.ai_career_service.service.AdminAiService;
import com.example.ai_career_service.service.AiConfigService;
import com.example.ai_career_service.service.AiUsageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
class AdminAiControllerTests {

    private static final String TEST_JWT_SECRET = "test-only-ai-career-jwt-signing-key-32-bytes-minimum";
    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000901");
    private static final UUID CANDIDATE_ID = UUID.fromString("00000000-0000-0000-0000-000000000902");

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AiConfigRepository aiConfigRepository;

    @Autowired
    private AiLogRepository aiLogRepository;

    @Autowired
    private AiUsageRepository aiUsageRepository;

    @Autowired
    private ChatMessageRepository chatMessageRepository;

    @Autowired
    private ChatConversationRepository chatConversationRepository;

    @Autowired
    private AiConfigService aiConfigService;

    @Autowired
    private AiUsageService aiUsageService;

    @Autowired
    private AdminAiService adminAiService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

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
                .signWith(Keys.hmacShaKeyFor("attacker-controlled-secret-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        chatMessageRepository.deleteAll();
        chatConversationRepository.deleteAll();
        aiUsageRepository.deleteAll();
        aiLogRepository.deleteAll();
        aiConfigRepository.deleteAll();
        aiConfigService.evictCache();
    }

    @AfterEach
    void tearDown() {
        aiConfigRepository.deleteAll();
        aiConfigService.evictCache();
    }

    @Test
    void rejectsSpoofedHeadersAndForgedJwtWithUnauthorized() throws Exception {
        // Raw spoofed X-User-Role: ADMIN without JWT -> 401
        mockMvc.perform(get("/admin/ai-config")
                        .header("X-User-Id", ADMIN_ID.toString())
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());

        // Forged JWT with wrong signing key -> 401
        mockMvc.perform(get("/admin/ai-config")
                        .header("Authorization", "Bearer " + forgedJwt(ADMIN_ID, "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsNonAdminWithForbidden() throws Exception {
        // Candidate JWT even with spoofed X-User-Role: ADMIN -> 403
        mockMvc.perform(get("/admin/ai-config")
                        .header("Authorization", "Bearer " + jwt(CANDIDATE_ID, "CANDIDATE"))
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/admin/ai-config")
                        .header("Authorization", "Bearer " + jwt(CANDIDATE_ID, "HR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "mock",
                                  "model": "mock-default",
                                  "temperature": 0.7,
                                  "maxTokens": 1024,
                                  "dailyLimitPerUser": 30,
                                  "enabled": true
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/ai-logs")
                        .header("Authorization", "Bearer " + jwt(CANDIDATE_ID, "CANDIDATE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/ai-usage/summary")
                        .header("Authorization", "Bearer " + jwt(CANDIDATE_ID, "STAFF")))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptance_masksPii_blocksAtLimit2_andHandlesDisabledAiWithout500() throws Exception {
        String adminAuth = "Bearer " + jwt(ADMIN_ID, "ADMIN");
        String candidateAuth = "Bearer " + jwt(CANDIDATE_ID, "CANDIDATE");

        // 1. Admin sets dailyLimitPerUser = 2, enabled = true
        mockMvc.perform(put("/admin/ai-config")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "mock",
                                  "model": "mock-default",
                                  "temperature": 0.5,
                                  "maxTokens": 1024,
                                  "dailyLimitPerUser": 2,
                                  "enabled": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dailyLimitPerUser", is(2)))
                .andExpect(jsonPath("$.data.enabled", is(true)));

        // 2. Create conversation & send prompt containing "a@b.com, 0912345678"
        MvcResult convRes = mockMvc.perform(post("/me/conversations")
                        .header("Authorization", candidateAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mode": "CAREER", "title": "Acceptance Test" }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(post("/me/conversations/" + convId + "/messages")
                        .header("Authorization", candidateAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Liên hệ a@b.com, 0912345678 giúp mình" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quota.used", is(1)));

        // Verify ai_logs only has [EMAIL], [PHONE]
        mockMvc.perform(get("/admin/ai-logs")
                        .header("Authorization", adminAuth)
                        .param("userId", CANDIDATE_ID.toString())
                        .param("status", "OK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].promptMasked", containsString("[EMAIL], [PHONE]")))
                .andExpect(jsonPath("$.data.items[0].promptMasked", not(containsString("a@b.com"))))
                .andExpect(jsonPath("$.data.items[0].promptMasked", not(containsString("0912345678"))));

        // 3. Second call succeeds; third call is blocked with 429 and logged as BLOCKED
        mockMvc.perform(post("/me/conversations/" + convId + "/messages")
                        .header("Authorization", candidateAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Câu hỏi thứ 2" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quota.used", is(2)));

        mockMvc.perform(post("/me/conversations/" + convId + "/messages")
                        .header("Authorization", candidateAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Câu hỏi thứ 3 bị chặn" }
                                """))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/admin/ai-logs")
                        .header("Authorization", adminAuth)
                        .param("userId", CANDIDATE_ID.toString())
                        .param("status", "BLOCKED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].status", is("BLOCKED")));

        // 4. Admin disables AI -> features respond "AI đang tạm tắt", never 500
        mockMvc.perform(put("/admin/ai-config")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "mock",
                                  "model": "mock-default",
                                  "temperature": 0.5,
                                  "maxTokens": 1024,
                                  "dailyLimitPerUser": 2,
                                  "enabled": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled", is(false)));

        mockMvc.perform(post("/me/conversations/" + convId + "/messages")
                        .header("Authorization", candidateAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Hỏi khi AI đang tắt" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assistantMessage.content", is("AI đang tạm tắt")));
    }

    @Test
    void filtersLogsAndBuildsUsageSummary() throws Exception {
        String adminAuth = "Bearer " + jwt(ADMIN_ID, "ADMIN");

        AiLog chatOk = new AiLog();
        chatOk.setUserId(CANDIDATE_ID);
        chatOk.setFeature(AiFeature.CHAT);
        chatOk.setProvider("mock");
        chatOk.setModel("mock-default");
        chatOk.setPromptMasked("Xin chào [EMAIL]");
        chatOk.setResponse("Chào bạn");
        chatOk.setTokensIn(15);
        chatOk.setTokensOut(25);
        chatOk.setLatencyMs(12);
        chatOk.setStatus(AiLogStatus.OK);
        chatOk.setCreatedAt(Instant.now());
        aiLogRepository.save(chatOk);

        AiLog cvBlocked = new AiLog();
        cvBlocked.setUserId(UUID.randomUUID());
        cvBlocked.setFeature(AiFeature.CV);
        cvBlocked.setProvider("mock");
        cvBlocked.setModel("mock-default");
        cvBlocked.setPromptMasked("CV [PHONE]");
        cvBlocked.setResponse("Vượt hạn mức");
        cvBlocked.setTokensIn(0);
        cvBlocked.setTokensOut(0);
        cvBlocked.setLatencyMs(3);
        cvBlocked.setStatus(AiLogStatus.BLOCKED);
        cvBlocked.setCreatedAt(Instant.now());
        aiLogRepository.save(cvBlocked);

        String today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();

        mockMvc.perform(get("/admin/ai-logs")
                        .header("Authorization", adminAuth)
                        .param("feature", "CHAT")
                        .param("userId", CANDIDATE_ID.toString())
                        .param("status", "OK")
                        .param("from", today)
                        .param("to", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].promptMasked", is("Xin chào [EMAIL]")))
                .andExpect(jsonPath("$.data.totalElements", is(1)));

        mockMvc.perform(get("/admin/ai-usage/summary")
                        .header("Authorization", adminAuth)
                        .param("from", today)
                        .param("to", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRequests", is(2)))
                .andExpect(jsonPath("$.data.okCount", is(1)))
                .andExpect(jsonPath("$.data.blockedCount", is(1)))
                .andExpect(jsonPath("$.data.totalTokensIn", is(15)))
                .andExpect(jsonPath("$.data.totalTokensOut", is(25)))
                .andExpect(jsonPath("$.data.byDate", hasSize(1)))
                .andExpect(jsonPath("$.data.byDate[0].count", is(2)))
                .andExpect(jsonPath("$.data.byFeature", hasSize(4)));
    }

    @Test
    void concurrentQuotaConsumptionDoesNotThrowDuplicatePrimaryKey() throws Exception {
        UUID concurrentUser = UUID.randomUUID();
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var futures = new java.util.ArrayList<Future<?>>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return aiUsageService.consumeQuota(concurrentUser, 30);
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        org.assertj.core.api.Assertions.assertThat(aiUsageService.getQuota(concurrentUser).used()).isEqualTo(5);
    }

    @Test
    void cleanupExpiredLogsDeletesEntriesOlderThan90Days() {
        AiLog expired = new AiLog();
        expired.setUserId(CANDIDATE_ID);
        expired.setFeature(AiFeature.CHAT);
        expired.setProvider("mock");
        expired.setModel("mock-default");
        expired.setPromptMasked("old log");
        expired.setResponse("old response");
        expired.setStatus(AiLogStatus.OK);
        expired.setCreatedAt(Instant.now().minus(91, ChronoUnit.DAYS));
        aiLogRepository.save(expired);

        AiLog recent = new AiLog();
        recent.setUserId(CANDIDATE_ID);
        recent.setFeature(AiFeature.CHAT);
        recent.setProvider("mock");
        recent.setModel("mock-default");
        recent.setPromptMasked("recent log");
        recent.setResponse("recent response");
        recent.setStatus(AiLogStatus.OK);
        recent.setCreatedAt(Instant.now().minus(10, ChronoUnit.DAYS));
        aiLogRepository.save(recent);

        long deleted = adminAiService.cleanupExpiredLogs();
        org.assertj.core.api.Assertions.assertThat(deleted).isEqualTo(1L);
        org.assertj.core.api.Assertions.assertThat(aiLogRepository.count()).isEqualTo(1L);
    }
}
