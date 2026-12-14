package com.example.jobservice.job.metrics;

import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Micrometer latency timers for job search and DN-06 match-me endpoints.
 */
@Component
public class JobLatencyMetrics {

    public static final String API_SEARCH = "job_search_duration_seconds";
    public static final String API_MATCH_ME = "job_match_me_duration_seconds";

    public static final String RESULT_SUCCESS = "success";
    public static final String RESULT_CLIENT_ERROR = "client_error";
    public static final String RESULT_ERROR = "error";

    private static final Logger log = LoggerFactory.getLogger(JobLatencyMetrics.class);
    private static final Duration MIN_EXPECTED = Duration.ofMillis(5);
    private static final Duration MAX_EXPECTED = Duration.ofSeconds(10);

    private final MeterRegistry registry;

    @Autowired
    public JobLatencyMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider != null ? registryProvider.getIfAvailable() : null);
    }

    public JobLatencyMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public Timer.Sample start() {
        if (registry == null) {
            return null;
        }
        try {
            return Timer.start(registry);
        } catch (Exception ex) {
            log.warn("Không thể khởi tạo Timer.Sample: {}", ex.getMessage());
            return null;
        }
    }

    public void stop(Timer.Sample sample, String api, String result, String... extraTags) {
        if (sample == null || registry == null || api == null) {
            return;
        }
        try {
            String normalizedResult = normalizeResult(result);
            if (API_SEARCH.equals(api)) {
                String sort = normalizeSort(extractTag(extraTags, "sort"));
                String hasFilter = normalizeBoolean(extractTag(extraTags, "has_filter"));
                Timer timer = Timer.builder(API_SEARCH)
                        .description("Độ trễ API tìm kiếm việc làm")
                        .tag("result", normalizedResult)
                        .tag("sort", sort)
                        .tag("has_filter", hasFilter)
                        .publishPercentiles(0.5, 0.95, 0.99)
                        .publishPercentileHistogram()
                        .minimumExpectedValue(MIN_EXPECTED)
                        .maximumExpectedValue(MAX_EXPECTED)
                        .register(registry);
                sample.stop(timer);
            } else if (API_MATCH_ME.equals(api)) {
                String source = normalizeSource(extractTag(extraTags, "source"));
                Timer timer = Timer.builder(API_MATCH_ME)
                        .description("Độ trễ API tính điểm khớp DN-06")
                        .tag("result", normalizedResult)
                        .tag("source", source)
                        .publishPercentiles(0.5, 0.95, 0.99)
                        .publishPercentileHistogram()
                        .minimumExpectedValue(MIN_EXPECTED)
                        .maximumExpectedValue(MAX_EXPECTED)
                        .register(registry);
                sample.stop(timer);
            } else {
                log.warn("Tên API metric không hợp lệ: {}", api);
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận latency metric cho {}: {}", api, ex.getMessage());
        }
    }

    public String classifyResult(Throwable error) {
        if (error == null) {
            return RESULT_SUCCESS;
        }
        if (error instanceof ResourceNotFoundException
                || error instanceof ConflictException
                || error instanceof BadRequestException
                || error instanceof ForbiddenException
                || error instanceof AccessDeniedException) {
            return RESULT_CLIENT_ERROR;
        }
        return RESULT_ERROR;
    }

    public static boolean hasAnyFilter(String... values) {
        if (values == null) {
            return false;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return true;
            }
        }
        return false;
    }

    public static String normalizeSort(String sort) {
        return "match".equalsIgnoreCase(sort) ? "match" : "newest";
    }

    private static String normalizeResult(String result) {
        if (RESULT_SUCCESS.equals(result) || RESULT_CLIENT_ERROR.equals(result) || RESULT_ERROR.equals(result)) {
            return result;
        }
        return RESULT_ERROR;
    }

    private static String normalizeBoolean(String value) {
        return "true".equalsIgnoreCase(value) ? "true" : "false";
    }

    private static String normalizeSource(String source) {
        if ("cache".equals(source) || "computed".equals(source)) {
            return source;
        }
        return "unknown";
    }

    private static String extractTag(String[] extraTags, String key) {
        if (extraTags == null) {
            return null;
        }
        for (int i = 0; i + 1 < extraTags.length; i += 2) {
            if (key.equals(extraTags[i])) {
                return extraTags[i + 1];
            }
        }
        return null;
    }
}

