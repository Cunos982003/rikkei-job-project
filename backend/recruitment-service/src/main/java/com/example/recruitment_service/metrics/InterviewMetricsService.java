package com.example.recruitment_service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

/**
 * REC-02: Metrics theo dõi vòng phỏng vấn, đặt lịch phỏng vấn và tạo phòng Rikkei Meet (UT-06).
 */
@Service
public class InterviewMetricsService {

    public static final String METRIC_INTERVIEW_ROUND_CREATED = "interview_round_created_total";
    public static final String METRIC_INTERVIEW_SCHEDULE = "interview_schedule_total";
    public static final String METRIC_MEET_ROOM_CREATE = "meet_room_create_total";
    public static final String METRIC_MEET_ROOM_CREATE_DURATION = "meet_room_create_duration";

    public static final String RESULT_SUCCESS = "success";
    public static final String RESULT_FAILURE = "failure";

    private final MeterRegistry meterRegistry;
    private final Counter roundCreatedCounter;
    private final Counter scheduleSuccessCounter;
    private final Counter scheduleFailureCounter;
    private final Counter meetRoomCreateSuccessCounter;
    private final Counter meetRoomCreateFailureCounter;
    private final Timer meetRoomCreateSuccessTimer;
    private final Timer meetRoomCreateFailureTimer;

    public InterviewMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;

        this.roundCreatedCounter = Counter.builder(METRIC_INTERVIEW_ROUND_CREATED)
                .description("Total interview rounds created")
                .register(meterRegistry);

        this.scheduleSuccessCounter = Counter.builder(METRIC_INTERVIEW_SCHEDULE)
                .description("Total interview schedule attempts by result")
                .tag("result", RESULT_SUCCESS)
                .register(meterRegistry);

        this.scheduleFailureCounter = Counter.builder(METRIC_INTERVIEW_SCHEDULE)
                .description("Total interview schedule attempts by result")
                .tag("result", RESULT_FAILURE)
                .register(meterRegistry);

        this.meetRoomCreateSuccessCounter = Counter.builder(METRIC_MEET_ROOM_CREATE)
                .description("Total Rikkei Meet room creation attempts by result")
                .tag("result", RESULT_SUCCESS)
                .register(meterRegistry);

        this.meetRoomCreateFailureCounter = Counter.builder(METRIC_MEET_ROOM_CREATE)
                .description("Total Rikkei Meet room creation attempts by result")
                .tag("result", RESULT_FAILURE)
                .register(meterRegistry);

        this.meetRoomCreateSuccessTimer = Timer.builder(METRIC_MEET_ROOM_CREATE_DURATION)
                .description("Duration of Rikkei Meet room creation")
                .tag("result", RESULT_SUCCESS)
                .register(meterRegistry);

        this.meetRoomCreateFailureTimer = Timer.builder(METRIC_MEET_ROOM_CREATE_DURATION)
                .description("Duration of Rikkei Meet room creation")
                .tag("result", RESULT_FAILURE)
                .register(meterRegistry);
    }

    public void recordRoundCreated() {
        roundCreatedCounter.increment();
    }

    public void recordScheduleSuccess() {
        scheduleSuccessCounter.increment();
    }

    public void recordScheduleFailure() {
        scheduleFailureCounter.increment();
    }

    public Timer.Sample startMeetRoomTimer() {
        return Timer.start(meterRegistry);
    }

    public void recordMeetRoomCreateSuccess(Timer.Sample sample) {
        meetRoomCreateSuccessCounter.increment();
        if (sample != null) {
            sample.stop(meetRoomCreateSuccessTimer);
        }
    }

    public void recordMeetRoomCreateFailure(Timer.Sample sample) {
        meetRoomCreateFailureCounter.increment();
        if (sample != null) {
            sample.stop(meetRoomCreateFailureTimer);
        }
    }

    public double getScheduleSuccessRate() {
        double success = scheduleSuccessCounter.count();
        double total = success + scheduleFailureCounter.count();
        return total > 0.0 ? success / total : 0.0;
    }
}
