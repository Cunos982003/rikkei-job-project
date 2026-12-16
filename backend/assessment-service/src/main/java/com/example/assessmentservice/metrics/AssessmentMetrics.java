package com.example.assessmentservice.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
public class AssessmentMetrics {

    public static final String METRIC_OPERATIONS_TOTAL = "assessment_operations_total";
    public static final String METRIC_OPERATION_DURATION = "assessment_operation_duration";

    public enum OperationType {
        SKILL_RECOMPUTE("skill_recompute"),
        SELF_ASSESSMENT("self_assessment"),
        MENTOR_EVALUATION("mentor_evaluation");

        private final String tagValue;

        OperationType(String tagValue) {
            this.tagValue = tagValue;
        }

        public String tagValue() {
            return tagValue;
        }
    }

    private final MeterRegistry registry;

    @Autowired
    public AssessmentMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider != null ? registryProvider.getIfAvailable() : null);
    }

    public AssessmentMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordVoid(OperationType type, Runnable action) {
        record(type, () -> {
            action.run();
            return null;
        });
    }

    public <T> T record(OperationType type, Supplier<T> action) {
        if (registry == null) {
            return action.get();
        }
        Timer.Sample sample = Timer.start(registry);
        String result = "success";
        try {
            return action.get();
        } catch (RuntimeException | Error ex) {
            result = "failure";
            throw ex;
        } finally {
            String typeTag = type != null ? type.tagValue() : "unknown";
            Counter.builder(METRIC_OPERATIONS_TOTAL)
                    .description("Total number of competency scoring, self-assessment, and mentor evaluation operations")
                    .tag("type", typeTag)
                    .tag("result", result)
                    .register(registry)
                    .increment();

            sample.stop(Timer.builder(METRIC_OPERATION_DURATION)
                    .description("Duration of competency scoring, self-assessment, and mentor evaluation operations")
                    .tag("type", typeTag)
                    .tag("result", result)
                    .publishPercentileHistogram(true)
                    .register(registry));
        }
    }
}
