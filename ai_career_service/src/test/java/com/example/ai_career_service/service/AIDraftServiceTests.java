package com.example.ai_career_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.dto.draft.AIDraftRequest;
import com.example.ai_career_service.enums.AIDraftSection;
import com.example.ai_career_service.enums.AIDraftStatus;
import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.exception.AiDisabledException;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.integration.AIDraftCvWriter;
import com.example.ai_career_service.integration.AIDraftDataSource;
import com.example.ai_career_service.mapper.AIDraftMapper;
import com.example.ai_career_service.model.AIDraft;
import com.example.ai_career_service.provider.AIProvider;
import com.example.ai_career_service.provider.AiCallResult;
import com.example.ai_career_service.repository.AIDraftRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AIDraftServiceTests {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CV_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Mock
    private AIDraftRepository repository;

    @Mock
    private AIDraftDataSource dataSource;

    @Mock
    private AIDraftCvWriter cvWriter;

    @Mock
    private AIProvider aiProvider;

    @Mock
    private AiGatewayService aiGatewayService;

    private AIDraftService service;

    @BeforeEach
    void setUp() {
        service = new AIDraftService(
                repository,
                dataSource,
                cvWriter,
                aiProvider,
                new AIDraftMapper(),
                new ObjectMapper(),
                aiGatewayService);
    }

    @Test
    void createsDraftAndWarnsAboutUnsupportedSkillsAndNumbers() throws Exception {
        var snapshot = new ObjectMapper().readTree("""
                {"verifiedSkills":["Java"],"projects":[{"description":"Built Java APIs"}]}
                """);
        when(dataSource.loadInputSnapshot(USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null))
                .thenReturn(snapshot);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(new AiGatewayService.AiExecutionOutcome(
                        new AiCallResult("""
                                {"content":"Built Java APIs with Rust and improved performance by 20% in 3 years.",
                                 "skills":["Java","Rust"]}
                                """, 10, 20),
                        null));
        when(repository.save(any(AIDraft.class))).thenAnswer(invocation -> {
            AIDraft draft = invocation.getArgument(0);
            draft.setId(DRAFT_ID);
            return draft;
        });

        var response = service.createDraft(
                USER_ID,
                CV_ID,
                new AIDraftRequest(AIDraftSection.SUMMARY, null, null));

        assertThat(response.id()).isEqualTo(DRAFT_ID);
        assertThat(response.status()).isEqualTo(AIDraftStatus.DRAFT);
        assertThat(response.warnings())
                .containsExactly(
                        "Tên kỹ năng/công nghệ không có trong dữ liệu đầu vào: Rust",
                        "Số liệu không có trong dữ liệu đầu vào: 20%",
                        "Số liệu không có trong dữ liệu đầu vào: 3 years");
    }

    @Test
    void acceptsOnlyOwnedDraftAndWritesItBeforeChangingStatus() {
        AIDraft draft = new AIDraft();
        draft.setId(DRAFT_ID);
        draft.setUserId(USER_ID);
        draft.setCvId(CV_ID);
        draft.setSection(AIDraftSection.PROJECT);
        draft.setOutput("Project description");
        draft.setStatus(AIDraftStatus.DRAFT);
        when(repository.findByIdAndUserId(DRAFT_ID, USER_ID)).thenReturn(Optional.of(draft));
        when(repository.save(draft)).thenReturn(draft);

        var response = service.accept(USER_ID, DRAFT_ID);

        verify(cvWriter).writeDraft(draft);
        assertThat(response.status()).isEqualTo(AIDraftStatus.ACCEPTED);
    }

    @Test
    void trimsDraftHistoryToFiveMostRecentPerCv() throws Exception {
        var snapshot = new ObjectMapper().readTree("""
                {"verifiedSkills":["Java"]}
                """);
        when(dataSource.loadInputSnapshot(USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null))
                .thenReturn(snapshot);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(new AiGatewayService.AiExecutionOutcome(
                        new AiCallResult("""
                                {"content":"Java developer.","skills":["Java"]}
                                """, 10, 10),
                        null));
        when(repository.save(any(AIDraft.class))).thenAnswer(invocation -> {
            AIDraft draft = invocation.getArgument(0);
            draft.setId(DRAFT_ID);
            return draft;
        });

        List<AIDraft> sevenDrafts = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            AIDraft d = new AIDraft();
            d.setId(UUID.randomUUID());
            sevenDrafts.add(d);
        }
        when(repository.findAllByCvIdAndUserIdOrderByCreatedAtDesc(CV_ID, USER_ID))
                .thenReturn(sevenDrafts);

        service.createDraft(USER_ID, CV_ID, new AIDraftRequest(AIDraftSection.SUMMARY, null, null));

        verify(aiGatewayService).execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), eq(true));
        verify(repository).deleteAll(sevenDrafts.subList(5, 7));
    }

    @Test
    void rejectsCreateDraftWhenDailyQuotaExceeded() {
        var snapshot = new ObjectMapper().createObjectNode();
        when(dataSource.loadInputSnapshot(USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null))
                .thenReturn(snapshot);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), anyBoolean()))
                .thenThrow(new QuotaExceededException(
                        "Quota exceeded",
                        new AiQuotaResponse(30, 30, 0, "2026-12-01T00:00:00+07:00")));

        assertThatThrownBy(() -> service.createDraft(
                USER_ID, CV_ID, new AIDraftRequest(AIDraftSection.SUMMARY, null, null)))
                .isInstanceOf(QuotaExceededException.class);
    }

    @Test
    void propagatesAiDisabledExceptionWithout500() {
        var snapshot = new ObjectMapper().createObjectNode();
        when(dataSource.loadInputSnapshot(USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null))
                .thenReturn(snapshot);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), anyBoolean()))
                .thenThrow(new AiDisabledException());

        assertThatThrownBy(() -> service.createDraft(
                USER_ID, CV_ID, new AIDraftRequest(AIDraftSection.SUMMARY, null, null)))
                .isInstanceOf(AiDisabledException.class)
                .hasMessage("AI đang tạm tắt");
    }

    @Test
    void doesNotAllowJdOnlySkillsOrNumbersToBypassCandidateEvidenceGrounding() throws Exception {
        var snapshot = new ObjectMapper().readTree("""
                {
                  "verifiedSkills": [{"name": "Java", "score": 80}],
                  "targetJobTitle": "Senior Rust DevOps 5 years",
                  "jobSkills": [{"skillName": "Rust"}, {"skillName": "Kubernetes"}],
                  "projects": [{"name": "Order API", "description": "Built Java APIs"}]
                }
                """);
        when(dataSource.loadInputSnapshot(USER_ID, CV_ID, AIDraftSection.SUMMARY, null, null))
                .thenReturn(snapshot);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.CV), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(new AiGatewayService.AiExecutionOutcome(
                        new AiCallResult("""
                                {"content":"Built Rust and Kubernetes services with 5 years experience.",
                                 "skills":["Rust","Kubernetes"]}
                                """, 10, 20),
                        null));
        when(repository.save(any(AIDraft.class))).thenAnswer(inv -> {
            AIDraft draft = inv.getArgument(0);
            draft.setId(DRAFT_ID);
            return draft;
        });

        var response = service.createDraft(
                USER_ID,
                CV_ID,
                new AIDraftRequest(AIDraftSection.SUMMARY, null, null));

        assertThat(response.warnings())
                .containsExactly(
                        "Tên kỹ năng/công nghệ không có trong dữ liệu đầu vào: Rust",
                        "Tên kỹ năng/công nghệ không có trong dữ liệu đầu vào: Kubernetes",
                        "Số liệu không có trong dữ liệu đầu vào: 5 years");
    }

    @Test
    void acceptRevertsToDraftIfCvWriterFails() {
        AIDraft draft = new AIDraft();
        draft.setId(DRAFT_ID);
        draft.setUserId(USER_ID);
        draft.setCvId(CV_ID);
        draft.setSection(AIDraftSection.PROJECT);
        draft.setOutput("Project description");
        draft.setStatus(AIDraftStatus.DRAFT);
        when(repository.findByIdAndUserId(DRAFT_ID, USER_ID)).thenReturn(Optional.of(draft));
        when(repository.save(draft)).thenReturn(draft);
        org.mockito.Mockito.doThrow(new IllegalStateException("profile-service down"))
                .when(cvWriter).writeDraft(draft);

        assertThatThrownBy(() -> service.accept(USER_ID, DRAFT_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(draft.getStatus()).isEqualTo(AIDraftStatus.DRAFT);
    }
}
