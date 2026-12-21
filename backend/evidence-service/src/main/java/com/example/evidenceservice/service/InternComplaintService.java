package com.example.evidenceservice.service;

import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.InternComplaintDtos.*;
import com.example.evidenceservice.entity.InternComplaint;
import com.example.evidenceservice.entity.InternComplaintHistory;
import com.example.evidenceservice.repository.InternComplaintHistoryRepository;
import com.example.evidenceservice.repository.InternComplaintRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class InternComplaintService {

    private static final Set<String> TERMINAL_STATUSES = Set.of(
            InternComplaint.STATUS_EXECUTED,
            InternComplaint.STATUS_REJECTED_BY_STAFF,
            InternComplaint.STATUS_CANCELLED
    );

    private static final Set<String> VALID_VIOLATION_TYPES = Set.of(
            InternComplaint.VIOLATION_POLICY,
            InternComplaint.VIOLATION_SERIOUS,
            InternComplaint.VIOLATION_ETHICS
    );

    private static final Set<String> VALID_ACTIONS = Set.of(
            InternComplaint.ACTION_REMOVE_ONLY,
            InternComplaint.ACTION_REMOVE_AND_REPLACE,
            InternComplaint.ACTION_KEEP_INTERN
    );

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final InternComplaintRepository complaintRepository;
    private final InternComplaintHistoryRepository historyRepository;
    private final JobServiceClient jobServiceClient;
    private final AuthServiceClient authServiceClient;
    private final NotificationClient notificationClient;
    private final AuditEventClient auditEventClient;

    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public InternComplaintResponse createComplaint(
            UUID hrUserId,
            UUID hrCompanyId,
            String hrNameHint,
            CreateInternComplaintRequest request
    ) {
        if (hrUserId == null || hrCompanyId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa được gắn doanh nghiệp");
        }
        String violationType = validateViolationType(request.violationType(), true);

        if (complaintRepository.existsByJobIdAndViolatingUserIdAndStatusNotIn(
                request.jobId(), request.violatingUserId(), TERMINAL_STATUSES)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Học viên này hiện đã có một đơn khiếu nại đang được xử lý cho JD này");
        }

        JobServiceClient.EnrollmentContextDto ctx = jobServiceClient.getEnrollmentContext(
                request.jobId(), request.violatingUserId());
        if (ctx.companyId() == null || !ctx.companyId().equals(hrCompanyId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền gửi khiếu nại cho JD của doanh nghiệp khác");
        }
        if (!ctx.activeEnrolled()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Học viên này không còn trong danh sách thực tập đang hoạt động của JD");
        }
        if (ctx.mentorId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "JD nội bộ chưa có Mentor phụ trách trực tiếp");
        }

        String hrDisplayName = resolveUserDisplayName(hrUserId, hrNameHint, "HR doanh nghiệp");

        InternComplaintResponse created = transactionTemplate != null
                ? transactionTemplate.execute(status -> persistNewComplaint(hrUserId, hrDisplayName, violationType, request, ctx))
                : persistNewComplaint(hrUserId, hrDisplayName, violationType, request, ctx);
        return created;
    }

    private InternComplaintResponse persistNewComplaint(
            UUID hrUserId,
            String hrDisplayName,
            String violationType,
            CreateInternComplaintRequest request,
            JobServiceClient.EnrollmentContextDto ctx
    ) {
        if (complaintRepository.existsByJobIdAndViolatingUserIdAndStatusNotIn(
                request.jobId(), request.violatingUserId(), TERMINAL_STATUSES)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Học viên này hiện đã có một đơn khiếu nại đang được xử lý cho JD này");
        }

        InternComplaint c = new InternComplaint();
        c.setJobId(ctx.jobId());
        c.setJobTitle(ctx.jobTitle() != null ? ctx.jobTitle() : "JD Thực tập nội bộ");
        c.setCompanyId(ctx.companyId());
        c.setCompanyName(ctx.companyName() != null ? ctx.companyName() : "Doanh nghiệp");
        c.setIocBatchId(ctx.iocBatchId() != null ? ctx.iocBatchId() : "");
        c.setIocBatchName(ctx.iocBatchName());
        c.setHrUserId(hrUserId);
        c.setHrName(hrDisplayName);
        c.setViolatingUserId(ctx.candidateUserId());
        c.setViolatingUserName(ctx.candidateName());
        c.setViolatingUserEmail(ctx.candidateEmail());
        c.setMentorId(ctx.mentorId());
        c.setMentorName(ctx.mentorName());
        c.setMentorEmail(ctx.mentorEmail());
        c.setViolationType(violationType);
        c.setTitle(request.title().trim());
        c.setDescription(request.description().trim());
        c.setEvidenceNote(trimToNull(request.evidenceNote()));
        c.setStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);
        c.setRevisionRound(0);

        InternComplaint saved = complaintRepository.save(c);
        appendHistory(saved.getId(), 0, "CREATED", hrUserId, "HR", hrDisplayName,
                null, InternComplaint.STATUS_PENDING_STAFF_REVIEW, null, null, null,
                "[" + violationLabel(violationType) + "] " + saved.getTitle(), null);

        String savedCompanyName = saved.getCompanyName();
        String savedViolatingLabel = displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail());
        String savedJobTitle = saved.getJobTitle();
        UUID savedId = saved.getId();
        runAfterCommit(() -> notifyReviewers(
                "Có đơn khiếu nại học viên vi phạm mới từ HR",
                savedCompanyName + " vừa gửi khiếu nại (" + violationLabel(violationType) + ") đối với học viên "
                        + savedViolatingLabel
                        + " tại JD \"" + savedJobTitle + "\".",
                "/staff/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_CREATED", "complaintId", savedId.toString())
        ));

        return toResponse(saved);
    }

    @Transactional
    public InternComplaintResponse staffReviewStep1(
            UUID complaintId,
            UUID staffId,
            String actorRole,
            String staffNameHint,
            StaffStep1ReviewRequest request
    ) {
        InternComplaint c = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt vòng 1");
        }
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String defaultActorName = "ADMIN".equals(normRole) ? "Quản trị viên" : "Cán bộ vận hành";
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String note = trimToNull(request.note());
        String staffName = resolveUserDisplayName(staffId, staffNameHint, defaultActorName);

        String confirmedViolation = validateViolationType(request.confirmedViolationType(), false);
        if (confirmedViolation != null) {
            c.setConfirmedViolationType(confirmedViolation);
        }

        c.setStaffReviewerId(staffId);
        c.setStaffReviewNote(note);
        c.setStaffReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));

        if ("REJECT".equals(decision)) {
            if (note == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do từ chối đơn khiếu nại");
            }
            String prev = c.getStatus();
            c.setStatus(InternComplaint.STATUS_REJECTED_BY_STAFF);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_REJECTED_COMPLAINT",
                    staffId, normRole, staffName, prev, saved.getStatus(), null, null, null, note, null);

            UUID hrUserId = saved.getHrUserId();
            UUID savedId = saved.getId();
            String violatingLabel = displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail());
            runAfterCommit(() -> notificationClient.sendInAppNotification(
                    hrUserId,
                    "Đơn khiếu nại học viên không được phê duyệt",
                    "Cán bộ vận hành đã từ chối khiếu nại về học viên "
                            + violatingLabel
                            + " với lý do: " + note,
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REJECTED", "complaintId", savedId.toString())
            ));
            return toResponse(saved);
        }

        if ("APPROVE_TO_MENTOR".equals(decision)) {
            String prev = c.getStatus();
            c.setStatus(InternComplaint.STATUS_ASSIGNED_TO_MENTOR);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_FORWARDED_TO_MENTOR",
                    staffId, normRole, staffName, prev, saved.getStatus(), null, null, null,
                    note != null ? note : "Đã duyệt và chuyển tiếp cho Mentor trực tiếp phụ trách", null);

            UUID savedId = saved.getId();
            UUID mentorUserId = saved.getMentorId();
            UUID hrUserId = saved.getHrUserId();
            String companyName = saved.getCompanyName();
            String effectiveViolation = saved.getEffectiveViolationType();
            String violatingLabel = displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail());
            String mentorLabel = displayName(saved.getMentorName(), saved.getMentorEmail());
            String jobTitle = saved.getJobTitle();
            runAfterCommit(() -> {
                notificationClient.sendInAppNotification(
                        mentorUserId,
                        "Có đơn khiếu nại học viên vi phạm cần bạn xử lý",
                        "Staff đã duyệt đơn khiếu nại từ " + companyName
                                + " (" + violationLabel(effectiveViolation) + ") đối với học viên "
                                + violatingLabel
                                + " trên JD \"" + jobTitle + "\". Vui lòng đề xuất phương án xử lý.",
                        "/mentor/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_ASSIGNED_MENTOR", "complaintId", savedId.toString())
                );
                if (hrUserId != null) {
                    notificationClient.sendInAppNotification(
                            hrUserId,
                            "Đơn khiếu nại đã được Staff duyệt và chuyển Mentor xử lý",
                            "Cán bộ vận hành đã tiếp nhận khiếu nại đối với học viên "
                                    + violatingLabel
                                    + " và chuyển tới Mentor "
                                    + mentorLabel + " đề xuất phương án.",
                            "/hr/intern-complaints",
                            Map.of("kind", "INTERN_COMPLAINT_FORWARDED_HR", "complaintId", savedId.toString())
                    );
                }
            });
            return toResponse(saved);
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quyết định duyệt không hợp lệ (APPROVE_TO_MENTOR hoặc REJECT)");
    }

    @Transactional
    public InternComplaintResponse mentorProposeResolution(
            UUID complaintId,
            UUID mentorId,
            String mentorNameHint,
            MentorResolutionRequest request
    ) {
        InternComplaint c = loadComplaint(complaintId);
        if (mentorId == null || !mentorId.equals(c.getMentorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải Mentor quản lý trực tiếp học viên trong đơn khiếu nại này");
        }
        if (!InternComplaint.STATUS_ASSIGNED_TO_MENTOR.equals(c.getStatus())
                && !InternComplaint.STATUS_REVISION_REQUIRED.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại hiện không chờ Mentor gửi phương án xử lý");
        }

        String action = request.proposedAction() != null ? request.proposedAction().trim().toUpperCase(Locale.ROOT) : "";
        if (!VALID_ACTIONS.contains(action)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phương án xử lý không hợp lệ (REMOVE_ONLY, REMOVE_AND_REPLACE, KEEP_INTERN)");
        }
        String resolutionNote = trimToNull(request.resolutionNote());
        if (resolutionNote == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập giải trình / chi tiết phương án xử lý");
        }

        UUID replacementId = null;
        String replacementName = null;
        String replacementEmail = null;
        if (InternComplaint.ACTION_REMOVE_AND_REPLACE.equals(action)) {
            replacementId = request.replacementUserId();
            if (replacementId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn học viên mới thay thế");
            }
            if (replacementId.equals(c.getViolatingUserId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Học viên thay thế không được trùng với học viên vi phạm");
            }
            final UUID selectedReplacementId = replacementId;
            var repSummary = authServiceClient.findByIdOrThrowOnFailure(selectedReplacementId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Không tìm thấy học viên thay thế: " + selectedReplacementId
                    ));
            String repRole = normalizeRole(repSummary.role());
            if (!"CANDIDATE".equals(repRole)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Tài khoản thay thế phải có vai trò học viên (CANDIDATE)"
                );
            }
            replacementName = repSummary.fullName();
            replacementEmail = repSummary.email();
        }

        String prev = c.getStatus();
        int nextRound = c.getRevisionRound() + 1;
        c.setRevisionRound(nextRound);
        c.setProposedAction(action);
        c.setMentorResolutionNote(resolutionNote);
        c.setReplacementUserId(replacementId);
        c.setReplacementUserName(replacementName);
        c.setReplacementUserEmail(replacementEmail);
        c.setMentorRespondedAt(OffsetDateTime.now(ZoneOffset.UTC));
        c.setExecutionError(null);
        c.setStatus(InternComplaint.STATUS_PENDING_STAFF_APPROVAL);

        String mentorName = resolveUserDisplayName(mentorId, mentorNameHint != null ? mentorNameHint : c.getMentorName(), "Mentor");
        InternComplaint saved = complaintRepository.save(c);
        appendHistory(saved.getId(), nextRound, "MENTOR_PROPOSED_RESOLUTION",
                mentorId, "MENTOR", mentorName, prev, saved.getStatus(),
                action, replacementId, displayName(replacementName, replacementEmail),
                resolutionNote, null);

        UUID savedId = saved.getId();
        String violatingLabel = displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail());
        String repDisplay = replacementId != null ? displayName(replacementName, replacementEmail) : null;
        runAfterCommit(() -> notifyReviewers(
                "Mentor đã gửi phương án xử lý khiếu nại học viên (Vòng " + nextRound + ")",
                mentorName + " đề xuất phương án \"" + actionLabel(action) + "\" cho học viên "
                        + violatingLabel
                        + (repDisplay != null ? " (thay thế bằng " + repDisplay + ")" : "")
                        + ". Vui lòng kiểm tra và phê duyệt thực thi.",
                "/staff/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_MENTOR_PROPOSED", "complaintId", savedId.toString(), "round", nextRound)
        ));

        return toResponse(saved);
    }

    @Transactional
    public InternComplaintResponse staffResolutionDecision(
            UUID complaintId,
            UUID staffId,
            String actorRole,
            String staffNameHint,
            StaffStep2DecisionRequest request
    ) {
        InternComplaint c = loadComplaint(complaintId);
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String defaultActorName = "ADMIN".equals(normRole) ? "Quản trị viên" : "Cán bộ vận hành";
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String staffName = resolveUserDisplayName(staffId, staffNameHint, defaultActorName);

        String confirmedViolation = validateViolationType(request.confirmedViolationType(), false);
        if (confirmedViolation != null) {
            c.setConfirmedViolationType(confirmedViolation);
        }

        if ("REJECT_FOR_REVISION".equals(decision)) {
            if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(c.getStatus())
                    && !InternComplaint.STATUS_EXECUTION_FAILED.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể trả lại phương án khi đơn đang chờ duyệt phương án hoặc lỗi thực thi");
            }
            String rejectionReason = trimToNull(request.rejectionReason());
            if (rejectionReason == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do từ chối phương án của Mentor");
            }
            String suggestion = trimToNull(request.suggestion());
            String prev = c.getStatus();

            c.setStaffApproverId(staffId);
            c.setStaffRejectionReason(rejectionReason);
            c.setStaffSuggestion(suggestion);
            c.setExecutionError(null);
            c.setStatus(InternComplaint.STATUS_REVISION_REQUIRED);

            InternComplaint saved = complaintRepository.save(c);
            if (InternComplaint.STATUS_EXECUTION_FAILED.equals(prev)) {
                UUID cid = saved.getId();
                runAfterCommit(() -> jobServiceClient.compensateComplaintAction(cid, staffId, rejectionReason));
            }
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_REQUESTED_REVISION",
                    staffId, normRole, staffName, prev, saved.getStatus(),
                    saved.getProposedAction(), saved.getReplacementUserId(),
                    displayName(saved.getReplacementUserName(), saved.getReplacementUserEmail()),
                    rejectionReason, suggestion);

            StringBuilder body = new StringBuilder();
            body.append("Staff đã từ chối phương án xử lý khiếu nại học viên ")
                    .append(displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail()))
                    .append(" (Vòng ").append(saved.getRevisionRound()).append("). ")
                    .append("Lý do: ").append(rejectionReason);
            if (suggestion != null) {
                body.append(" | Đề xuất từ Staff: ").append(suggestion);
            }
            body.append(". Vui lòng cập nhật và gửi lại phương án mới.");

            UUID savedId = saved.getId();
            UUID mentorUserId = saved.getMentorId();
            int round = saved.getRevisionRound();
            String bodyText = body.toString();
            runAfterCommit(() -> notificationClient.sendInAppNotification(
                    mentorUserId,
                    "Phương án xử lý khiếu nại cần chỉnh sửa lại",
                    bodyText,
                    "/mentor/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REVISION_REQUIRED", "complaintId", savedId.toString(), "round", round)
            ));
            return toResponse(saved);
        }

        if ("APPROVE_AND_EXECUTE".equals(decision)) {
            if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt phương án");
            }
            c.setStaffApproverId(staffId);
            c.setStaffApprovalNote(trimToNull(request.approvalNote()));
            return executeAndFinalize(c, staffId, normRole, staffName, trimToNull(request.approvalNote()));
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ (APPROVE_AND_EXECUTE hoặc REJECT_FOR_REVISION)");
    }

    @Transactional
    public InternComplaintResponse retryExecution(UUID complaintId, UUID staffId, String actorRole, String staffNameHint) {
        InternComplaint c = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể thử thực thi lại khi đơn đang ở trạng thái Lỗi thực thi");
        }
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String defaultActorName = "ADMIN".equals(normRole) ? "Quản trị viên" : "Cán bộ vận hành";
        String staffName = resolveUserDisplayName(staffId, staffNameHint, defaultActorName);
        return executeAndFinalize(c, staffId, normRole, staffName, "Thử thực thi lại sau lỗi đồng bộ");
    }

    @Transactional
    public InternComplaintResponse cancelComplaint(
            UUID complaintId,
            UUID actorId,
            String actorRole,
            UUID actorCompanyId,
            String actorNameHint,
            String reason
    ) {
        InternComplaint c = loadComplaint(complaintId);
        if (TERMINAL_STATUSES.contains(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đã ở trạng thái kết thúc, không thể hủy");
        }
        String normRole = normalizeRole(actorRole);
        if ("HR".equals(normRole)) {
            if (actorCompanyId == null || !actorCompanyId.equals(c.getCompanyId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền hủy đơn khiếu nại này");
            }
            if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "HR chỉ có thể hủy đơn khi đơn đang Chờ Staff duyệt vòng 1");
            }
        } else if (!"STAFF".equals(normRole) && !"ADMIN".equals(normRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền hủy đơn khiếu nại");
        }

        String prev = c.getStatus();
        String safeReason = trimToNull(reason) != null ? reason.trim() : "Đơn khiếu nại đã được hủy";
        String actorName = resolveUserDisplayName(actorId, actorNameHint, normRole);
        c.setStatus(InternComplaint.STATUS_CANCELLED);
        c.setExecutionError(null);
        InternComplaint saved = complaintRepository.save(c);
        if (InternComplaint.STATUS_EXECUTION_FAILED.equals(prev)) {
            UUID cid = saved.getId();
            runAfterCommit(() -> jobServiceClient.compensateComplaintAction(cid, actorId, safeReason));
        }
        appendHistory(saved.getId(), saved.getRevisionRound(), "CANCELLED",
                actorId, normRole, actorName, prev, saved.getStatus(), null, null, null, safeReason, null);

        UUID savedId = saved.getId();
        UUID hrUserId = saved.getHrUserId();
        UUID mentorUserId = saved.getMentorId();
        String companyName = saved.getCompanyName();
        String violatingLabel = displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail());
        runAfterCommit(() -> {
            if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
                notificationClient.sendInAppNotification(
                        hrUserId,
                        "Đơn khiếu nại học viên đã được đóng/hủy",
                        "Đơn khiếu nại đối với học viên " + violatingLabel
                                + " đã được Staff hủy với lý do: " + safeReason,
                        "/hr/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", savedId.toString())
                );
                if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(prev)) {
                    notificationClient.sendInAppNotification(
                            mentorUserId,
                            "Đơn khiếu nại học viên đã được hủy",
                            "Đơn khiếu nại học viên " + violatingLabel
                                    + " đã được Staff hủy: " + safeReason,
                            "/mentor/intern-complaints",
                            Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", savedId.toString())
                    );
                }
            } else if ("HR".equals(normRole)) {
                notifyReviewers(
                        "HR đã hủy đơn khiếu nại học viên",
                        actorName + " (" + companyName + ") đã hủy đơn khiếu nại học viên "
                                + violatingLabel
                                + ". Lý do: " + safeReason,
                        "/staff/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_CANCELLED_BY_HR", "complaintId", savedId.toString())
                );
            }
        });
        return toResponse(saved);
    }

    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForHr(UUID companyId, String statusFilter, UUID jobIdFilter, int page, int size) {
        if (companyId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn doanh nghiệp");
        }
        return queryPaged(statusFilter, companyId, jobIdFilter, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForStaff(String statusFilter, UUID companyIdFilter, UUID jobIdFilter, int page, int size) {
        return queryPaged(statusFilter, companyIdFilter, jobIdFilter, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForMentor(UUID mentorId, String statusFilter, int page, int size) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản Mentor");
        }
        return queryPaged(statusFilter, null, null, mentorId, page, size);
    }

    private PageData<InternComplaintResponse> queryPaged(
            String statusFilter,
            UUID companyIdFilter,
            UUID jobIdFilter,
            UUID mentorIdFilter,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String normStatus = statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter.trim())
                ? statusFilter.trim().toUpperCase(Locale.ROOT)
                : null;

        Specification<InternComplaint> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (normStatus != null) {
                predicates.add(cb.equal(cb.upper(root.get("status")), normStatus));
            }
            if (companyIdFilter != null) {
                predicates.add(cb.equal(root.get("companyId"), companyIdFilter));
            }
            if (jobIdFilter != null) {
                predicates.add(cb.equal(root.get("jobId"), jobIdFilter));
            }
            if (mentorIdFilter != null) {
                predicates.add(cb.equal(root.get("mentorId"), mentorIdFilter));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt"));
        Page<InternComplaint> paged = complaintRepository.findAll(spec, pageable);
        List<InternComplaintResponse> items = toResponses(paged.getContent());
        return new PageData<>(
                items,
                new PageData.PaginationInfo(
                        paged.getNumber(),
                        paged.getSize(),
                        paged.getTotalElements(),
                        paged.getTotalPages(),
                        paged.isFirst(),
                        paged.isLast(),
                        paged.hasNext(),
                        paged.hasPrevious()
                )
        );
    }

    @Transactional(readOnly = true)
    public InternComplaintResponse getDetail(UUID complaintId, UUID actorId, String actorRole, UUID actorCompanyId) {
        InternComplaint c = loadComplaint(complaintId);
        String role = normalizeRole(actorRole);
        if ("STAFF".equals(role) || "ADMIN".equals(role)) {
            return toResponse(c);
        }
        if ("HR".equals(role) && actorCompanyId != null && actorCompanyId.equals(c.getCompanyId())) {
            return toResponse(c);
        }
        if ("MENTOR".equals(role) && actorId != null && actorId.equals(c.getMentorId())) {
            return toResponse(c);
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem đơn khiếu nại này");
    }

    private InternComplaintResponse executeAndFinalize(
            InternComplaint c,
            UUID staffId,
            String actorRole,
            String staffName,
            String approvalNote
    ) {
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String effectiveViolation = c.getEffectiveViolationType();
        String prevStatus = c.getStatus();

        JobServiceClient.ExecutionOutcome outcome = jobServiceClient.executeComplaintAction(
                c.getJobId(),
                new JobServiceClient.ExecuteComplaintActionPayload(
                        c.getId(),
                        c.getProposedAction(),
                        effectiveViolation,
                        c.getViolatingUserId(),
                        c.getReplacementUserId(),
                        staffId,
                        "[" + violationLabel(effectiveViolation) + "] " + c.getTitle()
                                + (approvalNote != null ? " — " + approvalNote : "")
                )
        );

        // Non-retryable 4xx business conflict: do NOT trap in EXECUTION_FAILED
        if (outcome.businessConflict()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Không thể thực thi phương án do xung đột nghiệp vụ: " + outcome.errorMessage()
                            + ". Vui lòng đẩy lại Mentor chọn phương án khác hoặc hủy đơn.");
        }

        // Retryable 5xx / network / PARTIAL_FAILED
        if (outcome.retryableFailure() || !outcome.synced()) {
            c.setStatus(InternComplaint.STATUS_EXECUTION_FAILED);
            c.setExecutionError(outcome.errorMessage());
            InternComplaint failed = complaintRepository.save(c);
            appendHistory(failed.getId(), failed.getRevisionRound(), "EXECUTION_FAILED",
                    staffId, normRole, staffName, prevStatus, failed.getStatus(),
                    failed.getProposedAction(), failed.getReplacementUserId(),
                    displayName(failed.getReplacementUserName(), failed.getReplacementUserEmail()),
                    outcome.errorMessage(), null);
            return toResponse(failed);
        }

        // Execution succeeded -> finalize, audit, and send 2 MANDATORY notifications (HR + Mentor)
        if (outcome.replacementCandidateName() != null && !outcome.replacementCandidateName().isBlank()) {
            c.setReplacementUserName(outcome.replacementCandidateName());
        }
        if (outcome.replacementCandidateEmail() != null && !outcome.replacementCandidateEmail().isBlank()) {
            c.setReplacementUserEmail(outcome.replacementCandidateEmail());
        }
        c.setStatus(InternComplaint.STATUS_EXECUTED);
        c.setExecutedAt(OffsetDateTime.now(ZoneOffset.UTC));
        c.setExecutionError(null);
        InternComplaint executed = complaintRepository.save(c);

        appendHistory(executed.getId(), executed.getRevisionRound(), "STAFF_APPROVED_AND_EXECUTED",
                staffId, normRole, staffName, prevStatus, executed.getStatus(),
                executed.getProposedAction(), executed.getReplacementUserId(),
                displayName(executed.getReplacementUserName(), executed.getReplacementUserEmail()),
                approvalNote != null ? approvalNote : "Đã phê duyệt và thực thi thành công", null);

        Map<String, Object> auditDetail = new LinkedHashMap<>();
        auditDetail.put("complaintId", executed.getId().toString());
        auditDetail.put("jobId", executed.getJobId().toString());
        auditDetail.put("iocBatchId", executed.getIocBatchId());
        auditDetail.put("violatingUserId", executed.getViolatingUserId().toString());
        auditDetail.put("violationType", effectiveViolation);
        auditDetail.put("proposedAction", executed.getProposedAction());
        auditDetail.put("appliedRestrictionType", outcome.appliedRestrictionType() != null ? outcome.appliedRestrictionType() : "NONE");
        if (executed.getReplacementUserId() != null) {
            auditDetail.put("replacementUserId", executed.getReplacementUserId().toString());
        }

        UUID executedId = executed.getId();
        UUID hrUserId = executed.getHrUserId();
        UUID mentorUserId = executed.getMentorId();
        UUID violatingUserId = executed.getViolatingUserId();
        UUID replacementUserId = executed.getReplacementUserId();
        UUID jobId = executed.getJobId();
        String jobTitle = executed.getJobTitle();
        String companyName = executed.getCompanyName();
        String batchId = executed.getIocBatchId();
        String proposedAction = executed.getProposedAction();
        String internLabel = displayName(executed.getViolatingUserName(), executed.getViolatingUserEmail());
        String actionText = actionLabel(proposedAction);
        String replacementText = replacementUserId != null
                ? " | Học viên thay thế: " + displayName(executed.getReplacementUserName(), executed.getReplacementUserEmail())
                : "";
        String severityNote = restrictionSummaryText(proposedAction, effectiveViolation, batchId);

        runAfterCommit(() -> {
            auditEventClient.emitAdminAction("INTERN_COMPLAINT_EXECUTED", "INTERN_COMPLAINT", executedId, staffId, auditDetail);

            // Mandatory Notification #1: HR
            notificationClient.sendInAppNotification(
                    hrUserId,
                    "Khiếu nại học viên vi phạm đã được giải quyết & thực thi",
                    "Đơn khiếu nại học viên " + internLabel + " trên JD \"" + jobTitle
                            + "\" đã được Staff phê duyệt và thực thi. Mức độ: " + violationLabel(effectiveViolation)
                            + " | Phương án: " + actionText + replacementText + severityNote,
                    "/hr/intern-complaints",
                    Map.of(
                            "kind", "INTERN_COMPLAINT_EXECUTED_HR",
                            "complaintId", executedId.toString(),
                            "jobId", jobId.toString(),
                            "action", proposedAction
                    )
            );

            // Mandatory Notification #2: Mentor
            notificationClient.sendInAppNotification(
                    mentorUserId,
                    "Phương án xử lý khiếu nại của bạn đã được duyệt & thực thi",
                    "Staff đã phê duyệt và thực thi phương án \"" + actionText + "\" đối với học viên "
                            + internLabel + " trên JD \"" + jobTitle + "\"" + replacementText
                            + ". Danh sách thực tập IOC đã được cập nhật đồng bộ.",
                    "/mentor/intern-complaints",
                    Map.of(
                            "kind", "INTERN_COMPLAINT_EXECUTED_MENTOR",
                            "complaintId", executedId.toString(),
                            "jobId", jobId.toString(),
                            "action", proposedAction
                    )
            );

            // Notification #3: Violating Candidate
            if (violatingUserId != null) {
                boolean kept = InternComplaint.ACTION_KEEP_INTERN.equals(proposedAction);
                String candTitle = kept
                        ? "Kết quả xử lý khiếu nại thực tập IOC"
                        : "Thông báo quyết định kỷ luật & gỡ khỏi đợt thực tập IOC";
                String candBody = kept
                        ? "Đơn khiếu nại liên quan đến quá trình thực tập của bạn tại JD \"" + jobTitle
                                + "\" (" + companyName + ") đã được xem xét và bạn tiếp tục tham gia đợt thực tập."
                        : "Bạn đã bị gỡ khỏi JD thực tập nội bộ \"" + jobTitle + "\" tại "
                                + companyName + " (Đợt " + batchId
                                + ") do " + violationLabel(effectiveViolation) + "." + severityNote;
                notificationClient.sendInAppNotification(
                        violatingUserId,
                        candTitle,
                        candBody,
                        "/profile/internships",
                        Map.of(
                                "kind", "INTERN_COMPLAINT_EXECUTED_CANDIDATE",
                                "complaintId", executedId.toString(),
                                "jobId", jobId.toString(),
                                "action", proposedAction
                        )
                );
            }

            // Notification #4: Replacement Candidate (when REMOVE_AND_REPLACE)
            if (InternComplaint.ACTION_REMOVE_AND_REPLACE.equals(proposedAction)
                    && replacementUserId != null) {
                notificationClient.sendInAppNotification(
                        replacementUserId,
                        "Bạn đã được bổ sung vào đợt thực tập nội bộ IOC",
                        "Bạn vừa được Mentor và Cán bộ vận hành bổ sung tham gia JD thực tập nội bộ \""
                                + jobTitle + "\" tại " + companyName
                                + " (Đợt " + batchId + ").",
                        "/profile/internships",
                        Map.of(
                                "kind", "INTERN_COMPLAINT_REPLACEMENT_ENROLLED",
                                "complaintId", executedId.toString(),
                                "jobId", jobId.toString()
                        )
                );
            }
        });

        return toResponse(executed);
    }

    private List<InternComplaintResponse> toResponses(List<InternComplaint> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = rows.stream().map(InternComplaint::getId).filter(Objects::nonNull).toList();
        Map<UUID, List<InternComplaintHistoryItem>> historiesByComplaint = new HashMap<>();
        if (!ids.isEmpty()) {
            for (InternComplaintHistory h : historyRepository.findByComplaintIdInOrderByCreatedAtAsc(ids)) {
                historiesByComplaint
                        .computeIfAbsent(h.getComplaintId(), ignored -> new ArrayList<>())
                        .add(toHistoryItem(h));
            }
        }
        return rows.stream()
                .map(c -> toResponse(c, historiesByComplaint.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    private InternComplaint loadComplaint(UUID id) {
        return complaintRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn khiếu nại học viên"));
    }

    private void appendHistory(
            UUID complaintId, int roundNo, String eventType,
            UUID actorId, String actorRole, String actorName,
            String fromStatus, String toStatus,
            String proposedAction, UUID replacementUserId, String replacementUserName,
            String reason, String suggestion) {
        InternComplaintHistory h = new InternComplaintHistory();
        h.setComplaintId(complaintId);
        h.setRoundNo(roundNo);
        h.setEventType(eventType);
        h.setActorId(actorId);
        h.setActorRole(actorRole);
        h.setActorName(actorName);
        h.setFromStatus(fromStatus);
        h.setToStatus(toStatus);
        h.setProposedAction(proposedAction);
        h.setReplacementUserId(replacementUserId);
        h.setReplacementUserName(replacementUserName);
        h.setReason(reason);
        h.setSuggestion(suggestion);
        historyRepository.save(h);
    }

    private void notifyReviewers(String title, String body, String actionUrl, Map<String, Object> metadata) {
        for (UUID reviewerId : authServiceClient.listReviewerIds()) {
            if (reviewerId != null) {
                notificationClient.sendInAppNotification(reviewerId, title, body, actionUrl, metadata);
            }
        }
    }

    private String resolveUserDisplayName(UUID userId, String hint, String fallback) {
        if (hint != null && !hint.isBlank()) return hint.trim();
        if (userId != null) {
            var summary = authServiceClient.findById(userId).orElse(null);
            if (summary != null) {
                if (summary.fullName() != null && !summary.fullName().isBlank()) return summary.fullName().trim();
                if (summary.email() != null && !summary.email().isBlank()) return summary.email().trim();
            }
        }
        return fallback;
    }

    private InternComplaintResponse toResponse(InternComplaint c) {
        List<InternComplaintHistoryItem> histories = historyRepository
                .findByComplaintIdOrderByCreatedAtAsc(c.getId())
                .stream()
                .map(this::toHistoryItem)
                .toList();
        return toResponse(c, histories);
    }

    private InternComplaintHistoryItem toHistoryItem(InternComplaintHistory h) {
        return new InternComplaintHistoryItem(
                h.getId(), h.getRoundNo(), h.getEventType(), h.getActorId(), h.getActorRole(),
                h.getActorName(), h.getFromStatus(), h.getToStatus(), h.getProposedAction(),
                h.getReplacementUserId(), h.getReplacementUserName(), h.getReason(),
                h.getSuggestion(), h.getCreatedAt());
    }

    private InternComplaintResponse toResponse(InternComplaint c, List<InternComplaintHistoryItem> histories) {

        return new InternComplaintResponse(
                c.getId(),
                c.getJobId(),
                c.getJobTitle(),
                c.getCompanyId(),
                c.getCompanyName(),
                c.getIocBatchId(),
                c.getIocBatchName(),
                c.getHrUserId(),
                c.getHrName(),
                c.getViolatingUserId(),
                c.getViolatingUserName(),
                c.getViolatingUserEmail(),
                c.getMentorId(),
                c.getMentorName(),
                c.getMentorEmail(),
                c.getViolationType(),
                c.getConfirmedViolationType(),
                c.getEffectiveViolationType(),
                c.getTitle(),
                c.getDescription(),
                c.getEvidenceNote(),
                c.getStatus(),
                c.getRevisionRound(),
                c.getStaffReviewerId(),
                c.getStaffReviewNote(),
                c.getStaffReviewedAt(),
                c.getProposedAction(),
                c.getMentorResolutionNote(),
                c.getReplacementUserId(),
                c.getReplacementUserName(),
                c.getReplacementUserEmail(),
                c.getMentorRespondedAt(),
                c.getStaffApproverId(),
                c.getStaffRejectionReason(),
                c.getStaffSuggestion(),
                c.getStaffApprovalNote(),
                c.getExecutedAt(),
                c.getExecutionError(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                histories
        );
    }

    private static String validateViolationType(String raw, boolean required) {
        if (raw == null || raw.isBlank()) {
            if (required) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Vui lòng chọn mức độ vi phạm (POLICY_VIOLATION, SERIOUS_VIOLATION, ETHICS_VIOLATION)");
            }
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_VIOLATION_TYPES.contains(norm)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mức độ vi phạm không hợp lệ: " + raw + " (chỉ chấp nhận POLICY_VIOLATION, SERIOUS_VIOLATION, ETHICS_VIOLATION)");
        }
        return norm;
    }

    private static String normalizeRole(String role) {
        if (role == null) return "";
        String r = role.trim().toUpperCase(Locale.ROOT);
        return r.startsWith("ROLE_") ? r.substring(5) : r;
    }

    private static String normalizeStaffOrAdminRole(String role) {
        String norm = normalizeRole(role);
        return "ADMIN".equals(norm) ? "ADMIN" : "STAFF";
    }

    private static String trimToNull(String val) {
        if (val == null || val.isBlank()) return null;
        return val.trim();
    }

    private static String displayName(String name, String email) {
        if (name != null && !name.isBlank()) return name.trim();
        if (email != null && !email.isBlank()) return email.trim();
        return "Học viên";
    }

    private static String violationLabel(String type) {
        if (InternComplaint.VIOLATION_ETHICS.equals(type)) return "Vi phạm đạo đức nghề nghiệp";
        if (InternComplaint.VIOLATION_SERIOUS.equals(type)) return "Vi phạm nghiêm trọng";
        return "Vi phạm nội quy";
    }

    private static String actionLabel(String action) {
        if (InternComplaint.ACTION_REMOVE_AND_REPLACE.equals(action)) return "Loại bỏ & Thay thế học viên mới";
        if (InternComplaint.ACTION_REMOVE_ONLY.equals(action)) return "Loại bỏ học viên vi phạm";
        if (InternComplaint.ACTION_KEEP_INTERN.equals(action)) return "Giữ lại học viên & giải trình";
        return action != null ? action : "";
    }

    private static String restrictionSummaryText(String action, String violationType, String batchId) {
        if (InternComplaint.ACTION_KEEP_INTERN.equals(action)) return "";
        if (InternComplaint.VIOLATION_ETHICS.equals(violationType)) {
            return " | Đã thu hồi quyền tham gia thực tập nội bộ toàn hệ thống.";
        }
        if (InternComplaint.VIOLATION_SERIOUS.equals(violationType)) {
            return " | Đã đình chỉ quyền thực tập nội bộ trong đợt " + batchId + ".";
        }
        return " | Học viên vẫn giữ quyền tham gia các đợt/JD nội bộ khác.";
    }
}
