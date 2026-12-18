package com.example.notificationservice.controller;

import com.example.notificationservice.common.GlobalExceptionHandler;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.service.NotificationService;
import com.example.notificationservice.service.NotificationSseService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class NotificationControllerSecurityTest {

    private static final String DEFAULT_JWT_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Autowired
    private WebApplicationContext webApplicationContext;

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
}
