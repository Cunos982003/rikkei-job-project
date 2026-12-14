package com.example.ai_career_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.metrics.AiMetrics;
import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.repository.AiLogRepository;
import com.example.ai_career_service.service.AiConfigService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class InternalAiStatsControllerTests {

    private static final String TOKEN = "test-internal-token";

    @Test
    void rejectsInvalidToken() throws Exception {
        AiLogRepository repo = mock(AiLogRepository.class);
        AiConfigService configService = mock(AiConfigService.class);
        AiMetrics metrics = new AiMetrics(new SimpleMeterRegistry());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                new InternalAiStatsController(repo, configService, metrics, TOKEN, Clock.fixed(Instant.now(), ZoneOffset.UTC)))
                .build();

        mockMvc.perform(get("/internal/v1/ai/stats"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/internal/v1/ai/stats").header("X-Internal-Service-Token", "wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returnsAggregatedAiStatsAndFallbackRate() throws Exception {
        AiLogRepository repo = mock(AiLogRepository.class);
        AiConfigService configService = mock(AiConfigService.class);
        AiMetrics metrics = new AiMetrics(new SimpleMeterRegistry());
        metrics.recordFallback("gemini");

        AiConfig cfg = new AiConfig();
        cfg.setProvider("gemini");
        cfg.setEnabled(true);
        when(configService.getCurrentConfig()).thenReturn(cfg);
        when(repo.countByStatusSince(any())).thenReturn(List.of(
                new Object[] { AiLogStatus.OK, 7L },
                new Object[] { AiLogStatus.ERROR, 2L },
                new Object[] { AiLogStatus.BLOCKED, 1L }));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                new InternalAiStatsController(repo, configService, metrics, TOKEN, Clock.fixed(Instant.now(), ZoneOffset.UTC)))
                .build();

        mockMvc.perform(get("/internal/v1/ai/stats")
                        .param("windowHours", "24")
                        .header("X-Internal-Service-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeProvider").value("gemini"))
                .andExpect(jsonPath("$.data.totalRequests").value(10))
                .andExpect(jsonPath("$.data.okCount").value(7))
                .andExpect(jsonPath("$.data.errorCount").value(2))
                .andExpect(jsonPath("$.data.fallbackCount").value(2))
                .andExpect(jsonPath("$.data.fallbackRatePercent").value(20.0));
    }
}

