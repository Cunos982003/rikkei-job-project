package com.example.evidenceservice;

import com.example.evidenceservice.service.AssessmentServiceClient;
import com.example.evidenceservice.service.AuthServiceClient;
import com.example.evidenceservice.service.NotificationClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class EvidenceReportControllerTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @MockitoBean
    private AssessmentServiceClient assessmentServiceClient;

    @MockitoBean
    private NotificationClient notificationClient;

    @MockitoBean
    private AuthServiceClient authServiceClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    private String bearerToken(UUID userId, String role) {
        return "Bearer " + Jwts.builder()
                .subject(userId.toString())
                .claim("role", role.startsWith("ROLE_") ? role : "ROLE_" + role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000L))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void unauthenticatedOrSpoofedHeader_isRejected() throws Exception {
        UUID victimId = UUID.randomUUID();

        // Raw X-User-Role: ADMIN without JWT must return 401
        mockMvc.perform(get("/reports")
                        .header("X-User-Id", victimId.toString())
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        // Candidate JWT attempting to spoof X-User-Role: ADMIN must return 403
        mockMvc.perform(get("/reports")
                        .header("Authorization", bearerToken(victimId, "CANDIDATE"))
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        // Invalid JWT signature must return 401
        String forged = "Bearer " + Jwts.builder()
                .subject(victimId.toString())
                .claim("role", "ROLE_ADMIN")
                .signWith(Keys.hmacShaKeyFor("wrong-secret-key-must-be-at-least-32-bytes-long!".getBytes(StandardCharsets.UTF_8)))
                .compact();
        mockMvc.perform(get("/reports")
                        .header("Authorization", forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void candidateCanSubmitReport_andAdminCanResolve() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "EXAM", null)
        ));

        MvcResult createResult = mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "reason", "Điểm chứng chỉ AWS bị ghi nhận thấp hơn thực tế"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andReturn();

        JsonNode createdNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String reportId = createdNode.path("data").path("id").asText();

        // Candidate cannot list admin reports
        mockMvc.perform(get("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE")))
                .andExpect(status().isForbidden());

        // Admin lists and resolves
        mockMvc.perform(get("/reports")
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(reportId));

        mockMvc.perform(post("/reports/{id}/resolve", reportId)
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Đã đối chiếu lại chứng chỉ gốc"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    @Test
    void violationReportLifecycle_worksForAdmin() throws Exception {
        UUID reporterId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        MvcResult createResult = mockMvc.perform(post("/violations")
                        .header("Authorization", bearerToken(reporterId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetType", "JOB_POSTING",
                                "targetId", jobId.toString(),
                                "targetLabel", "Java Developer (Đợt 5)",
                                "category", "MISLEADING_INFO",
                                "reason", "Tin tuyển dụng ghi sai mức lương và địa điểm"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andReturn();

        String violationId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(post("/violations/{id}/dismiss", violationId)
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Đã kiểm tra, thông tin khớp với JD đã duyệt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISMISSED"));
    }

    @Test
    void createEvidenceReport_rejectsUnsupportedInternshipTargetType() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();

        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", internshipId.toString(),
                                "targetType", "INTERNSHIP",
                                "reason", "Số task nghiệm thu chưa cập nhật đủ"
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void methodB_forwardToMentor_andMentorResolve_notifiesAllParties() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "EXAM", null)
        ));
        UUID mentorId = UUID.randomUUID();

        when(authServiceClient.listAdminIds()).thenReturn(List.of(adminId));
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "MENTOR", mentorId)
        ));
        when(authServiceClient.findById(mentorId)).thenReturn(Optional.of(
                new AuthServiceClient.UserSummary(mentorId, "mentor@rikkei.edu.vn", "Mentor A", "MENTOR")
        ));

        MvcResult createResult = mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "targetType", "SKILL_EVIDENCE",
                                "targetLabel", "Java Core",
                                "reason", "Điểm bài đánh giá bị nhập thiếu"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        String reportId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(post("/reports/{id}/forward-mentor", reportId)
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "mentorId", mentorId.toString(),
                                "adminNote", "Nhờ Mentor đối chiếu lại bài chấm"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FORWARDED_TO_MENTOR"))
                .andExpect(jsonPath("$.data.assignedMentorId").value(mentorId.toString()));

        mockMvc.perform(get("/reports/mentor")
                        .header("Authorization", bearerToken(mentorId, "MENTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(reportId));

        mockMvc.perform(post("/reports/{id}/mentor-resolve", reportId)
                        .header("Authorization", bearerToken(mentorId, "MENTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Đã kiểm tra và cập nhật điểm mới",
                                "updatedScore", 90,
                                "verified", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));

        verify(assessmentServiceClient).updateSkillEvidenceByMentor(
                eq(evidenceId), eq(mentorId), eq("Đã kiểm tra và cập nhật điểm mới"),
                eq((short) 90), eq(null), eq(true)
        );
        verify(notificationClient, atLeast(4)).sendInAppNotification(any(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    void methodB_forwardToMentor_autoResolvesOriginalMentorFromEvidence() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "EXAM", null)
        ));
        UUID originalMentorId = UUID.randomUUID();

        when(authServiceClient.listAdminIds()).thenReturn(List.of(adminId));
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "MENTOR", originalMentorId)
        ));
        when(assessmentServiceClient.getEvidenceMentor(evidenceId, adminId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceMentorInfo(evidenceId, "MENTOR", originalMentorId)
        ));
        when(authServiceClient.findById(originalMentorId)).thenReturn(Optional.of(
                new AuthServiceClient.UserSummary(originalMentorId, "mentor.old@rikkei.edu.vn", "Mentor Cu", "MENTOR")
        ));

        MvcResult createResult = mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "targetType", "SKILL_EVIDENCE",
                                "targetLabel", "Spring Boot",
                                "reason", "Nhờ kiểm tra lại điểm đánh giá"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        String reportId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(post("/reports/{id}/forward-mentor", reportId)
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adminNote", "Tự động chuyển lại cho Mentor đã chấm"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FORWARDED_TO_MENTOR"))
                .andExpect(jsonPath("$.data.assignedMentorId").value(originalMentorId.toString()))
                .andExpect(jsonPath("$.data.assignedMentorEmail").value("mentor.old@rikkei.edu.vn"));
    }

    @Test
    void createEvidenceReport_blocksReportingAnotherUsersEvidence() throws Exception {
        UUID attackerId = UUID.randomUUID();
        UUID victimId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();

        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, victimId, "MENTOR", UUID.randomUUID())
        ));

        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(attackerId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "reason", "Cố tình báo sai bằng chứng của người khác"
                        ))))
                .andExpect(status().isForbidden());
    }

    @Test
    void internalErasure_requiresInternalToken_andDeletesUserEvidenceReports() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, userId, "EXAM", null)
        ));

        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(userId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "reason", "Cần xóa khi user yêu cầu GDPR"
                        ))))
                .andExpect(status().isCreated());

        // Without internal token -> rejected
        mockMvc.perform(delete("/api/v1/profiles/internal/{userId}/erasure", userId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/profiles/internal/{userId}/erasure", userId)
                        .header("Authorization", bearerToken(userId, "CANDIDATE")))
                .andExpect(status().isForbidden());

        // With valid internal token -> 200 and user's evidence reports removed
        mockMvc.perform(delete("/api/v1/profiles/internal/{userId}/erasure", userId)
                        .header("X-Internal-Service-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/reports/me")
                        .header("Authorization", bearerToken(userId, "CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void createEvidenceReport_failsClosedWhenEvidenceMissingOrAssessmentUnavailable() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID missingEvidenceId = UUID.randomUUID();
        UUID unavailableEvidenceId = UUID.randomUUID();

        when(assessmentServiceClient.getEvidenceInfo(missingEvidenceId)).thenReturn(Optional.empty());
        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", missingEvidenceId.toString(),
                                "reason", "Báo sai bằng chứng không tồn tại"
                        ))))
                .andExpect(status().isNotFound());

        when(assessmentServiceClient.getEvidenceInfo(unavailableEvidenceId))
                .thenThrow(new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "Không thể xác thực bằng chứng từ assessment-service"
                ));
        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", unavailableEvidenceId.toString(),
                                "reason", "Báo sai khi assessment-service lỗi"
                        ))))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void cancelComplaint_rejectsReasonExceeding1000Characters() throws Exception {
        UUID staffId = UUID.randomUUID();
        UUID complaintId = UUID.randomUUID();
        String tooLongReason = "a".repeat(1001);

        mockMvc.perform(post("/api/v1/intern-complaints/{id}/cancel", complaintId)
                        .header("Authorization", bearerToken(staffId, "STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", tooLongReason))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateOpenReports_areRejectedAndVersionIncrementsOnResolve() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(assessmentServiceClient.getEvidenceInfo(evidenceId)).thenReturn(Optional.of(
                new AssessmentServiceClient.EvidenceOwnershipInfo(evidenceId, candidateId, "EXAM", null)
        ));

        MvcResult createdEv = mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "reason", "Báo sai lần đầu"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.version").value(0))
                .andReturn();
        String evReportId = objectMapper.readTree(createdEv.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(post("/reports")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", evidenceId.toString(),
                                "reason", "Báo sai trùng lặp"
                        ))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/reports/{id}/resolve", evReportId)
                        .header("Authorization", bearerToken(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Đã kiểm tra"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        // Duplicate open violation report from same reporter on same target is rejected
        mockMvc.perform(post("/violations")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetType", "JOB_POSTING",
                                "targetId", jobId.toString(),
                                "category", "SPAM",
                                "reason", "Tin rác lần 1"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.version").value(0));

        mockMvc.perform(post("/violations")
                        .header("Authorization", bearerToken(candidateId, "CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetType", "JOB_POSTING",
                                "targetId", jobId.toString(),
                                "category", "SPAM",
                                "reason", "Tin rác lần 2"
                        ))))
                .andExpect(status().isBadRequest());
    }
}
