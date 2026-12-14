package com.example.profileservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableAsync
public class ProfileServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProfileServiceApplication.class, args);
    }

    @org.springframework.context.annotation.Bean
    public org.springframework.core.task.TaskDecorator tracingTaskDecorator() {
        return runnable -> {
            io.opentelemetry.context.Context otelContext = io.opentelemetry.context.Context.current();
            java.util.Map<String, String> mdcContext = org.slf4j.MDC.getCopyOfContextMap();
            return otelContext.wrap(() -> {
                java.util.Map<String, String> previous = org.slf4j.MDC.getCopyOfContextMap();
                if (mdcContext != null) {
                    org.slf4j.MDC.setContextMap(mdcContext);
                } else {
                    org.slf4j.MDC.clear();
                }
                try {
                    runnable.run();
                } finally {
                    if (previous != null) {
                        org.slf4j.MDC.setContextMap(previous);
                    } else {
                        org.slf4j.MDC.clear();
                    }
                }
            });
        };
    }

}
