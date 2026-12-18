package com.example.recruitment_service.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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

    @Operation(summary = "Lấy thông tin has đang hoạt động đơn ứng tuyển")
    @GetMapping("/check")
    public ResponseEntity<Boolean> hasActiveApplication(
            @RequestParam UUID companyId,
            @RequestParam UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {
        if (!StringUtils.hasText(internalServiceToken)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Internal service token is not configured");
        }
        byte[] expected = internalServiceToken.getBytes(StandardCharsets.UTF_8);
        byte[] actual = (providedToken == null ? "" : providedToken.trim()).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }
        boolean exists = recruitmentRepository.existsActiveByCompanyAndUser(
                companyId, userId, RecruitmentStatus.WITHDRAWN);
        return ResponseEntity.ok(exists);
    }
}
