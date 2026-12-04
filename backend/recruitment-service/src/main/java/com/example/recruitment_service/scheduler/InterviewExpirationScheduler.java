package com.example.recruitment_service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.recruitment_service.service.InterviewScheduleService;

@Component
public class InterviewExpirationScheduler {
    private static final Logger log = LoggerFactory.getLogger(InterviewExpirationScheduler.class);

    private final InterviewScheduleService interviewScheduleService;

    public InterviewExpirationScheduler(InterviewScheduleService interviewScheduleService) {
        this.interviewScheduleService = interviewScheduleService;
    }

    @Scheduled(cron = "${app.interview.expiration-cron:0 * * * * *}")
    public void runExpirationSweep() {
        var result = interviewScheduleService.expireOverdueInterviewInvitations();
        if (result.expiredSlotsCount() > 0 || result.expiredInvitationsCount() > 0 || result.autoRejectedCount() > 0) {
            log.info(
                    "Interview expiration sweep completed: expiredSlots={}, expiredInvitations={}, autoRejectedApplications={}",
                    result.expiredSlotsCount(),
                    result.expiredInvitationsCount(),
                    result.autoRejectedCount());
        }
    }
}
