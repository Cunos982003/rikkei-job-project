package com.example.recruitment_service.dashboard;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "app.admin-dashboard")
@Getter
@Setter
public class AdminDashboardProperties {

    private int cacheTtlSeconds = 45;
    private long upstreamTimeoutMs = 3000L;
    private String timezone = "Asia/Ho_Chi_Minh";
    private AlertsConfig alerts = new AlertsConfig();

    // Explicit getters for Lombok compatibility
    public int getCacheTtlSeconds() { return cacheTtlSeconds; }
    public void setCacheTtlSeconds(int cacheTtlSeconds) { this.cacheTtlSeconds = cacheTtlSeconds; }

    public long getUpstreamTimeoutMs() { return upstreamTimeoutMs; }
    public void setUpstreamTimeoutMs(long upstreamTimeoutMs) { this.upstreamTimeoutMs = upstreamTimeoutMs; }

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public AlertsConfig getAlerts() { return alerts; }
    public void setAlerts(AlertsConfig alerts) { this.alerts = alerts; }

    @Getter
    @Setter
    public static class AlertsConfig {
        private int stalePendingJobsHours = 48;
        private int staleApplicationsHours = 72;
        private int aiWindowHours = 24;
        private double aiFallbackRateThresholdPercent = 15.0;

        // Explicit getters for Lombok compatibility
        public int getStalePendingJobsHours() { return stalePendingJobsHours; }
        public void setStalePendingJobsHours(int stalePendingJobsHours) { this.stalePendingJobsHours = stalePendingJobsHours; }

        public int getStaleApplicationsHours() { return staleApplicationsHours; }
        public void setStaleApplicationsHours(int staleApplicationsHours) { this.staleApplicationsHours = staleApplicationsHours; }

        public int getAiWindowHours() { return aiWindowHours; }
        public void setAiWindowHours(int aiWindowHours) { this.aiWindowHours = aiWindowHours; }

        public double getAiFallbackRateThresholdPercent() { return aiFallbackRateThresholdPercent; }
        public void setAiFallbackRateThresholdPercent(double aiFallbackRateThresholdPercent) { this.aiFallbackRateThresholdPercent = aiFallbackRateThresholdPercent; }

        public int getAiMinSamples() { return aiMinSamples; }
        public void setAiMinSamples(int aiMinSamples) { this.aiMinSamples = aiMinSamples; }

        public int getLockedAccountsThreshold() { return lockedAccountsThreshold; }
        public void setLockedAccountsThreshold(int lockedAccountsThreshold) { this.lockedAccountsThreshold = lockedAccountsThreshold; }
        private int aiMinSamples = 5;
        private int lockedAccountsThreshold = 1;
    }
}
