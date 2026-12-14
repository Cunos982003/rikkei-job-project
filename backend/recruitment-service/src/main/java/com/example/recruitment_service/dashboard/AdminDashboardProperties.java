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

    @Getter
    @Setter
    public static class AlertsConfig {
        private int stalePendingJobsHours = 48;
        private int staleApplicationsHours = 72;
        private int aiWindowHours = 24;
        private double aiFallbackRateThresholdPercent = 15.0;
        private int aiMinSamples = 5;
        private int lockedAccountsThreshold = 1;
    }
}
