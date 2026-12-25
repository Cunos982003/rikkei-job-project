package com.example.recruitment_service.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.repository.RecruitmentRepository;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/recruitment/applications")
public class InternalRecruitmentController {

    private final RecruitmentRepository recruitmentRepository;
    private final String internalServiceToken;

    public InternalRecruitmentController(
            RecruitmentRepository recruitmentRepository,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.recruitmentRepository = recruitmentRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record BatchApplicationCheckRequest(UUID companyId, List<UUID> userIds) {}

    public record JobApplicationStatusesRequest(UUID jobId, List<UUID> userIds) {}

    @Operation(summary = "Lấy thông tin has đang hoạt động đơn ứng tuyển")
    @GetMapping("/check")
    public ResponseEntity<Boolean> hasActiveApplication(
            @RequestParam UUID companyId,
            @RequestParam UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {
        verifyInternalToken(providedToken);
        boolean exists = !recruitmentRepository.findActiveApplicantUserIdsByCompany(
                companyId,
                List.of(userId),
                List.of(RecruitmentStatus.WITHDRAWN, RecruitmentStatus.REJECTED)).isEmpty();
        return ResponseEntity.ok(exists);
    }

    @Operation(summary = "Kiểm tra hàng loạt ứng viên có đơn ứng tuyển đang hoạt động tại doanh nghiệp (nội bộ)")
    @PostMapping("/check-batch")
    public ResponseEntity<List<UUID>> findActiveApplicantsBatch(
            @RequestBody BatchApplicationCheckRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {
        verifyInternalToken(providedToken);
        if (request == null || request.companyId() == null || request.userIds() == null || request.userIds().isEmpty()) {
            return ResponseEntity.ok(List.of());
        }
        List<UUID> distinctIds = request.userIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .limit(500)
                .toList();
        if (distinctIds.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }
        List<UUID> matched = recruitmentRepository.findActiveApplicantUserIdsByCompany(
                request.companyId(),
                distinctIds,
                List.of(RecruitmentStatus.WITHDRAWN, RecruitmentStatus.REJECTED));
        return ResponseEntity.ok(matched != null ? matched : List.of());
    }

    @Operation(summary = "Lấy trạng thái ứng tuyển mới nhất theo tin tuyển dụng cho danh sách ứng viên (nội bộ)")
    @PostMapping("/statuses-by-job")
    public ResponseEntity<Map<UUID, String>> findApplicationStatusesByJob(
            @RequestBody JobApplicationStatusesRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {
        verifyInternalToken(providedToken);
        if (request == null || request.jobId() == null || request.userIds() == null || request.userIds().isEmpty()) {
            return ResponseEntity.ok(Map.of());
        }
        List<UUID> distinctIds = request.userIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .limit(500)
                .toList();
        if (distinctIds.isEmpty()) {
            return ResponseEntity.ok(Map.of());
        }
        List<Recruitment> records = recruitmentRepository.findByJobIdAndUserIds(request.jobId(), distinctIds);
        Map<UUID, String> statusByUser = new LinkedHashMap<>();
        if (records != null) {
            for (Recruitment record : records) {
                if (record.getUser_id() != null && record.getStatus() != null) {
                    statusByUser.putIfAbsent(record.getUser_id(), record.getStatus().name());
                }
            }
        }
        return ResponseEntity.ok(statusByUser);
    }

    private void verifyInternalToken(String providedToken) {
        if (!StringUtils.hasText(internalServiceToken)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Internal service token is not configured");
        }
        byte[] expected = internalServiceToken.getBytes(StandardCharsets.UTF_8);
        byte[] actual = (providedToken == null ? "" : providedToken.trim()).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }
    }
}
