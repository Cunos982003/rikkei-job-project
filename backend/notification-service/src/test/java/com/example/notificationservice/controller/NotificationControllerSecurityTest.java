package com.example.notificationservice.controller;

import com.example.notificationservice.common.GlobalExceptionHandler;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.security.JwtTokenProvider;
import com.example.notificationservice.service.NotificationService;
import com.example.notificationservice.service.NotificationSseService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@org.springframework.test.context.TestPropertySource(properties = "app.internal-service-token=dev-internal-service-token-change-in-prod")
class NotificationControllerSecurityTest {

    private static final String DEFAULT_JWT_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private NotificationSseService notificationSseService;

    @MockitoBean
    private NotificationService notificationService;

    private MockMvc mockMvc;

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
                .signWith(Keys.hmacShaKeyFor(DEFAULT_JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void spoofedXUserIdHeaderIsIgnoredAndAuthenticatedSubjectIsUsed() throws Exception {
        UUID realUserId = UUID.randomUUID();
        UUID victimUserId = UUID.randomUUID();
        when(notificationService.getMyNotifications(realUserId.toString(), false, 0, 10))
                .thenReturn(PageResponse.from(org.springframework.data.domain.Page.empty()));

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + jwt(realUserId, "CANDIDATE"))
                        .header("X-User-Id", victimUserId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(notificationService).getMyNotifications(realUserId.toString(), false, 0, 10);
    }

    @Test
    void responseStatusExceptionReturnsExactHttpStatusInsteadOf500() throws Exception {
        UUID realUserId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo"))
                .when(notificationService).deleteNotification(realUserId.toString(), targetId);

        mockMvc.perform(delete("/api/v1/notifications/" + targetId)
                        .header("Authorization", "Bearer " + jwt(realUserId, "CANDIDATE")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(404));
    }

    @Test
    void sseServiceCapsConcurrentConnectionsPerUser() {
        NotificationSseService sseService = new NotificationSseService();
        String userId = UUID.randomUUID().toString();
        for (int i = 0; i < 8; i++) {
            sseService.subscribe(userId);
        }
        // Verify active connections never exceed the configured cap of 5
        assertThat(sseService.activeConnectionCount(userId)).isLessThanOrEqualTo(5);
        var handler = new GlobalExceptionHandler();
        var res = handler.handleResponseStatus(new ResponseStatusException(HttpStatus.FORBIDDEN, "Forbidden"));
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void markReadByContextUsesAuthenticatedSubjectAndIgnoresSpoofedHeader() throws Exception {
        UUID realUserId = UUID.randomUUID();
        UUID victimUserId = UUID.randomUUID();
        when(notificationService.markReadByContext(realUserId.toString(), "/staff/jobs/abc", ""))
                .thenReturn(java.util.Map.of("updatedCount", 2, "unreadCount", 1L));

        mockMvc.perform(put("/api/v1/notifications/read-by-context")
                        .header("Authorization", "Bearer " + jwt(realUserId, "STAFF"))
                        .header("X-User-Id", victimUserId.toString())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"path\":\"/staff/jobs/abc\",\"search\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.updatedCount").value(2))
                .andExpect(jsonPath("$.data.unreadCount").value(1));

        verify(notificationService).markReadByContext(realUserId.toString(), "/staff/jobs/abc", "");
    }

    @Test
    void noti01_rejectsRefreshAndGrafanaTokensAndDoesNotDefaultRoleCandidate() throws Exception {
        UUID userId = UUID.randomUUID();
        byte[] secretBytes = DEFAULT_JWT_SECRET.getBytes(StandardCharsets.UTF_8);

        String refreshToken = Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("tokenUse", "refresh")
                .claim("role", "ROLE_ADMIN")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(secretBytes))
                .compact();

        assertThat(jwtTokenProvider.validateToken(refreshToken)).isFalse();
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());

        String grafanaToken = Jwts.builder()
                .subject(userId.toString())
                .claim("type", "grafana-sso")
                .claim("role", "ROLE_ADMIN")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(secretBytes))
                .compact();
        assertThat(jwtTokenProvider.validateToken(grafanaToken)).isFalse();

        String noRoleToken = Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(secretBytes))
                .compact();
        assertThat(jwtTokenProvider.getAuthentication(noRoleToken).getAuthorities()).isEmpty();
    }

    @Test
    void noti05_restrictsCorsOriginsActuatorAndProdH2Config() throws Exception {
        mockMvc.perform(options("/api/v1/notifications")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));

        mockMvc.perform(options("/api/v1/notifications")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));

        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/h2-console/")).andExpect(status().isUnauthorized());

        List<PropertySource<?>> docs = new YamlPropertySourceLoader()
                .load("application", new FileSystemResource("src/main/resources/application.yaml"));
        PropertySource<?> prodDoc = docs.stream()
                .filter(ps -> "prod".equals(ps.getProperty("spring.config.activate.on-profile")))
                .findFirst()
                .orElseThrow();
        assertThat(prodDoc.getProperty("spring.h2.console.enabled")).isEqualTo(Boolean.FALSE);
        assertThat(prodDoc.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(String.valueOf(docs.get(0).getProperty("spring.flyway.validate-on-migrate"))).contains(":true");
    }

    @Test
    void noti07_sseHeartbeatDispatchesAsynchronouslyWithoutBlockingCallingThread() throws Exception {
        ExecutorService heartbeatPool = Executors.newSingleThreadExecutor();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            NotificationSseService sseService = new NotificationSseService(heartbeatPool) {
                @Override
                protected void dispatchHeartbeatToUser(String userId, java.util.concurrent.CopyOnWriteArrayList<SseEmitter> emitters) {
                    started.countDown();
                    try {
                        release.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
            };
            sseService.subscribe("slow-user");
            long t0 = System.nanoTime();
            sseService.sendHeartbeat();
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            assertThat(elapsedMs).isLessThan(300L);
            assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            heartbeatPool.shutdownNow();
        }
    }

    @Test
    void streamNotificationsDisablesProxyBufferingAndEmitsConnectedEvent() throws Exception {
        UUID userId = UUID.randomUUID();
        var asyncResult = mockMvc.perform(get("/api/v1/notifications/stream")
                        .header("Authorization", "Bearer " + jwt(userId, "HR"))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request().asyncStarted())
                .andReturn();

        notificationSseService.closeUserConnections(userId.toString());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE,
                        org.hamcrest.Matchers.containsString("text/event-stream")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("event:connected")));
    }

    @Test
    void internalSendAcceptsContactRequestSubmittedPayloadFromProfileService() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID reqId = UUID.randomUUID();
        when(notificationService.createNotification(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> {
                    var r = inv.getArgument(0, com.example.notificationservice.dto.CreateNotificationRequest.class);
                    return com.example.notificationservice.dto.NotificationDto.builder()
                            .id(UUID.randomUUID())
                            .userId(r.userId())
                            .recipientRole(r.recipientRole())
                            .type(r.type())
                            .title(r.title())
                            .body(r.body())
                            .actionUrl(r.actionUrl())
                            .build();
                });

        String payload = """
                {
                  "userId": "%s",
                  "recipientRole": "CANDIDATE",
                  "type": "CONTACT_REQUEST_SUBMITTED",
                  "title": "Doanh nghiệp muốn xem thông tin liên hệ của bạn",
                  "body": "Rikkeisoft vừa gửi yêu cầu xem Email và Số điện thoại của bạn.",
                  "actionUrl": "/candidate/contact-requests",
                  "metadata": "{\\"kind\\":\\"CONTACT_REQUEST_SUBMITTED\\"}",
                  "idempotencyKey": "contact-req-new:%s:%s"
                }
                """.formatted(candidateId, reqId, candidateId);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/notifications/internal/send")
                        .header("X-Internal-Service-Token", "dev-internal-service-token-change-in-prod")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("CONTACT_REQUEST_SUBMITTED"))
                .andExpect(jsonPath("$.data.actionUrl").value("/candidate/contact-requests"));
    }
}
