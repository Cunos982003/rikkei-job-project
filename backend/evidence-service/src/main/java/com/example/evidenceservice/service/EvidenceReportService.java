package com.example.evidenceservice.service;

import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.CreateEvidenceReportRequest;
import com.example.evidenceservice.dto.CreateViolationReportRequest;
import com.example.evidenceservice.entity.EvidenceReport;
import com.example.evidenceservice.entity.ViolationReport;
import com.example.evidenceservice.repository.EvidenceReportRepository;
import com.example.evidenceservice.repository.ViolationReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class EvidenceReportService {

    private static final int MAX_PAGE_SIZE = 100;

    private final EvidenceReportRepository evidenceReportRepo;
    private final ViolationReportRepository violationReportRepo;
    private final AuditEventClient auditEventClient;
    private final JobServiceClient jobServiceClient;

    @Transactional
    public EvidenceReport createEvidenceReport(CreateEvidenceReportRequest req, UUID reporterId) {
        UUID targetUserId = req.userId() != null ? req.userId() : reporterId;
        if (targetUserId == null) {
            throw new IllegalArgumentException("Không xác định được userId của bằng chứng");
        }
        EvidenceReport report = EvidenceReport.builder()
                .evidenceId(req.evidenceId())
                .userId(targetUserId)
                .reporterId(reporterId)
                .reason(req.reason().trim())
                .status("OPEN")
                .build();
        return evidenceReportRepo.save(report);
    }

    @Transactional(readOnly = true)
    public PageData<EvidenceReport> listEvidenceReports(String status, UUID userId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        String cleanStatus = normalizeFilter(status);
        Page<EvidenceReport> result;
        if (cleanStatus != null && userId != null) {
            result = evidenceReportRepo.findByStatusAndUserIdOrderByCreatedAtDesc(cleanStatus, userId, pageable);
        } else if (cleanStatus != null) {
            result = evidenceReportRepo.findByStatusOrderByCreatedAtDesc(cleanStatus, pageable);
        } else if (userId != null) {
            result = evidenceReportRepo.findByUserIdOrderByCreatedAtDesc(userId, pageable);
        } else {
            result = evidenceReportRepo.findAllByOrderByCreatedAtDesc(pageable);
        }
        return PageData.from(result);
    }

    @Transactional
    public EvidenceReport handleEvidenceReport(UUID reportId, String nextStatus, String reason, UUID adminId) {
        EvidenceReport report = evidenceReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
        if (!"OPEN".equals(report.getStatus())) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
        }
        report.setStatus(nextStatus);
        report.setResolutionNote(reason.trim());
        report.setHandledBy(adminId);
        report.setResolvedAt(OffsetDateTime.now());
        EvidenceReport saved = evidenceReportRepo.save(report);

        String auditAction = "RESOLVED".equals(nextStatus) ? "SCORE_OVERRIDE_APPROVED" : "SCORE_OVERRIDE_REJECTED";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", reason.trim());
        detail.put("before", Map.of("status", "OPEN"));
        detail.put("after", Map.of("status", nextStatus));
        detail.put("metadata", Map.of("evidenceId", saved.getEvidenceId().toString(), "userId", saved.getUserId().toString()));
        auditEventClient.emitAdminAction(auditAction, "SKILL_OVERRIDE", saved.getId(), adminId, detail);

        return saved;
    }

    @Transactional
    public ViolationReport createViolationReport(CreateViolationReportRequest req, UUID reporterId) {
        ViolationReport report = ViolationReport.builder()
                .targetType(req.targetType().trim().toUpperCase(Locale.ROOT))
                .targetId(req.targetId())
                .targetLabel(req.targetLabel() != null ? req.targetLabel().trim() : null)
                .reporterId(reporterId)
                .category(req.category().trim())
                .reason(req.reason().trim())
                .status("OPEN")
                .build();
        return violationReportRepo.save(report);
    }

    @Transactional(readOnly = true)
    public PageData<ViolationReport> listViolationReports(String status, String targetType, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        String cleanStatus = normalizeFilter(status);
        String cleanTarget = normalizeFilter(targetType);
        Page<ViolationReport> result;
        if (cleanStatus != null && cleanTarget != null) {
            result = violationReportRepo.findByStatusAndTargetTypeOrderByCreatedAtDesc(cleanStatus, cleanTarget, pageable);
        } else if (cleanStatus != null) {
            result = violationReportRepo.findByStatusOrderByCreatedAtDesc(cleanStatus, pageable);
        } else if (cleanTarget != null) {
            result = violationReportRepo.findByTargetTypeOrderByCreatedAtDesc(cleanTarget, pageable);
        } else {
            result = violationReportRepo.findAllByOrderByCreatedAtDesc(pageable);
        }
        return PageData.from(result);
    }

    @Transactional
    public ViolationReport handleViolationReport(UUID reportId, String nextStatus, String reason, boolean closeTarget, UUID adminId) {
        ViolationReport report = violationReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo vi phạm: " + reportId));
        if (!"OPEN".equals(report.getStatus())) {
            throw new IllegalStateException("Báo cáo vi phạm này đã được xử lý trước đó");
        }
        report.setStatus(nextStatus);
        report.setResolutionNote(reason.trim());
        report.setHandledBy(adminId);
        report.setResolvedAt(OffsetDateTime.now());
        ViolationReport saved = violationReportRepo.save(report);

        boolean targetClosed = false;
        if ("RESOLVED".equals(nextStatus) && closeTarget && "JOB_POSTING".equalsIgnoreCase(saved.getTargetType())) {
            targetClosed = jobServiceClient.closeViolatingJob(saved.getTargetId(), reason.trim());
        }

        String auditAction = "RESOLVED".equals(nextStatus) ? "VIOLATION_REPORT_RESOLVED" : "VIOLATION_REPORT_DISMISSED";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", reason.trim());
        detail.put("before", Map.of("status", "OPEN"));
        detail.put("after", Map.of("status", nextStatus));
        detail.put("metadata", Map.of(
                "targetType", saved.getTargetType(),
                "targetId", saved.getTargetId().toString(),
                "targetClosed", targetClosed
        ));
        auditEventClient.emitAdminAction(auditAction, "VIOLATION_REPORT", saved.getId(), adminId, detail);

        return saved;
    }

    private String normalizeFilter(String value) {
        if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
