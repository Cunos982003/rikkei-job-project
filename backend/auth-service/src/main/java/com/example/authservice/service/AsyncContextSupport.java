package com.example.authservice.service;

import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import java.util.Map;
import org.slf4j.MDC;

/**
 * Captures the calling thread's SLF4J MDC and OpenTelemetry Context so async
 * tasks (e.g. email dispatch, after-commit audit publish) preserve traceId,
 * userId, and span context across thread boundaries.
 */
public final class AsyncContextSupport {

    private AsyncContextSupport() {
    }

    public static Runnable wrap(Runnable task) {
        Map<String, String> capturedMdc = MDC.getCopyOfContextMap();
        Context capturedOtel = Context.current();
        return () -> {
            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            try (Scope ignored = capturedOtel.makeCurrent()) {
                if (capturedMdc != null) {
                    MDC.setContextMap(capturedMdc);
                } else {
                    MDC.clear();
                }
                task.run();
            } finally {
                if (previousMdc != null) {
                    MDC.setContextMap(previousMdc);
                } else {
                    MDC.clear();
                }
            }
        };
    }
}
