package com.example.evidenceservice.service;

import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.CreateEvidenceReportRequest;
import com.example.evidenceservice.dto.CreateViolationReportRequest;
import com.example.evidenceservice.dto.ForwardToMentorRequest;
import com.example.evidenceservice.dto.ResolveReportRequest;
import com.example.evidenceservice.entity.EvidenceReport;
import com.example.evidenceservice.entity.ViolationReport;
import com.example.evidenceservice.repository.EvidenceReportRepository;
import com.example.evidenceservice.repository.ViolationReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class EvidenceReportService {

    private static final int MAX_PAGE_SIZE = 100;

    private final EvidenceReportRepository evidenceReportRepo;
    private final ViolationReportRepository violationReportRepo;
    private final AuditEventClient auditEventClient;
    private final JobServiceClient jobServiceClient;
    private final AssessmentServiceClient assessmentServiceClient;
    private final NotificationClient notificationClient;
    private final AuthServiceClient authServiceClient;
    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    private <T> T executeInTx(Supplier<T> action) {
        return transactionTemplate != null
                ? transactionTemplate.execute(status -> action.get())
                : action.get();
    }

    public EvidenceReport createEvidenceReport(CreateEvidenceReportRequest req, UUID reporterId) {
        if (reporterId == null) {
            throw new IllegalArgumentException("Không xác định được userId của bằng chứng");
        }
        if (req.userId() != null && !req.userId().equals(reporterId)) {
            throw new org.springframework.security.access.AccessDeniedException("Không thể gửi báo sai bằng chứng cho người dùng khác");
        }
        UUID targetUserId = reporterId;
        String normalizedTargetType = normalizeTargetType(req.targetType());
        if ("SKILL_EVIDENCE".equals(normalizedTargetType)) {
            AssessmentServiceClient.EvidenceOwnershipInfo info = assessmentServiceClient
                    .getEvidenceInfo(req.evidenceId())
                    .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.NOT_FOUND,
                            "Không tìm thấy bằng chứng kỹ năng"
                    ));
            if (info.userId() == null || !info.userId().equals(targetUserId)) {
                throw new org.springframework.security.access.AccessDeniedException("Bạn không có quyền báo sai bằng chứng của người dùng khác");
            }
        }
        return saveEvidenceReport(req, reporterId, targetUserId, normalizedTargetType);
    }

    protected EvidenceReport saveEvidenceReport(
            CreateEvidenceReportRequest req,
            UUID reporterId,
            UUID targetUserId,
            String normalizedTargetType) {
        String cleanTargetLabel = req.targetLabel() != null && !req.targetLabel().isBlank()
                ? req.targetLabel().trim()
                : null;
        EvidenceReport saved = executeInTx(() -> {
            if (evidenceReportRepo.existsByEvidenceIdAndUserIdAndStatusIn(
                    req.evidenceId(), targetUserId, List.of("OPEN", "FORWARDED_TO_MENTOR"))) {
                throw new IllegalStateException("Bạn đã gửi báo sai đang chờ xử lý cho mục này");
            }
            EvidenceReport report = EvidenceReport.builder()
                    .evidenceId(req.evidenceId())
                    .userId(targetUserId)
                    .reporterId(reporterId)
                    .targetType(normalizedTargetType)
                    .targetLabel(cleanTargetLabel)
                    .reason(req.reason().trim())
                    .status("OPEN")
                    .build();
            return evidenceReportRepo.saveAndFlush(report);
        });

        String labelSuffix = cleanTargetLabel != null ? " (" + cleanTargetLabel + ")" : "";
        notifyAdmins(
                "Có báo sai bằng chứng mới",
                "Ứng viên vừa gửi báo sai bằng chứng" + labelSuffix + ": " + saved.getReason(),
                "/admin/overrides",
                Map.of("kind", "EVIDENCE_REPORT_CREATED", "reportId", saved.getId().toString())
        );

        return saved;
    }

    @Transactional(readOnly = true)
    public PageData<EvidenceReport> listMyEvidenceReports(UUID userId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        return PageData.from(evidenceReportRepo.findByReporterIdOrUserIdOrderByCreatedAtDesc(userId, userId, pageable));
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

    @Transactional(readOnly = true)
    public PageData<EvidenceReport> listMentorEvidenceReports(UUID mentorId, String status, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        String cleanStatus = normalizeFilter(status);
        Page<EvidenceReport> result = cleanStatus != null
                ? evidenceReportRepo.findByAssignedMentorIdAndStatusOrderByCreatedAtDesc(mentorId, cleanStatus, pageable)
                : evidenceReportRepo.findByAssignedMentorIdOrderByCreatedAtDesc(mentorId, pageable);
        return PageData.from(result);
    }

    public EvidenceReport forwardEvidenceReportToMentor(UUID reportId, ForwardToMentorRequest request, UUID adminId) {
        EvidenceReport precheck = evidenceReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
        if (!"OPEN".equals(precheck.getStatus())) {
            throw new IllegalStateException("Chỉ có thể chuyển Mentor khi yêu cầu đang ở trạng thái OPEN");
        }

        AuthServiceClient.UserSummary mentor = resolveMentor(request, precheck, adminId);
        if (mentor.role() != null && !"MENTOR".equalsIgnoreCase(mentor.role())) {
            throw new IllegalArgumentException("Tài khoản được chọn không phải là Mentor: " + mentor.email());
        }
        Optional<AssessmentServiceClient.EvidenceOwnershipInfo> ownershipOpt =
                assessmentServiceClient.getEvidenceInfo(precheck.getEvidenceId());
        if (ownershipOpt.isPresent()) {
            AssessmentServiceClient.EvidenceOwnershipInfo ownership = ownershipOpt.get();
            if (ownership.source() != null && !"MENTOR".equalsIgnoreCase(ownership.source())) {
                throw new IllegalStateException("Bằng chứng nguồn " + ownership.source()
                        + " không thuộc quyền xử lý trực tiếp của Mentor; vui lòng Admin tự xử lý.");
            }
            if (ownership.mentorId() != null && !ownership.mentorId().equals(mentor.id())) {
                throw new IllegalArgumentException(
                        "Mentor được chọn không khớp với Mentor đã chấm bằng chứng này");
            }
        }

        String adminNote = request.adminNote().trim();
        EvidenceReport saved = executeInTx(() -> {
            EvidenceReport report = evidenceReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
            if (!"OPEN".equals(report.getStatus())) {
                throw new IllegalStateException("Chỉ có thể chuyển Mentor khi yêu cầu đang ở trạng thái OPEN");
            }
            report.setStatus("FORWARDED_TO_MENTOR");
            report.setAssignedMentorId(mentor.id());
            report.setAssignedMentorEmail(mentor.email());
            report.setForwardedBy(adminId);
            report.setForwardedAt(OffsetDateTime.now());
            report.setAdminNote(adminNote);
            return evidenceReportRepo.saveAndFlush(report);
        });

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", adminNote);
        detail.put("before", Map.of("status", "OPEN"));
        detail.put("after", Map.of("status", "FORWARDED_TO_MENTOR", "assignedMentorId", mentor.id().toString()));
        detail.put("metadata", Map.of(
                "evidenceId", saved.getEvidenceId().toString(),
                "userId", saved.getUserId().toString(),
                "mentorEmail", mentor.email() != null ? mentor.email() : ""
        ));
        UUID savedId = saved.getId();
        UUID mentorUserId = mentor.id();
        String labelSuffix = saved.getTargetLabel() != null ? " (" + saved.getTargetLabel() + ")" : "";
        UUID notifyUserId = saved.getReporterId() != null ? saved.getReporterId() : saved.getUserId();
        auditEventClient.emitAdminAction("EVIDENCE_REPORT_FORWARDED_TO_MENTOR", "SKILL_OVERRIDE", savedId, adminId, detail);
        notificationClient.sendInAppNotification(
                mentorUserId,
                "Yêu cầu kiểm tra báo sai bằng chứng",
                "Admin đã chuyển một yêu cầu báo sai bằng chứng" + labelSuffix + " cho bạn kiểm tra. Ghi chú Admin: " + adminNote,
                "/mentor/reports",
                Map.of("kind", "EVIDENCE_REPORT_FORWARDED", "reportId", savedId.toString())
        );
        notificationClient.sendInAppNotification(
                notifyUserId,
                "Báo sai đang được Mentor kiểm tra",
                "Admin đã xác nhận và chuyển yêu cầu báo sai" + labelSuffix + " cho Mentor kiểm tra.",
                "/candidate/profile",
                Map.of("kind", "EVIDENCE_REPORT_FORWARDED", "reportId", savedId.toString())
        );

        return saved;
    }

    public EvidenceReport handleMentorEvidenceReport(UUID reportId, String nextStatus, ResolveReportRequest request, UUID mentorId) {
        String reason = request.reason();
        EvidenceReport precheck = evidenceReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
        if (!"FORWARDED_TO_MENTOR".equals(precheck.getStatus())) {
            throw new IllegalStateException("Yêu cầu này chưa được chuyển cho Mentor hoặc đã xử lý trước đó");
        }
        if (mentorId == null || !mentorId.equals(precheck.getAssignedMentorId())) {
            throw new SecurityException("Bạn không phải Mentor được phân công xử lý yêu cầu này");
        }

        // M2-03: Khóa trạng thái SAGA -> EXECUTING bằng FOR UPDATE trước khi gọi assessment-service
        boolean needsProfileSync = "RESOLVED".equals(nextStatus)
                && (request.updatedScore() != null
                || (request.updatedTitle() != null && !request.updatedTitle().isBlank())
                || request.verified() != null);
        EvidenceReport claimed = executeInTx(() -> {
            EvidenceReport report = evidenceReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
            if (!"FORWARDED_TO_MENTOR".equals(report.getStatus())) {
                throw new IllegalStateException("Yêu cầu này chưa được chuyển cho Mentor hoặc đã xử lý trước đó");
            }
            if (!mentorId.equals(report.getAssignedMentorId())) {
                throw new SecurityException("Bạn không phải Mentor được phân công xử lý yêu cầu này");
            }
            if (needsProfileSync) {
                report.setStatus("EXECUTING");
                return evidenceReportRepo.saveAndFlush(report);
            }
            return report;
        });

        boolean syncedProfile = false;
        if (needsProfileSync) {
            try {
                assessmentServiceClient.updateSkillEvidenceByMentor(
                        claimed.getEvidenceId(),
                        mentorId,
                        reason,
                        request.updatedScore(),
                        request.updatedTitle(),
                        request.verified()
                );
                syncedProfile = true;
            } catch (RuntimeException ex) {
                executeInTx(() -> {
                    EvidenceReport revert = evidenceReportRepo.findByIdForUpdate(reportId).orElse(null);
                    if (revert != null && "EXECUTING".equals(revert.getStatus())) {
                        revert.setStatus("FORWARDED_TO_MENTOR");
                        evidenceReportRepo.saveAndFlush(revert);
                    }
                    return null;
                });
                throw ex;
            }
        }

        String trimmedReason = reason.trim();
        EvidenceReport saved = executeInTx(() -> {
            EvidenceReport report = evidenceReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
            String expected = needsProfileSync ? "EXECUTING" : "FORWARDED_TO_MENTOR";
            if (!expected.equals(report.getStatus())) {
                throw new IllegalStateException("Yêu cầu này chưa được chuyển cho Mentor hoặc đã xử lý trước đó");
            }
            if (!mentorId.equals(report.getAssignedMentorId())) {
                throw new SecurityException("Bạn không phải Mentor được phân công xử lý yêu cầu này");
            }
            report.setStatus(nextStatus);
            report.setResolutionNote(trimmedReason);
            report.setHandledBy(mentorId);
            report.setResolvedAt(OffsetDateTime.now());
            return evidenceReportRepo.saveAndFlush(report);
        });

        String auditAction = "RESOLVED".equals(nextStatus)
                ? "EVIDENCE_REPORT_MENTOR_RESOLVED"
                : "EVIDENCE_REPORT_MENTOR_REJECTED";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", trimmedReason);
        detail.put("before", Map.of("status", "FORWARDED_TO_MENTOR"));
        detail.put("after", Map.of("status", nextStatus));
        detail.put("metadata", Map.of(
                "evidenceId", saved.getEvidenceId().toString(),
                "userId", saved.getUserId().toString(),
                "syncedProfile", syncedProfile
        ));
        UUID savedId = saved.getId();
        boolean approved = "RESOLVED".equals(nextStatus);
        String labelSuffix = saved.getTargetLabel() != null ? " (" + saved.getTargetLabel() + ")" : "";
        UUID notifyUserId = saved.getReporterId() != null ? saved.getReporterId() : saved.getUserId();
        UUID forwardedBy = saved.getForwardedBy();
        auditEventClient.emitAdminAction(auditAction, "SKILL_OVERRIDE", savedId, mentorId, detail);
        notificationClient.sendInAppNotification(
                notifyUserId,
                approved ? "Báo sai dữ liệu đã được Mentor xử lý" : "Báo sai dữ liệu bị Mentor từ chối",
                (approved ? "Mentor đã xác nhận và xử lý báo sai" : "Mentor đã kiểm tra và từ chối yêu cầu báo sai")
                        + labelSuffix + ". Phản hồi: " + trimmedReason,
                "/candidate/profile",
                Map.of("kind", "EVIDENCE_REPORT_RESOLVED", "reportId", savedId.toString(), "status", nextStatus)
        );
        if (forwardedBy != null && !forwardedBy.equals(mentorId)) {
            notificationClient.sendInAppNotification(
                    forwardedBy,
                    "Mentor đã hoàn tất xử lý báo sai",
                    "Mentor đã " + (approved ? "phê duyệt" : "từ chối") + " yêu cầu báo sai"
                            + labelSuffix + ". Ghi chú: " + trimmedReason,
                    "/admin/overrides",
                    Map.of("kind", "EVIDENCE_REPORT_MENTOR_COMPLETED", "reportId", savedId.toString(), "status", nextStatus)
            );
        }

        return saved;
    }

    public EvidenceReport handleEvidenceReport(UUID reportId, String nextStatus, ResolveReportRequest request, UUID adminId) {
        String reason = request.reason();
        EvidenceReport precheck = evidenceReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
        if (!"OPEN".equals(precheck.getStatus()) && !"FORWARDED_TO_MENTOR".equals(precheck.getStatus())) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
        }

        // M2-03: Khóa trạng thái SAGA -> EXECUTING bằng FOR UPDATE trước khi gọi assessment-service
        boolean needsProfileSync = "RESOLVED".equals(nextStatus)
                && "SKILL_EVIDENCE".equals(normalizeTargetType(precheck.getTargetType()))
                && (request.updatedScore() != null
                || (request.updatedTitle() != null && !request.updatedTitle().isBlank())
                || request.verified() != null);

        record ClaimedAdmin(EvidenceReport report, String previousStatus) {}
        ClaimedAdmin claimed = executeInTx(() -> {
            EvidenceReport report = evidenceReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
            if (!"OPEN".equals(report.getStatus()) && !"FORWARDED_TO_MENTOR".equals(report.getStatus())) {
                throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
            }
            String prev = report.getStatus();
            if (needsProfileSync) {
                report.setStatus("EXECUTING");
                report = evidenceReportRepo.saveAndFlush(report);
            }
            return new ClaimedAdmin(report, prev);
        });

        boolean syncedProfile = false;
        if (needsProfileSync) {
            try {
                assessmentServiceClient.updateSkillEvidence(
                        claimed.report().getEvidenceId(),
                        adminId,
                        reason,
                        request.updatedScore(),
                        request.updatedTitle(),
                        request.verified()
                );
                syncedProfile = true;
            } catch (RuntimeException ex) {
                executeInTx(() -> {
                    EvidenceReport revert = evidenceReportRepo.findByIdForUpdate(reportId).orElse(null);
                    if (revert != null && "EXECUTING".equals(revert.getStatus())) {
                        revert.setStatus(claimed.previousStatus());
                        evidenceReportRepo.saveAndFlush(revert);
                    }
                    return null;
                });
                throw ex;
            }
        }

        String trimmedReason = reason.trim();
        record SavedAdminResult(EvidenceReport report, String previousStatus) {}
        SavedAdminResult txResult = executeInTx(() -> {
            EvidenceReport report = evidenceReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo bằng chứng: " + reportId));
            if (needsProfileSync) {
                if (!"EXECUTING".equals(report.getStatus())) {
                    throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
                }
            } else if (!"OPEN".equals(report.getStatus()) && !"FORWARDED_TO_MENTOR".equals(report.getStatus())) {
                throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
            }
            String previousStatus = needsProfileSync ? claimed.previousStatus() : report.getStatus();
            report.setStatus(nextStatus);
            report.setResolutionNote(trimmedReason);
            report.setHandledBy(adminId);
            report.setResolvedAt(OffsetDateTime.now());
            return new SavedAdminResult(evidenceReportRepo.saveAndFlush(report), previousStatus);
        });
        EvidenceReport saved = txResult.report();
        String previousStatus = txResult.previousStatus();

        String auditAction = "RESOLVED".equals(nextStatus) ? "SCORE_OVERRIDE_APPROVED" : "SCORE_OVERRIDE_REJECTED";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", trimmedReason);
        detail.put("before", Map.of("status", previousStatus));
        detail.put("after", Map.of("status", nextStatus));
        detail.put("metadata", Map.of(
                "evidenceId", saved.getEvidenceId().toString(),
                "userId", saved.getUserId().toString(),
                "targetType", normalizeTargetType(saved.getTargetType()),
                "syncedProfile", syncedProfile
        ));
        UUID savedId = saved.getId();
        UUID notifyUserId = saved.getReporterId() != null ? saved.getReporterId() : saved.getUserId();
        UUID assignedMentorId = saved.getAssignedMentorId();
        boolean approved = "RESOLVED".equals(nextStatus);
        String labelSuffix = saved.getTargetLabel() != null ? " (" + saved.getTargetLabel() + ")" : "";
        auditEventClient.emitAdminAction(auditAction, "SKILL_OVERRIDE", savedId, adminId, detail);
        notificationClient.sendInAppNotification(
                notifyUserId,
                approved ? "Báo sai dữ liệu đã được xử lý" : "Báo sai dữ liệu bị từ chối",
                (approved ? "Admin đã chấp nhận xử lý báo sai" : "Admin đã từ chối yêu cầu báo sai")
                        + labelSuffix + ". Phản hồi: " + trimmedReason,
                "/candidate/profile",
                Map.of("kind", "EVIDENCE_REPORT_RESOLVED", "reportId", savedId.toString(), "status", nextStatus)
        );
        if ("FORWARDED_TO_MENTOR".equals(previousStatus)
                && assignedMentorId != null
                && !assignedMentorId.equals(adminId)) {
            notificationClient.sendInAppNotification(
                    assignedMentorId,
                    "Admin đã trực tiếp xử lý yêu cầu báo sai được giao",
                    "Yêu cầu báo sai" + labelSuffix + " đã được Admin trực tiếp "
                            + (approved ? "phê duyệt" : "từ chối") + ". Ghi chú: " + trimmedReason,
                    "/mentor/reports",
                    Map.of("kind", "EVIDENCE_REPORT_ADMIN_HANDLED", "reportId", savedId.toString(), "status", nextStatus)
            );
        }

        return saved;
    }

    public ViolationReport createViolationReport(CreateViolationReportRequest req, UUID reporterId) {
        String targetType = req.targetType().trim().toUpperCase(Locale.ROOT);
        ViolationReport saved = executeInTx(() -> {
            if (reporterId != null && violationReportRepo.existsByTargetTypeAndTargetIdAndReporterIdAndStatus(
                    targetType, req.targetId(), reporterId, "OPEN")) {
                throw new IllegalStateException("Bạn đã gửi báo cáo vi phạm đang chờ xử lý cho mục này");
            }
            ViolationReport report = ViolationReport.builder()
                    .targetType(targetType)
                    .targetId(req.targetId())
                    .targetLabel(req.targetLabel() != null ? req.targetLabel().trim() : null)
                    .reporterId(reporterId)
                    .category(req.category().trim())
                    .reason(req.reason().trim())
                    .status("OPEN")
                    .build();
            return violationReportRepo.saveAndFlush(report);
        });
        String labelSuffix = saved.getTargetLabel() != null ? " (" + saved.getTargetLabel() + ")" : "";
        notifyAdmins(
                "Có báo cáo vi phạm mới",
                "Người dùng vừa gửi báo cáo vi phạm " + saved.getTargetType() + labelSuffix + ": " + saved.getReason(),
                "/admin/overrides",
                Map.of("kind", "VIOLATION_REPORT_CREATED", "reportId", saved.getId().toString())
        );
        return saved;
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

    public ViolationReport handleViolationReport(UUID reportId, String nextStatus, String reason, boolean closeTarget, UUID adminId) {
        ViolationReport precheck = violationReportRepo.findById(reportId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo vi phạm: " + reportId));
        if (!"OPEN".equals(precheck.getStatus())) {
            throw new IllegalStateException("Báo cáo vi phạm này đã được xử lý trước đó");
        }
        String trimmedReason = reason.trim();
        boolean targetClosed = false;
        if ("RESOLVED".equals(nextStatus) && closeTarget) {
            String targetType = precheck.getTargetType() != null ? precheck.getTargetType().trim().toUpperCase() : "";
            targetClosed = switch (targetType) {
                case "JOB_POSTING" -> jobServiceClient.closeViolatingJob(precheck.getTargetId(), trimmedReason);
                case "COMPANY" -> jobServiceClient.lockViolatingCompany(precheck.getTargetId(), trimmedReason, adminId);
                case "USER" -> authServiceClient.lockViolatingUser(precheck.getTargetId(), trimmedReason, adminId);
                default -> false;
            };
            if (!targetClosed) {
                throw new IllegalStateException("Không thể khóa/đóng đối tượng vi phạm trên dịch vụ liên quan, đã hủy cập nhật trạng thái");
            }
        }

        ViolationReport saved = executeInTx(() -> {
            ViolationReport report = violationReportRepo.findByIdForUpdate(reportId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy báo cáo vi phạm: " + reportId));
            if (!"OPEN".equals(report.getStatus())) {
                throw new IllegalStateException("Báo cáo vi phạm này đã được xử lý trước đó");
            }
            report.setStatus(nextStatus);
            report.setResolutionNote(trimmedReason);
            report.setHandledBy(adminId);
            report.setResolvedAt(OffsetDateTime.now());
            return violationReportRepo.saveAndFlush(report);
        });

        String auditAction = "RESOLVED".equals(nextStatus) ? "VIOLATION_REPORT_RESOLVED" : "VIOLATION_REPORT_DISMISSED";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", trimmedReason);
        detail.put("before", Map.of("status", "OPEN"));
        detail.put("after", Map.of("status", nextStatus));
        detail.put("metadata", Map.of(
                "targetType", saved.getTargetType(),
                "targetId", saved.getTargetId().toString(),
                "targetClosed", targetClosed
        ));
        UUID savedId = saved.getId();
        UUID reporterId = saved.getReporterId();
        UUID targetId = saved.getTargetId();
        String savedTargetType = saved.getTargetType();
        String labelSuffix = saved.getTargetLabel() != null ? " (" + saved.getTargetLabel() + ")" : "";
        boolean resolved = "RESOLVED".equals(nextStatus);
        auditEventClient.emitAdminAction(auditAction, "VIOLATION_REPORT", savedId, adminId, detail);
        if (reporterId != null) {
            String reporterActionUrl = resolveViolationReporterActionUrl(savedTargetType, targetId, reporterId);
            notificationClient.sendInAppNotification(
                    reporterId,
                    resolved ? "Báo cáo vi phạm đã được xử lý" : "Báo cáo vi phạm đã đóng",
                    (resolved ? "Admin đã xử lý báo cáo vi phạm của bạn" : "Admin đã xem xét và bỏ qua báo cáo vi phạm")
                            + labelSuffix + ". Ghi chú: " + trimmedReason,
                    reporterActionUrl,
                    Map.of("kind", "VIOLATION_REPORT_HANDLED", "reportId", savedId.toString(), "status", nextStatus)
            );
        }
        if (resolved && closeTarget && targetClosed
                && "USER".equalsIgnoreCase(savedTargetType)
                && targetId != null
                && !targetId.equals(reporterId)) {
            notificationClient.sendInAppNotification(
                    targetId,
                    "Tài khoản của bạn đã bị khóa do vi phạm",
                    "Quản trị viên đã xử lý báo cáo vi phạm và khóa tài khoản của bạn. Lý do: " + trimmedReason,
                    null,
                    Map.of("kind", "VIOLATION_TARGET_LOCKED", "reportId", savedId.toString())
            );
        }

        return saved;
    }

    private String resolveViolationReporterActionUrl(String targetType, UUID targetId, UUID reporterId) {
        if (!"JOB_POSTING".equalsIgnoreCase(targetType) || targetId == null) {
            return null;
        }
        String reporterRole = authServiceClient.findById(reporterId)
                .map(AuthServiceClient.UserSummary::role)
                .map(r -> r != null ? r.trim().toUpperCase(Locale.ROOT) : "")
                .orElse("");
        if (reporterRole.startsWith("ROLE_")) {
            reporterRole = reporterRole.substring(5);
        }
        return switch (reporterRole) {
            case "HR" -> "/hr/jobs/" + targetId;
            case "STAFF", "ADMIN" -> "/staff/jobs/" + targetId;
            case "MENTOR" -> "/mentor/reports";
            default -> "/candidate/jobs/" + targetId;
        };
    }

    private AuthServiceClient.UserSummary resolveMentor(
            ForwardToMentorRequest request,
            EvidenceReport report,
            UUID adminId
    ) {
        if (request.mentorId() != null) {
            return authServiceClient.findById(request.mentorId())
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy tài khoản Mentor: " + request.mentorId()));
        }
        if (request.mentorEmail() != null && !request.mentorEmail().isBlank()) {
            return authServiceClient.findByEmail(request.mentorEmail())
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy tài khoản Mentor với email: " + request.mentorEmail()));
        }
        Optional<AssessmentServiceClient.EvidenceMentorInfo> mentorInfo =
                assessmentServiceClient.getEvidenceMentor(report.getEvidenceId(), adminId);
        if (mentorInfo.isPresent() && mentorInfo.get().mentorId() != null) {
            UUID originalMentorId = mentorInfo.get().mentorId();
            return authServiceClient.findById(originalMentorId)
                    .orElseThrow(() -> new NoSuchElementException("Không tìm thấy tài khoản Mentor đã chấm đánh giá: " + originalMentorId));
        }
        throw new IllegalArgumentException(
                "Bằng chứng này không gắn Mentor trực tiếp (nguồn không phải từ Mentor). Vui lòng chọn Mentor phụ trách.");
    }

    private void notifyAdmins(String title, String message, String link, Map<String, Object> metadata) {
        for (UUID adminId : authServiceClient.listAdminIds()) {
            notificationClient.sendInAppNotification(adminId, title, message, link, metadata);
        }
    }

    private String normalizeTargetType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return "SKILL_EVIDENCE";
        }
        String normalized = targetType.trim().toUpperCase(Locale.ROOT);
        if (!"SKILL_EVIDENCE".equals(normalized)) {
            throw new IllegalArgumentException("targetType không hợp lệ: " + targetType);
        }
        return normalized;
    }

    private String normalizeFilter(String value) {
        if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
