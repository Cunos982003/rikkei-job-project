package com.example.jobservice.job;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.job.metrics.JobLatencyMetrics;
import com.example.jobservice.job.search.JobSearchService;
import com.example.jobservice.security.UserPrincipal;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class JobQueryController {

    private final JobSearchService jobSearchService;
    private JobLatencyMetrics jobLatencyMetrics;

    public JobQueryController(JobSearchService jobSearchService) {
        this.jobSearchService = jobSearchService;
    }

    @Autowired(required = false)
    public void setJobLatencyMetrics(JobLatencyMetrics jobLatencyMetrics) {
        this.jobLatencyMetrics = jobLatencyMetrics;
    }

    @Operation(summary = "Lấy danh sách tin tuyển dụng (JD)")
    @GetMapping({ "/jobs", "/api/v1/jobs" })
    public ResponseEntity<ApiResponse<PageResult<Map<String, Object>>>> listJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String position,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String skillIds,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "newest") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        Timer.Sample sample = jobLatencyMetrics != null ? jobLatencyMetrics.start() : null;
        String metricResult = JobLatencyMetrics.RESULT_ERROR;
        String normalizedSort = JobLatencyMetrics.normalizeSort(sort);
        boolean hasFilter = JobLatencyMetrics.hasAnyFilter(q, keyword, position, level, type, jobType, city, location, skillIds, status);
        try {
            PageResult<Map<String, Object>> result = jobSearchService.searchJobs(
                    q, keyword, position, level, type, jobType, city, location, skillIds, status, sort, page, size, principal);
            metricResult = JobLatencyMetrics.RESULT_SUCCESS;
            return ResponseEntity.ok(ApiResponse.success("Lấy danh sách việc làm thành công", result));
        } catch (Throwable ex) {
            metricResult = jobLatencyMetrics != null ? jobLatencyMetrics.classifyResult(ex) : JobLatencyMetrics.RESULT_ERROR;
            throw ex;
        } finally {
            if (jobLatencyMetrics != null) {
                jobLatencyMetrics.stop(sample, JobLatencyMetrics.API_SEARCH, metricResult,
                        "sort", normalizedSort,
                        "has_filter", String.valueOf(hasFilter));
            }
        }
    }
}
