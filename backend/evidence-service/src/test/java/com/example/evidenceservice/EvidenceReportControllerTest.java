package com.example.evidenceservice;

import com.example.evidenceservice.service.NotificationClient;
import com.example.evidenceservice.service.ProfileServiceClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class EvidenceReportControllerTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @MockitoBean
    private ProfileServiceClient profileServiceClient;

    @MockitoBean
    private NotificationClient notificationClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void candidateCanSubmitReport_andAdminCanResolve() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        MvcResult createResult = mockMvc.perform(post("/reports")
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE")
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
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden());

        // Admin lists and resolves
        mockMvc.perform(get("/reports")
                        .header("X-User-Role", "ADMIN")
                        .param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(reportId));

        mockMvc.perform(post("/reports/{id}/resolve", reportId)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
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
                        .header("X-User-Id", reporterId.toString())
                        .header("X-User-Role", "CANDIDATE")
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
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Đã kiểm tra, thông tin khớp với JD đã duyệt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISMISSED"));
    }

    @Test
    void iocReportLifecycle_andMyHistory_worksWithLevel2Resync() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        MvcResult createResult = mockMvc.perform(post("/reports")
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceId", internshipId.toString(),
                                "targetType", "INTERNSHIP",
                                "targetLabel", "Đợt thực tập IOC Q2/2026 - Dự án Rikkei",
                                "reason", "Số task nghiệm thu chưa cập nhật đủ từ lms-pm"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.targetType").value("INTERNSHIP"))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andReturn();

        String reportId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(get("/reports/me")
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(reportId))
                .andExpect(jsonPath("$.data.items[0].targetType").value("INTERNSHIP"));

        mockMvc.perform(post("/reports/{id}/resolve", reportId)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Đã đồng bộ lại dữ liệu thực tập IOC",
                                "resyncInternship", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));

        verify(profileServiceClient).resyncUserInternships(candidateId);
        verify(notificationClient).sendInAppNotification(any(), anyString(), anyString(), anyString(), anyMap());
    }
}
