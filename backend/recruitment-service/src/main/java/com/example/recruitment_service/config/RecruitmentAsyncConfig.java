package com.example.recruitment_service.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bounded executor for asynchronous email and in-app notification dispatch
 * after DB transactions commit, preventing slow SMTP/HTTP side effects from
 * blocking user-facing HTTP requests.
 */
@Configuration
public class RecruitmentAsyncConfig {

    @Bean(name = "recruitmentAsyncExecutor")
    public Executor recruitmentAsyncExecutor(
            @Value("${app.async.enabled:true}") boolean asyncEnabled) {
        if (!asyncEnabled) {
            return Runnable::run;
        }
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(12);
        executor.setQueueCapacity(300);
        executor.setThreadNamePrefix("recruit-async-");
        executor.setTaskDecorator(AsyncContextSupport::wrap);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        executor.initialize();
        return executor;
    }
}
