package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class InternalJobAdminStatsController {

    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final String internalServiceToken;

    public InternalJobAdminStatsController(
            CompanyRepository companyRepository,
            JobRepository jobRepository,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.companyRepository = companyRepository;
        this.jobRepository = jobRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Operation(summary = "Lấy Quản trị viên thống kê (nội bộ)")
    @GetMapping("/api/v1/jobs/internal/admin-stats")
    public ResponseEntity<ApiResponse<InternalJobAdminStatsResponse>> getAdminStats(
            @RequestParam(defaultValue = "48") int stalePendingHours,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAdmin = auth != null
                && auth.getPrincipal() instanceof UserPrincipal principal
                && "ADMIN".equalsIgnoreCase(principal.getRole());
        boolean validToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
        if (!isAdmin && !validToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", null));
        }

        int safeHours = Math.max(1, stalePendingHours);
        Map<CompanyStatus, Long> companyCounts = new EnumMap<>(CompanyStatus.class);
        for (CompanyStatus status : CompanyStatus.values()) {
            companyCounts.put(status, 0L);
        }
        long companiesTotal = 0L;
        for (Object[] row : companyRepository.countCompaniesGroupByStatus()) {
            if (row[0] instanceof CompanyStatus status && row[1] instanceof Number count) {
                long value = count.longValue();
                companyCounts.put(status, value);
                companiesTotal += value;
            }
        }

        Map<JobStatus, Long> jobCounts = new EnumMap<>(JobStatus.class);
        for (JobStatus status : JobStatus.values()) {
            jobCounts.put(status, 0L);
        }
        long jobsTotal = 0L;
        for (Object[] row : jobRepository.countJobsGroupByStatus()) {
            if (row[0] instanceof JobStatus status && row[1] instanceof Number count) {
                long value = count.longValue();
                jobCounts.put(status, value);
                jobsTotal += value;
            }
        }

        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusHours(safeHours);
        long stalePendingJobs = jobRepository.countStalePendingJobs(cutoff);

        InternalJobAdminStatsResponse stats = new InternalJobAdminStatsResponse(
                companiesTotal,
                companyCounts.getOrDefault(CompanyStatus.ACTIVE, 0L),
                companyCounts.getOrDefault(CompanyStatus.LOCKED, 0L),
                jobsTotal,
                jobCounts.getOrDefault(JobStatus.DRAFT, 0L),
                jobCounts.getOrDefault(JobStatus.PENDING, 0L),
                jobCounts.getOrDefault(JobStatus.APPROVED, 0L),
                jobCounts.getOrDefault(JobStatus.REJECTED, 0L),
                jobCounts.getOrDefault(JobStatus.CLOSED, 0L),
                jobCounts.getOrDefault(JobStatus.EXPIRED, 0L),
                stalePendingJobs,
                safeHours);

        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê doanh nghiệp & tin tuyển dụng thành công", stats));
    }

    public record InternalJobAdminStatsResponse(
            long companiesTotal,
            long companiesActive,
            long companiesLocked,
            long jobsTotal,
            long jobsDraft,
            long jobsPending,
            long jobsApproved,
            long jobsRejected,
            long jobsClosed,
            long jobsExpired,
            long stalePendingJobs,
            int stalePendingHours) {
    }
}
