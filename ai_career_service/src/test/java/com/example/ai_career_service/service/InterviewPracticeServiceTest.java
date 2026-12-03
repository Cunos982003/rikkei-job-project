package com.example.ai_career_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.model.InterviewPractice;
import com.example.ai_career_service.provider.AiCallResult;
import com.example.ai_career_service.repository.InterviewPracticeRepository;
import com.example.ai_career_service.repository.PracticeQuestionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class InterviewPracticeServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000021");
    private static final UUID JOB_ID = UUID.fromString("00000000-0000-0000-0000-000000000022");

    @Mock
    private InterviewPracticeRepository practiceRepository;

    @Mock
    private PracticeQuestionRepository questionRepository;

    @Mock
    private AiGatewayService aiGatewayService;

    private InterviewPracticeService service;

    @BeforeEach
    void setUp() {
        service = new InterviewPracticeService(
                practiceRepository,
                questionRepository,
                aiGatewayService,
                new ObjectMapper());
        ReflectionTestUtils.setField(service, "jobServiceUrl", "http://localhost:59999");
        ReflectionTestUtils.setField(service, "maxPracticesPerUser", 50);
        ReflectionTestUtils.setField(service, "dailyPracticeLimit", 5);
        ReflectionTestUtils.setField(service, "timezone", "Asia/Ho_Chi_Minh");
    }

    @Test
    void rejectsCreationWhenUserReachedDailyPracticeLimit() {
        when(practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(eq(USER_ID), any())).thenReturn(5L);

        assertThatThrownBy(() -> service.createPractice(USER_ID, JOB_ID))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("5");

        verifyNoInteractions(aiGatewayService);
    }

    @Test
    void rejectsCreationWhenUserReachedMaxStoredPractices() {
        when(practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(eq(USER_ID), any())).thenReturn(0L);
        when(practiceRepository.countByUserId(USER_ID)).thenReturn(50L);

        assertThatThrownBy(() -> service.createPractice(USER_ID, JOB_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(rse.getReason()).contains("50").contains("xóa bớt");
                });

        verifyNoInteractions(aiGatewayService);
    }

    @Test
    void allowsCreationWhenBelowMaxStoredPractices() {
        when(practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(eq(USER_ID), any())).thenReturn(0L);
        when(practiceRepository.countByUserId(USER_ID)).thenReturn(49L);
        String questionsJson = """
                [
                  {"qOrder": 1, "question": "Q1", "type": "TECH"},
                  {"qOrder": 2, "question": "Q2", "type": "TECH"},
                  {"qOrder": 3, "question": "Q3", "type": "TECH"},
                  {"qOrder": 4, "question": "Q4", "type": "BEHAVIOR"},
                  {"qOrder": 5, "question": "Q5", "type": "BEHAVIOR"}
                ]
                """;
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.PRACTICE), any(), any(), any(), eq(false)))
                .thenReturn(new AiGatewayService.AiExecutionOutcome(new AiCallResult(questionsJson, 10, 20), null));
        when(practiceRepository.save(any(InterviewPractice.class)))
                .thenAnswer(inv -> {
                    InterviewPractice saved = inv.getArgument(0);
                    saved.setId(UUID.randomUUID());
                    return saved;
                });

        var created = service.createPractice(USER_ID, JOB_ID);
        assertThat(created.questions()).hasSize(5);
    }

    @Test
    void throwsBadGatewayInsteadOfMockFallbackWhenAiReturnsInvalidJson() {
        when(practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(eq(USER_ID), any())).thenReturn(0L);
        when(practiceRepository.countByUserId(USER_ID)).thenReturn(0L);
        when(aiGatewayService.execute(eq(USER_ID), eq(AiFeature.PRACTICE), any(), any(), any(), eq(false)))
                .thenReturn(new AiGatewayService.AiExecutionOutcome(new AiCallResult("not-json", 5, 5), null));

        assertThatThrownBy(() -> service.createPractice(USER_ID, JOB_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(rse.getReason()).contains("Dịch vụ AI");
                });
    }
}
