package com.example.assessmentservice.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssessmentMetricsTest {

    @Test
    void recordsCounterAndTimerForAllOperationTypesOnSuccess() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AssessmentMetrics metrics = new AssessmentMetrics(registry);

        metrics.recordVoid(AssessmentMetrics.OperationType.SKILL_RECOMPUTE, () -> {});
        metrics.recordVoid(AssessmentMetrics.OperationType.SELF_ASSESSMENT, () -> {});
        String result = metrics.record(AssessmentMetrics.OperationType.MENTOR_EVALUATION, () -> "submitted");

        assertThat(result).isEqualTo("submitted");

        for (AssessmentMetrics.OperationType type : AssessmentMetrics.OperationType.values()) {
            Counter counter = registry.find(AssessmentMetrics.METRIC_OPERATIONS_TOTAL)
                    .tag("type", type.tagValue())
                    .tag("result", "success")
                    .counter();
            assertThat(counter).isNotNull();
            assertThat(counter.count()).isEqualTo(1.0);

            Timer timer = registry.find(AssessmentMetrics.METRIC_OPERATION_DURATION)
                    .tag("type", type.tagValue())
                    .tag("result", "success")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(1L);
        }
    }

    @Test
    void recordsFailureTagAndRethrowsException() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AssessmentMetrics metrics = new AssessmentMetrics(registry);

        assertThatThrownBy(() -> metrics.recordVoid(AssessmentMetrics.OperationType.SELF_ASSESSMENT, () -> {
            throw new IllegalArgumentException("invalid score");
        }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid score");

        Counter counter = registry.find(AssessmentMetrics.METRIC_OPERATIONS_TOTAL)
                .tag("type", "self_assessment")
                .tag("result", "failure")
                .counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);

        Timer timer = registry.find(AssessmentMetrics.METRIC_OPERATION_DURATION)
                .tag("type", "self_assessment")
                .tag("result", "failure")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1L);
    }
}
