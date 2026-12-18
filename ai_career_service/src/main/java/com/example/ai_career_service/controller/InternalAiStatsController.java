package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.metrics.AiMetrics;
import com.example.ai_career_service.model.AiConfig;
import com.example.ai_career_service.repository.AiLogRepository;
import com.example.ai_career_service.service.AiConfigService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class InternalAiStatsController {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final AiLogRepository aiLogRepository;
    private final AiConfigService aiConfigService;
    private final AiMetrics aiMetrics;
    private final String internalServiceToken;
    private final Clock clock;

    @Autowired
    public InternalAiStatsController(
            AiLogRepository aiLogRepository,
            AiConfigService aiConfigService,
            AiMetrics aiMetrics,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this(aiLogRepository, aiConfigService, aiMetrics, internalServiceToken, Clock.systemUTC());
    }

    InternalAiStatsController(
            AiLogRepository aiLogRepository,
            AiConfigService aiConfigService,
            AiMetrics aiMetrics,
            String internalServiceToken,
            Clock clock) {
        this.aiLogRepository = aiLogRepository;
        this.aiConfigService = aiConfigService;
        this.aiMetrics = aiMetrics;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        this.clock = clock;
    }

    @Operation(summary = "Lấy AI thống kê (nội bộ)")
    @GetMapping("/internal/v1/ai/stats")
    public ResponseEntity<ApiResponse<InternalAiStatsResponse>> getAiStats(
            @RequestParam(defaultValue = "24") int windowHours,
            @RequestHeader(name = INTERNAL_TOKEN_HEADER, required = false) String requestToken) {
        validateInternalToken(requestToken);

        int safeHours = Math.max(1, Math.min(windowHours, 24 * 30));
        Instant since = Instant.now(clock).minus(safeHours, ChronoUnit.HOURS);

        Map<AiLogStatus, Long> counts = new EnumMap<>(AiLogStatus.class);
        for (AiLogStatus status : AiLogStatus.values()) {
            counts.put(status, 0L);
        }
        for (Object[] row : aiLogRepository.countByStatusSince(since)) {
            if (row[0] instanceof AiLogStatus status && row[1] instanceof Number count) {
                counts.put(status, count.longValue());
            }
        }

        long okCount = counts.getOrDefault(AiLogStatus.OK, 0L);
        long errorCount = counts.getOrDefault(AiLogStatus.ERROR, 0L);
        long blockedCount = counts.getOrDefault(AiLogStatus.BLOCKED, 0L);
        long metricFallbacks = aiMetrics != null ? aiMetrics.getTotalFallbacks() : 0L;
        long fallbackCount = Math.max(errorCount, metricFallbacks);
        long totalRequests = Math.max(okCount + errorCount + blockedCount, okCount + fallbackCount + blockedCount);
        double fallbackRatePercent = totalRequests > 0
                ? Math.round((fallbackCount * 10_000.0) / totalRequests) / 100.0
                : 0.0;

        AiConfig config = aiConfigService != null ? aiConfigService.getCurrentConfig() : null;
        String activeProvider = config != null ? config.getProvider() : "unknown";
        boolean aiEnabled = config == null || config.isEnabled();

        InternalAiStatsResponse response = new InternalAiStatsResponse(
                safeHours,
                activeProvider,
                aiEnabled,
                totalRequests,
                okCount,
                errorCount,
                blockedCount,
                fallbackCount,
                fallbackRatePercent);

        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê AI thành công", response));
    }

    private void validateInternalToken(String requestToken) {
        if (internalServiceToken.isBlank()
                || requestToken == null
                || !MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service token");
        }
    }

    public record InternalAiStatsResponse(
            int windowHours,
            String activeProvider,
            boolean aiEnabled,
            long totalRequests,
            long okCount,
            long errorCount,
            long blockedCount,
            long fallbackCount,
            double fallbackRatePercent) {
    }
}
