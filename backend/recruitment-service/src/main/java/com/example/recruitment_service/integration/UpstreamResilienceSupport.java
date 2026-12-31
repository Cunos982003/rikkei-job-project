package com.example.recruitment_service.integration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.example.common.logging.TracingClientHttpRequestInterceptor;
import com.example.recruitment_service.exception.ApiException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;

/**
 * Shared Resilience4j Circuit Breaker, Retry, and HTTP timeout support for upstream service clients.
 */
@Component
public class UpstreamResilienceSupport {

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;

    @Autowired
    public UpstreamResilienceSupport(
            @Value("${app.resilience.sliding-window-size:10}") int slidingWindowSize,
            @Value("${app.resilience.minimum-number-of-calls:5}") int minimumNumberOfCalls,
            @Value("${app.resilience.failure-rate-threshold:50}") float failureRateThreshold,
            @Value("${app.resilience.wait-duration-in-open-state-seconds:15}") long waitOpenSeconds,
            @Value("${app.resilience.retry-max-attempts:2}") int retryMaxAttempts,
            @Value("${app.resilience.retry-wait-millis:200}") long retryWaitMillis) {
        this(
                buildCircuitBreakerConfig(
                        slidingWindowSize,
                        minimumNumberOfCalls,
                        failureRateThreshold,
                        Duration.ofSeconds(waitOpenSeconds)),
                buildRetryConfig(retryMaxAttempts, Duration.ofMillis(retryWaitMillis)));
    }

    public UpstreamResilienceSupport() {
        this(10, 5, 50.0f, 15L, 2, 10L);
    }

    public static UpstreamResilienceSupport withoutRetry() {
        return forTesting(10, 5, 50.0f, 15L, 1, 0L);
    }

    static UpstreamResilienceSupport forTesting(
            int slidingWindowSize,
            int minimumNumberOfCalls,
            float failureRateThreshold,
            long waitOpenSeconds,
            int retryMaxAttempts,
            long retryWaitMillis) {
        return new UpstreamResilienceSupport(
                slidingWindowSize,
                minimumNumberOfCalls,
                failureRateThreshold,
                waitOpenSeconds,
                retryMaxAttempts,
                retryWaitMillis);
    }

    UpstreamResilienceSupport(CircuitBreakerConfig cbConfig, RetryConfig retryConfig) {
        this.circuitBreakerRegistry = CircuitBreakerRegistry.of(cbConfig);
        this.retryRegistry = RetryRegistry.of(retryConfig);
    }

    private static final HttpClient SHARED_HTTP_CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public static RestClient.Builder defaultRestClientBuilder(int connectTimeoutMs, int readTimeoutMs) {
        HttpClient client = connectTimeoutMs == 3000
                ? SHARED_HTTP_CLIENT
                : HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(client);
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor());
    }

    public static RestClient.Builder defaultRestClientBuilder() {
        return defaultRestClientBuilder(3000, 5000);
    }

    /**
     * Executes an upstream call wrapped with CircuitBreaker and Retry.
     * 4xx ApiExceptions pass through unmodified and do not trip the circuit breaker.
     * Transient transport/5xx errors or open circuits translate into the supplied fallback ApiException.
     */
    public <T> T execute(String clientName, Supplier<T> action, Supplier<ApiException> fallbackSupplier) {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(clientName);
        Retry retry = retryRegistry.retry(clientName);
        try {
            return cb.executeSupplier(() -> retry.executeSupplier(action));
        } catch (ApiException ex) {
            if (ex.getStatus().is4xxClientError()) {
                throw ex;
            }
            throw fallbackSupplier.get();
        } catch (CallNotPermittedException | RestClientException ex) {
            throw fallbackSupplier.get();
        }
    }

    private static CircuitBreakerConfig buildCircuitBreakerConfig(
            int slidingWindowSize,
            int minimumNumberOfCalls,
            float failureRateThreshold,
            Duration waitDurationInOpenState) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(slidingWindowSize)
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(waitDurationInOpenState)
                .permittedNumberOfCallsInHalfOpenState(3)
                .ignoreException(UpstreamResilienceSupport::isClientError)
                .build();
    }

    private static RetryConfig buildRetryConfig(int maxAttempts, Duration waitDuration) {
        return RetryConfig.custom()
                .maxAttempts(Math.max(1, maxAttempts))
                .waitDuration(waitDuration)
                .retryOnException(ex -> !isClientError(ex)
                        && !(ex instanceof CallNotPermittedException)
                        && (ex instanceof RestClientException || ex instanceof ApiException))
                .build();
    }

    private static boolean isClientError(Throwable ex) {
        return ex instanceof ApiException apiEx && apiEx.getStatus().is4xxClientError();
    }
}
