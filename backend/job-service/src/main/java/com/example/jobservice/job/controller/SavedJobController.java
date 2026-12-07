package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.job.dto.SavedJobResponse;
import com.example.jobservice.job.service.SavedJobService;
import com.example.jobservice.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/candidate/saved-jobs")
@Tag(name = "Việc làm đã lưu", description = "API lưu và bỏ lưu tin tuyển dụng cho ứng viên")
public class SavedJobController {

    public record SaveJobRequest(@NotNull(message = "jobId không được để trống") UUID jobId) {}

    private final SavedJobService savedJobService;

    public SavedJobController(SavedJobService savedJobService) {
        this.savedJobService = savedJobService;
    }

    @GetMapping
    @PreAuthorize("hasRole('CANDIDATE')")
    @Operation(summary = "Lấy danh sách việc làm đã lưu")
    public ResponseEntity<ApiResponse<List<SavedJobResponse>>> getSavedJobs(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách việc làm đã lưu thành công",
                savedJobService.getSavedJobs(principal.getId())));
    }

    @PostMapping
    @PreAuthorize("hasRole('CANDIDATE')")
    @Operation(summary = "Lưu việc làm vào danh sách quan tâm")
    public ResponseEntity<ApiResponse<SavedJobService.ToggleSaveJobResponse>> saveJob(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SaveJobRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu việc làm vào danh sách quan tâm",
                savedJobService.saveJob(principal.getId(), request.jobId())));
    }

    @DeleteMapping("/{jobId}")
    @PreAuthorize("hasRole('CANDIDATE')")
    @Operation(summary = "Bỏ lưu việc làm khỏi danh sách quan tâm")
    public ResponseEntity<ApiResponse<SavedJobService.ToggleSaveJobResponse>> unsaveJob(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("jobId") UUID jobId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã bỏ lưu việc làm khỏi danh sách quan tâm",
                savedJobService.unsaveJob(principal.getId(), jobId)));
    }
}
