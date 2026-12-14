package com.example.recruitment_service.scheduler;

import com.example.recruitment_service.metrics.SchedulerMetrics;
import com.example.recruitment_service.service.InterviewScheduleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class InterviewExpirationScheduler {
    private static final Logger log = LoggerFactory.getLogger(InterviewExpirationScheduler.class);

    private final InterviewScheduleService interviewScheduleService;
    private SchedulerMetrics schedulerMetrics;

    @Value("${app.interview.expiration-cron:0 * * * * *}")
    private String expirationCron = "0 * * * * *";

    public InterviewExpirationScheduler(InterviewScheduleService interviewScheduleService) {
        this.interviewScheduleService = interviewScheduleService;
    }

    @Autowired(required = false)
    public void setSchedulerMetrics(SchedulerMetrics schedulerMetrics) {
        this.schedulerMetrics = schedulerMetrics;
    }

    @Scheduled(cron = "${app.interview.expiration-cron:0 * * * * *}")
    public void runExpirationSweep() {
        if (schedulerMetrics != null) {
            schedulerMetrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_EXPIRATION, expirationCron, this::executeSweep);
        } else {
            executeSweep();
        }
    }

    private int executeSweep() {
        var result = interviewScheduleService.expireOverdueInterviewInvitations();
        if (result.expiredSlotsCount() > 0 || result.expiredInvitationsCount() > 0 || result.autoRejectedCount() > 0) {
            log.info(
                    "Interview expiration sweep completed: expiredSlots={}, expiredInvitations={}, autoRejectedApplications={}",
                    result.expiredSlotsCount(),
                    result.expiredInvitationsCount(),
                    result.autoRejectedCount());
        }
        return result.expiredSlotsCount() + result.expiredInvitationsCount() + result.autoRejectedCount();
    }
}
