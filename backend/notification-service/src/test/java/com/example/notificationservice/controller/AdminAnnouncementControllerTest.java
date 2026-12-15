package com.example.notificationservice.controller;

import com.example.notificationservice.dto.CreateSystemAnnouncementRequest;
import com.example.notificationservice.dto.PreviewRecipientsResponse;
import com.example.notificationservice.dto.SystemAnnouncementDto;
import com.example.notificationservice.entity.SystemAnnouncement;
import com.example.notificationservice.service.SystemAnnouncementService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AdminAnnouncementControllerTest {

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Value("${app.jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}")
    private String jwtSecret;

    @MockitoBean
    private SystemAnnouncementService announcementService;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    @Test
    void nonAdminRoles_receive403Forbidden() throws Exception {
        for (String role : List.of("CANDIDATE", "HR", "STAFF", "MENTOR")) {
            String token = jwt(UUID.randomUUID(), role);
            mockMvc.perform(get("/api/v1/admin/announcements")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/announcements/preview-recipients")
                            .param("roles", "HR")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/admin/announcements")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CreateSystemAnnouncementRequest("T", "C", "HR"))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminCanCreatePreviewAndSend_andDuplicateSendReturns409() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID announcementId = UUID.randomUUID();
        String adminToken = jwt(adminId, "ADMIN");

        // Missing title -> 400 Bad Request
        mockMvc.perform(post("/api/v1/admin/announcements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"content\":\"Noi dung\"}"))
                .andExpect(status().isBadRequest());

        when(announcementService.previewRecipients("HR"))
                .thenReturn(PreviewRecipientsResponse.builder()
                        .totalRecipients(5L)
                        .byRole(Map.of("HR", 5L))
                        .build());

        mockMvc.perform(get("/api/v1/admin/announcements/preview-recipients")
                        .param("roles", "HR")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRecipients").value(5));

        SystemAnnouncementDto draft = new SystemAnnouncementDto(
                announcementId, "Bảo trì", "Nội dung", "HR", adminId, OffsetDateTime.now(), 0,
                "DRAFT", null, null, null);
        when(announcementService.createAnnouncement(any(), eq(adminId))).thenReturn(draft);

        mockMvc.perform(post("/api/v1/admin/announcements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSystemAnnouncementRequest("Bảo trì", "Nội dung", "HR"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(announcementId.toString()));

        SystemAnnouncementDto sending = new SystemAnnouncementDto(
                announcementId, "Bảo trì", "Nội dung", "HR", adminId, OffsetDateTime.now(), 5,
                "SENDING", OffsetDateTime.now(), null, null);
        when(announcementService.sendAnnouncement(announcementId, adminId))
                .thenReturn(sending)
                .thenThrow(new IllegalStateException("Thông báo đã được gửi hoặc đang trong quá trình gửi"));

        mockMvc.perform(post("/api/v1/admin/announcements/{id}/send", announcementId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SENDING"));

        mockMvc.perform(post("/api/v1/admin/announcements/{id}/send", announcementId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    private String jwt(UUID userId, String role) {
        return Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000L))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
