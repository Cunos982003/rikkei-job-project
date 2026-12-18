package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobType;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class InternalInternshipDemandController {

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;
    private final String internalServiceToken;

    public InternalInternshipDemandController(
            JobRepository jobRepository,
            CompanyRepository companyRepository,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jobRepository = jobRepository;
        this.companyRepository = companyRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Operation(summary = "Lấy approved thực tập IOC nhu cầu thực tập (nội bộ)")
    @GetMapping({"/api/v1/jobs/internal/internship-demands", "/jobs/internal/internship-demands"})
    public ResponseEntity<ApiResponse<List<InternshipDemandItem>>> getApprovedInternshipDemands(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isStaffOrAdmin = auth != null
                && auth.getPrincipal() instanceof UserPrincipal principal
                && ("STAFF".equalsIgnoreCase(principal.getRole()) || "ADMIN".equalsIgnoreCase(principal.getRole()));
        boolean validToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
        if (!isStaffOrAdmin && !validToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", null));
        }

        List<Job> jobs = jobRepository.findByTypeAndStatusOrderByCreatedAtDesc(JobType.INTERNSHIP, JobStatus.APPROVED)
                .stream()
                .filter(j -> j.getVisibility() != JobVisibility.PRIVATE)
                .toList();
        Set<UUID> companyIds = new HashSet<>();
        for (Job job : jobs) {
            if (job.getCompanyId() != null) {
                companyIds.add(job.getCompanyId());
            }
        }
        Map<UUID, String> companyNames = new HashMap<>();
        if (!companyIds.isEmpty()) {
            for (Company c : companyRepository.findAllById(companyIds)) {
                companyNames.put(c.getId(), c.getName());
            }
        }

        List<InternshipDemandItem> items = jobs.stream()
                .map(j -> new InternshipDemandItem(
                        j.getId(),
                        j.getTitle(),
                        j.getCompanyId(),
                        companyNames.getOrDefault(j.getCompanyId(), "Doanh nghiệp"),
                        j.getPreferredBatch(),
                        j.getDurationWeeks(),
                        j.getQuantity(),
                        j.getDeadline()))
                .toList();

        return ResponseEntity.ok(ApiResponse.success("OK", items));
    }

    public record InternshipDemandItem(
            UUID jobId,
            String title,
            UUID companyId,
            String companyName,
            String preferredBatch,
            Integer durationWeeks,
            Integer quantity,
            LocalDate deadline) {
    }
}
