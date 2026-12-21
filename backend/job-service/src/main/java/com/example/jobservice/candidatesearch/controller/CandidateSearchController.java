package com.example.jobservice.candidatesearch.controller;

import com.example.jobservice.candidatesearch.CandidateSearchService;
import com.example.jobservice.candidatesearch.dto.CandidateSearchItem;
import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class CandidateSearchController {
    private final CandidateSearchService service;

    public CandidateSearchController(CandidateSearchService service) {
        this.service = service;
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/api/v1/jobs/{jobId}/candidates")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<PageResult<CandidateSearchItem>>> candidates(
            @PathVariable UUID jobId,
            @RequestParam(required = false) BigDecimal minScore,
            @RequestParam(required = false) String skills,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        long start = System.currentTimeMillis();
        List<String> codes = skills == null || skills.isBlank() ? List.of()
                : Arrays.stream(skills.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        PageResult<CandidateSearchItem> result = service.search(jobId, principal, minScore, codes, keyword, page, size);
        long elapsed = System.currentTimeMillis() - start;
        return ResponseEntity.ok()
                .header("X-Response-Time", elapsed + "ms")
                .body(ApiResponse.success("Tìm ứng viên theo JD thành công", result));
    }
}
