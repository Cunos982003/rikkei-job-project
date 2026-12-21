package com.example.jobservice.match.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.job.metrics.JobLatencyMetrics;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.MatchResultResponse;
import com.example.jobservice.match.service.MatchService;
import com.example.jobservice.security.UserPrincipal;
import io.micrometer.core.instrument.Timer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Độ khớp kỹ năng ứng viên với JD", description = "API tính toán điểm khớp ứng viên với JD theo kỹ năng (DN-06)")
@RestController
@RequestMapping({"/api/v1/jobs", "/jobs"})
public class MatchController {

    private final MatchService matchService;
    private final MatchScoreRepository matchScoreRepository;
    private static final UserPrincipal INTERNAL_SERVICE_PRINCIPAL = UserPrincipal.of(
            null, "internal-service@rikkeijobs.internal", "Internal Service", "ROLE_INTERNAL_SERVICE", null);

    private final String internalServiceKey;
    private final String internalServiceToken;
    private JobLatencyMetrics jobLatencyMetrics;

    @Autowired(required = false)
    public void setJobLatencyMetrics(JobLatencyMetrics jobLatencyMetrics) {
        this.jobLatencyMetrics = jobLatencyMetrics;
    }

    public MatchController(
            MatchService matchService,
            MatchScoreRepository matchScoreRepository,
            @Value("${app.internal.service-key:${LMS_SERVICE_KEY:}}") String internalServiceKey,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.matchService = matchService;
        this.matchScoreRepository = matchScoreRepository;
        this.internalServiceKey = internalServiceKey != null ? internalServiceKey.trim() : "";
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Operation(summary = "Xem điểm khớp của ứng viên với tin tuyển dụng (Internal)",
            description = "Dùng cho các microservice nội bộ (ai-career-service) lấy điểm khớp chuẩn từ MatchService")
    @GetMapping("/internal/{id}/match/{userId}")
    public ResponseEntity<ApiResponse<MatchResultResponse>> matchCandidateInternal(
            @PathVariable("id") UUID id,
            @PathVariable("userId") UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken,
            @RequestHeader(value = "X-Service-Key", required = false) String serviceKey) {
        boolean validToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
        boolean validKey = !internalServiceKey.isBlank()
                && serviceKey != null
                && MessageDigest.isEqual(
                        internalServiceKey.getBytes(StandardCharsets.UTF_8),
                        serviceKey.trim().getBytes(StandardCharsets.UTF_8));
        if (!validToken && !validKey) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", null));
        }
        MatchResultResponse response = matchService.computeMatch(id, userId, INTERNAL_SERVICE_PRINCIPAL);
        return ResponseEntity.ok(ApiResponse.success("Lấy điểm khớp kỹ năng thành công", response));
    }

    @Operation(summary = "Xem điểm khớp của chính mình với tin tuyển dụng (CANDIDATE)",
            description = "Ứng viên xem điểm khớp kỹ năng của chính mình với một tin tuyển dụng đã phê duyệt")
    @PreAuthorize("hasRole('CANDIDATE')")
    @GetMapping("/{id}/match/me")
    public ResponseEntity<ApiResponse<MatchResultResponse>> matchMe(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        Timer.Sample sample = jobLatencyMetrics != null ? jobLatencyMetrics.start() : null;
        String metricResult = JobLatencyMetrics.RESULT_ERROR;
        String source = "unknown";
        try {
            MatchResultResponse response = matchService.computeMatch(id, principal.getId(), principal);
            metricResult = JobLatencyMetrics.RESULT_SUCCESS;
            source = MatchService.consumeLastComputeSource();
            return ResponseEntity.ok(ApiResponse.success("Lấy điểm khớp kỹ năng thành công", response));
        } catch (Throwable ex) {
            metricResult = jobLatencyMetrics != null ? jobLatencyMetrics.classifyResult(ex) : JobLatencyMetrics.RESULT_ERROR;
            throw ex;
        } finally {
            MatchService.clearLastComputeSource();
            if (jobLatencyMetrics != null) {
                jobLatencyMetrics.stop(sample, JobLatencyMetrics.API_MATCH_ME, metricResult,
                        "source", source);
            }
        }
    }

    @Operation(summary = "Xem điểm khớp của ứng viên với tin tuyển dụng (HR/STAFF/ADMIN)",
            description = "Nhà tuyển dụng hoặc cán bộ xem điểm khớp kỹ năng của ứng viên cụ thể với tin tuyển dụng")
    @PreAuthorize("hasAnyRole('HR','STAFF','ADMIN')")
    @GetMapping("/{id}/match/{userId}")
    public ResponseEntity<ApiResponse<MatchResultResponse>> matchCandidate(
            @PathVariable("id") UUID id,
            @PathVariable("userId") UUID userId,
            @AuthenticationPrincipal UserPrincipal principal) {
        MatchResultResponse response = matchService.computeMatch(id, userId, principal);
        return ResponseEntity.ok(ApiResponse.success("Lấy điểm khớp kỹ năng ứng viên thành công", response));
    }

    @Operation(summary = "Đánh dấu stale cache match_scores của một ứng viên (Internal)",
            description = "Gọi từ profile-service khi chỉ số kỹ năng ứng viên thay đổi để tính lại điểm khớp ở lần tìm tiếp theo")
    @PostMapping("/internal/match-scores/mark-stale/{userId}")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> markUserScoresStale(
            @PathVariable("userId") UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken,
            @RequestHeader(value = "X-Service-Key", required = false) String serviceKey) {

        boolean hasValidToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
        boolean hasValidKey = !internalServiceKey.isBlank()
                && serviceKey != null
                && MessageDigest.isEqual(
                        serviceKey.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceKey.getBytes(StandardCharsets.UTF_8));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean hasPrivilegedOrSelfAuth = false;
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            boolean isPrivilegedRole = auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_STAFF".equals(a.getAuthority()) || "ROLE_ADMIN".equals(a.getAuthority()));
            boolean isSelf = auth.getPrincipal() instanceof UserPrincipal principal
                    && userId.equals(principal.getId());
            hasPrivilegedOrSelfAuth = isPrivilegedRole || isSelf;
        }

        if (!hasValidToken && !hasValidKey && !hasPrivilegedOrSelfAuth) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", null));
        }

        int updated = matchScoreRepository.markStaleByUserId(userId);
        return ResponseEntity.ok(ApiResponse.success(
                "Đã đánh dấu stale điểm khớp cho ứng viên",
                Map.of("userId", userId, "updatedRows", updated)));
    }
}
