package com.example.assessmentservice.controller;

import com.example.assessmentservice.dto.BadgeSummaryDto;
import com.example.assessmentservice.repository.CandidateCompositeScoreRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.service.CompetencyQueryService;
import com.example.assessmentservice.service.SkillProfileMapper;
import com.example.assessmentservice.service.SkillProfileService;
import com.example.assessmentservice.service.SkillRecomputeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InternalAssessmentBadgesApiTest {

    private static final String TEST_TOKEN = "internal-token-badges";

    @Mock private SkillRecomputeService skillRecomputeService;
    @Mock private SkillProfileService skillProfileService;
    @Mock private SkillRepository skillRepo;
    @Mock private SkillMappingRepository mappingRepo;
    @Mock private SkillScoreRepository scoreRepo;
    @Mock private SkillEvidenceRepository evidenceRepo;
    @Mock private CandidateCompositeScoreRepository compositeScoreRepo;
    @Mock private SkillProfileMapper mapper;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private CompetencyQueryService competencyQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        InternalAssessmentController controller = new InternalAssessmentController(
                skillRecomputeService,
                skillProfileService,
                skillRepo,
                mappingRepo,
                scoreRepo,
                evidenceRepo,
                compositeScoreRepo,
                mapper,
                jdbcTemplate
        );
        controller.setCompetencyQueryService(competencyQueryService);
        ReflectionTestUtils.setField(controller, "internalServiceToken", TEST_TOKEN);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void rejectsMissingTokenWith403() throws Exception {
        mockMvc.perform(get("/api/v1/profiles/internal/{userId}/badges", UUID.randomUUID()))
                .andExpect(status().isForbidden());
    }

    @Test
    void returnsUserBadgesWhenAuthorized() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        when(competencyQueryService.getBadges(userId)).thenReturn(List.of(
                new BadgeSummaryDto(
                        ruleId,
                        "IOC_COMPLETED",
                        "Hoàn thành IOC",
                        "🚀",
                        "Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0",
                        null,
                        true,
                        "AUTO",
                        OffsetDateTime.parse("2026-12-20T09:00:00Z"),
                        null,
                        null,
                        null
                )
        ));

        mockMvc.perform(get("/api/v1/profiles/internal/{userId}/badges", userId)
                        .header("X-Internal-Service-Token", TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].code").value("IOC_COMPLETED"))
                .andExpect(jsonPath("$.data[0].name").value("Hoàn thành IOC"))
                .andExpect(jsonPath("$.data[0].granted").value(true));
    }
}
