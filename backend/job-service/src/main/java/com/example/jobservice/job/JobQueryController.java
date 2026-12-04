package com.example.jobservice.job;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.job.search.JobSearchService;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class JobQueryController {

    private final JobSearchService jobSearchService;

    public JobQueryController(JobSearchService jobSearchService) {
        this.jobSearchService = jobSearchService;
    }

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
            @RequestParam(defaultValue = "50") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        PageResult<Map<String, Object>> result = jobSearchService.searchJobs(
                q, keyword, position, level, type, jobType, city, location, skillIds, status, sort, page, size, principal);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách việc làm thành công", result));
    }
}
