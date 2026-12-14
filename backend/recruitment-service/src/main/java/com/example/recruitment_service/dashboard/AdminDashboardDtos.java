package com.example.recruitment_service.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class AdminDashboardDtos {

    private AdminDashboardDtos() {
    }

    public record UsersBlock(
            boolean degraded,
            String errorMessage,
            long total,
            long active,
            long locked,
            Map<String, Long> byRole,
            Map<String, Long> byStatus) {
        public static UsersBlock degraded(String errorMessage) {
            return new UsersBlock(true, errorMessage, 0L, 0L, 0L, Map.of(), Map.of());
        }
    }

    public record CompaniesBlock(
            boolean degraded,
            String errorMessage,
            long total,
            long active,
            long locked) {
        public static CompaniesBlock degraded(String errorMessage) {
            return new CompaniesBlock(true, errorMessage, 0L, 0L, 0L);
        }
    }

    public record JobsBlock(
            boolean degraded,
            String errorMessage,
            long total,
            long draft,
            long pending,
            long approved,
            long rejected,
            long closed,
            long expired) {
        public static JobsBlock degraded(String errorMessage) {
            return new JobsBlock(true, errorMessage, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
        }
    }

    public record RecruitmentBlock(
            boolean degraded,
            String errorMessage,
            long applicationsTotal,
            Map<String, Long> applicationsByStatus,
            long interviewsTotal,
            long interviewsScheduled,
            long interviewsDone,
            long interviewsCancelled,
            long offersTotal,
            long offersSent,
            long offersAccepted,
            long offersDeclined,
            long offersExpired,
            long hiredTotal) {
        public static RecruitmentBlock degraded(String errorMessage) {
            return new RecruitmentBlock(
                    true, errorMessage,
                    0L, Map.of(),
                    0L, 0L, 0L, 0L,
                    0L, 0L, 0L, 0L, 0L, 0L);
        }
    }

    public record AiHealthBlock(
            boolean degraded,
            String errorMessage,
            String activeProvider,
            boolean aiEnabled,
            long totalRequests,
            long okCount,
            long errorCount,
            long blockedCount,
            long fallbackCount,
            double fallbackRatePercent) {
        public static AiHealthBlock degraded(String errorMessage) {
            return new AiHealthBlock(true, errorMessage, "unknown", true, 0L, 0L, 0L, 0L, 0L, 0.0);
        }
    }

    public record AdminDashboardSummaryResponse(
            UsersBlock users,
            CompaniesBlock companies,
            JobsBlock jobs,
            RecruitmentBlock recruitment,
            AiHealthBlock ai,
            boolean degraded,
            boolean cached,
            Instant generatedAt,
            int cacheTtlSeconds) {

        public AdminDashboardSummaryResponse asCached(boolean cachedFlag) {
            return new AdminDashboardSummaryResponse(
                    users, companies, jobs, recruitment, ai,
                    degraded, cachedFlag, generatedAt, cacheTtlSeconds);
        }
    }

    public record TrendBucket(
            String key,
            String label,
            long applications,
            long interviews,
            long offers,
            long hired,
            double conversionRate) {
    }

    public record AdminDashboardTrendsResponse(
            String range,
            LocalDate fromDate,
            LocalDate toDate,
            long totalApplications,
            long interviewStageCount,
            long offerStageCount,
            long hiredCount,
            double interviewConversionRate,
            double offerConversionRate,
            double hireConversionRate,
            List<TrendBucket> points,
            boolean degraded,
            String errorMessage,
            boolean cached,
            Instant generatedAt,
            int cacheTtlSeconds) {

        public AdminDashboardTrendsResponse asCached(boolean cachedFlag) {
            return new AdminDashboardTrendsResponse(
                    range, fromDate, toDate,
                    totalApplications, interviewStageCount, offerStageCount, hiredCount,
                    interviewConversionRate, offerConversionRate, hireConversionRate,
                    points, degraded, errorMessage, cachedFlag, generatedAt, cacheTtlSeconds);
        }
    }

    public record DashboardAlertItem(
            String id,
            String type,
            String severity,
            String title,
            String description,
            long count,
            double metricValue,
            double threshold,
            String actionUrl,
            String actionLabel,
            String sourceService) {
    }

    public record SourceHealth(
            boolean degraded,
            String errorMessage) {
        public static SourceHealth healthy() {
            return new SourceHealth(false, null);
        }

        public static SourceHealth failed(String errorMessage) {
            return new SourceHealth(true, errorMessage);
        }
    }

    public record AlertThresholdsSnapshot(
            int stalePendingJobsHours,
            int staleApplicationsHours,
            int aiWindowHours,
            double aiFallbackRateThresholdPercent,
            int aiMinSamples,
            int lockedAccountsThreshold) {
    }

    public record AdminDashboardAlertsResponse(
            List<DashboardAlertItem> items,
            AlertThresholdsSnapshot thresholds,
            Map<String, SourceHealth> sources,
            boolean degraded,
            boolean cached,
            Instant generatedAt,
            int cacheTtlSeconds) {

        public AdminDashboardAlertsResponse asCached(boolean cachedFlag) {
            return new AdminDashboardAlertsResponse(
                    items, thresholds, sources, degraded, cachedFlag, generatedAt, cacheTtlSeconds);
        }
    }
}
