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
public class InterviewReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(InterviewReminderScheduler.class);

    private final InterviewScheduleService interviewScheduleService;
    private SchedulerMetrics schedulerMetrics;

    @Value("${app.interview.reminder-cron:0 */15 * * * *}")
    private String reminderCron = "0 */15 * * * *";

    public InterviewReminderScheduler(InterviewScheduleService interviewScheduleService) {
        this.interviewScheduleService = interviewScheduleService;
    }

    @Autowired(required = false)
    public void setSchedulerMetrics(SchedulerMetrics schedulerMetrics) {
        this.schedulerMetrics = schedulerMetrics;
    }

    @Scheduled(cron = "${app.interview.reminder-cron:0 */15 * * * *}")
    public void runReminders() {
        if (schedulerMetrics != null) {
            schedulerMetrics.runGuarded(SchedulerMetrics.SchedulerName.INTERVIEW_REMINDER, reminderCron, this::executeReminders);
        } else {
            executeReminders();
        }
    }

    private int executeReminders() {
        var result = interviewScheduleService.sendDueReminders();
        if (result.sent24hCount() > 0 || result.sent1hCount() > 0) {
            log.info("Interview reminder job completed: sent24h={}, sent1h={}",
                    result.sent24hCount(), result.sent1hCount());
        }
        return result.sent24hCount() + result.sent1hCount();
    }
}
