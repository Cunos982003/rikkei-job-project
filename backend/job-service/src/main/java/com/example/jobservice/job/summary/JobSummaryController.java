package com.example.jobservice.job.summary;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class JobSummaryController {
    private final JobSummaryService service;

    public JobSummaryController(JobSummaryService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/companies/me/jobs/summary")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<List<JobSummaryResponse>>> summaries(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê JD thành công", service.summaries(principal)));
    }
}

