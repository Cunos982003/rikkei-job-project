package com.example.recruitment_service.scheduler;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.example.recruitment_service.service.InterviewScheduleService;

class InterviewExpirationSchedulerTest {

    @Test
    void scheduledJobDelegatesToInterviewScheduleService() {
        InterviewScheduleService service = mock(InterviewScheduleService.class);
        when(service.expireOverdueInterviewInvitations())
                .thenReturn(new InterviewScheduleService.ExpirationRunResult(3, 1, 0));

        InterviewExpirationScheduler scheduler = new InterviewExpirationScheduler(service);
        scheduler.runExpirationSweep();

        verify(service).expireOverdueInterviewInvitations();
    }
}
