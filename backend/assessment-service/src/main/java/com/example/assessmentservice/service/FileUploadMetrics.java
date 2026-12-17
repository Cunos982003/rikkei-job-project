package com.example.assessmentservice.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Micrometer metrics cho luồng upload file của assessment-service:
 * - {@code file_upload_seconds} (histogram bật sẵn để truy vấn p95 trên Prometheus)
 * - {@code file_upload_errors_total{reason=size_exceeded|invalid_format|minio_error}}
 */
@Component
public class FileUploadMetrics {

    public static final String REASON_SIZE_EXCEEDED = "size_exceeded";
    public static final String REASON_INVALID_FORMAT = "invalid_format";
    public static final String REASON_MINIO_ERROR = "minio_error";

    private final MeterRegistry meterRegistry;
    private final Timer uploadTimer;

    @Autowired
    public FileUploadMetrics(@Autowired(required = false) MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.uploadTimer = meterRegistry != null
                ? Timer.builder("file_upload_seconds")
                        .description("Thời gian xử lý upload file")
                        .publishPercentileHistogram(true)
                        .register(meterRegistry)
                : null;
    }

    public Timer.Sample startTimer() {
        return meterRegistry != null ? Timer.start(meterRegistry) : null;
    }

    public void stopTimer(Timer.Sample sample) {
        if (sample != null && uploadTimer != null) {
            sample.stop(uploadTimer);
        }
    }

    public void incrementError(String reason) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("file_upload_errors_total")
                .description("Tổng số lỗi upload file theo nguyên nhân")
                .tag("reason", reason)
                .register(meterRegistry)
                .increment();
    }
}
