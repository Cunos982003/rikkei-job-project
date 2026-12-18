package com.example.recruitment_service.dashboard;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class AdminDashboardUpstreamClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient authClient;
    private final RestClient jobClient;
    private final RestClient aiClient;
    private final String internalServiceToken;

    @Autowired
    public AdminDashboardUpstreamClient(
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}")
            String authServiceUrl,
            @Value("${app.integrations.job-service-url:${JOB_SERVICE_URL:http://localhost:8085}}")
            String jobServiceUrl,
            @Value("${app.integrations.ai-career-service-url:${AI_CAREER_SERVICE_URL:http://localhost:8090}}")
            String aiServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}")
            String internalServiceToken,
            AdminDashboardProperties properties) {
        this(
                createClient(authServiceUrl, properties.getUpstreamTimeoutMs()),
                createClient(jobServiceUrl, properties.getUpstreamTimeoutMs()),
                createClient(aiServiceUrl, properties.getUpstreamTimeoutMs()),
                internalServiceToken);
    }

    AdminDashboardUpstreamClient(
            RestClient authClient,
            RestClient jobClient,
            RestClient aiClient,
            String internalServiceToken) {
        this.authClient = authClient;
        this.jobClient = jobClient;
        this.aiClient = aiClient;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    private static RestClient createClient(String baseUrl, long timeoutMs) {
        int safeTimeout = (int) Math.max(500L, Math.min(timeoutMs, 15_000L));
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(safeTimeout);
        factory.setReadTimeout(safeTimeout);
        return RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(baseUrl)
                .build();
    }

    public AuthUserStatsData fetchAuthUserStats() {
        RestClient.RequestHeadersSpec<?> req = authClient.get()
                .uri("/api/v1/auth/internal/users/stats");
        if (!internalServiceToken.isBlank()) {
            req = req.header(INTERNAL_TOKEN_HEADER, internalServiceToken);
        }
        AuthStatsEnvelope envelope = req.retrieve().body(AuthStatsEnvelope.class);
        if (envelope == null || envelope.data() == null) {
            throw new IllegalStateException("auth-service trả về dữ liệu thống kê rỗng");
        }
        return envelope.data();
    }

    public JobAdminStatsData fetchJobAdminStats(int stalePendingHours) {
        RestClient.RequestHeadersSpec<?> req = jobClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/jobs/internal/admin-stats")
                        .queryParam("stalePendingHours", stalePendingHours)
                        .build());
        if (!internalServiceToken.isBlank()) {
            req = req.header(INTERNAL_TOKEN_HEADER, internalServiceToken);
        }
        JobStatsEnvelope envelope = req.retrieve().body(JobStatsEnvelope.class);
        if (envelope == null || envelope.data() == null) {
            throw new IllegalStateException("job-service trả về dữ liệu thống kê rỗng");
        }
        return envelope.data();
    }

    public AiStatsData fetchAiStats(int windowHours) {
        RestClient.RequestHeadersSpec<?> req = aiClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/internal/v1/ai/stats")
                        .queryParam("windowHours", windowHours)
                        .build());
        if (!internalServiceToken.isBlank()) {
            req = req.header(INTERNAL_TOKEN_HEADER, internalServiceToken);
        }
        AiStatsEnvelope envelope = req.retrieve().body(AiStatsEnvelope.class);
        if (envelope == null || envelope.data() == null) {
            throw new IllegalStateException("ai-career-service trả về dữ liệu thống kê rỗng");
        }
        return envelope.data();
    }

    public record AuthStatsEnvelope(Boolean success, AuthUserStatsData data) {
    }

    public record AuthUserStatsData(
            long total,
            Map<String, Long> byRole,
            Map<String, Long> byStatus,
            long lockedCount,
            List<LockedUserItem> recentLockedUsers) {
    }

    public record LockedUserItem(
            UUID id,
            String email,
            String fullName,
            String role,
            String lockedReason,
            Instant lockedAt,
            Instant lockedUntil) {
    }

    public record JobStatsEnvelope(Boolean success, JobAdminStatsData data) {
    }

    public record JobAdminStatsData(
            long companiesTotal,
            long companiesActive,
            long companiesLocked,
            long jobsTotal,
            long jobsDraft,
            long jobsPending,
            long jobsApproved,
            long jobsRejected,
            long jobsClosed,
            long jobsExpired,
            long stalePendingJobs,
            int stalePendingHours) {
    }

    public record AiStatsEnvelope(Boolean success, AiStatsData data) {
    }

    public record AiStatsData(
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
