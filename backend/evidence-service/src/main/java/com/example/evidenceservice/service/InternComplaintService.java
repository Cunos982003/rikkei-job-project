package com.example.evidenceservice.service;

import com.example.evidenceservice.dto.InternComplaintDtos.*;
import com.example.evidenceservice.entity.InternComplaint;
import com.example.evidenceservice.entity.InternComplaintHistory;
import com.example.evidenceservice.repository.InternComplaintHistoryRepository;
import com.example.evidenceservice.repository.InternComplaintRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

    private final InternComplaintRepository complaintRepository;
    private final InternComplaintHistoryRepository historyRepository;
    private final JobServiceClient jobServiceClient;
    private final AuthServiceClient authServiceClient;
    private final NotificationClient notificationClient;
    private final AuditEventClient auditEventClient;

    @Transactional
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

        notifyReviewers(
                "Có đơn khiếu nại học viên vi phạm mới từ HR",
                saved.getCompanyName() + " vừa gửi khiếu nại (" + violationLabel(violationType) + ") đối với học viên "
                        + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                        + " tại JD \"" + saved.getJobTitle() + "\".",
                "/staff/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_CREATED", "complaintId", saved.getId().toString())
        );

        return toResponse(saved);
    }

    @Transactional
    public InternComplaintResponse staffReviewStep1(
            UUID complaintId,
            UUID staffId,
            String staffNameHint,
            StaffStep1ReviewRequest request
    ) {
        InternComplaint c = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt vòng 1");
        }
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String note = trimToNull(request.note());
        String staffName = resolveUserDisplayName(staffId, staffNameHint, "Cán bộ vận hành");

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
                    staffId, "STAFF", staffName, prev, saved.getStatus(), null, null, null, note, null);

            notificationClient.sendInAppNotification(
                    saved.getHrUserId(),
                    "Đơn khiếu nại học viên không được phê duyệt",
                    "Cán bộ vận hành đã từ chối khiếu nại về học viên "
                            + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                            + " với lý do: " + note,
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REJECTED", "complaintId", saved.getId().toString())
            );
            return toResponse(saved);
        }

        if ("APPROVE_TO_MENTOR".equals(decision)) {
            String prev = c.getStatus();
            c.setStatus(InternComplaint.STATUS_ASSIGNED_TO_MENTOR);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_FORWARDED_TO_MENTOR",
                    staffId, "STAFF", staffName, prev, saved.getStatus(), null, null, null,
                    note != null ? note : "Đã duyệt và chuyển tiếp cho Mentor trực tiếp phụ trách", null);

            notificationClient.sendInAppNotification(
                    saved.getMentorId(),
                    "Có đơn khiếu nại học viên vi phạm cần bạn xử lý",
                    "Staff đã duyệt đơn khiếu nại từ " + saved.getCompanyName()
                            + " (" + violationLabel(saved.getEffectiveViolationType()) + ") đối với học viên "
                            + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                            + " trên JD \"" + saved.getJobTitle() + "\". Vui lòng đề xuất phương án xử lý.",
                    "/mentor/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_ASSIGNED_MENTOR", "complaintId", saved.getId().toString())
            );
            if (saved.getHrUserId() != null) {
                notificationClient.sendInAppNotification(
                        saved.getHrUserId(),
                        "Đơn khiếu nại đã được Staff duyệt và chuyển Mentor xử lý",
                        "Cán bộ vận hành đã tiếp nhận khiếu nại đối với học viên "
                                + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                                + " và chuyển tới Mentor "
                                + displayName(saved.getMentorName(), saved.getMentorEmail()) + " đề xuất phương án.",
                        "/hr/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_FORWARDED_HR", "complaintId", saved.getId().toString())
                );
            }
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
            var repSummary = authServiceClient.findById(replacementId).orElse(null);
            if (repSummary != null) {
                replacementName = repSummary.fullName();
                replacementEmail = repSummary.email();
            }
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

        notifyReviewers(
                "Mentor đã gửi phương án xử lý khiếu nại học viên (Vòng " + nextRound + ")",
                mentorName + " đề xuất phương án \"" + actionLabel(action) + "\" cho học viên "
                        + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                        + (replacementId != null ? " (thay thế bằng " + displayName(replacementName, replacementEmail) + ")" : "")
                        + ". Vui lòng kiểm tra và phê duyệt thực thi.",
                "/staff/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_MENTOR_PROPOSED", "complaintId", saved.getId().toString(), "round", nextRound)
        );

        return toResponse(saved);
    }

    @Transactional
    public InternComplaintResponse staffResolutionDecision(
            UUID complaintId,
            UUID staffId,
            String staffNameHint,
            StaffStep2DecisionRequest request
    ) {
        InternComplaint c = loadComplaint(complaintId);
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String staffName = resolveUserDisplayName(staffId, staffNameHint, "Cán bộ vận hành");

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
                    staffId, "STAFF", staffName, prev, saved.getStatus(),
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

            notificationClient.sendInAppNotification(
                    saved.getMentorId(),
                    "Phương án xử lý khiếu nại cần chỉnh sửa lại",
                    body.toString(),
                    "/mentor/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REVISION_REQUIRED", "complaintId", saved.getId().toString(), "round", saved.getRevisionRound())
            );
            return toResponse(saved);
        }

        if ("APPROVE_AND_EXECUTE".equals(decision)) {
            if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt phương án");
            }
            c.setStaffApproverId(staffId);
            c.setStaffApprovalNote(trimToNull(request.approvalNote()));
            return executeAndFinalize(c, staffId, staffName, trimToNull(request.approvalNote()));
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ (APPROVE_AND_EXECUTE hoặc REJECT_FOR_REVISION)");
    }

    @Transactional
    public InternComplaintResponse retryExecution(UUID complaintId, UUID staffId, String staffNameHint) {
        InternComplaint c = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể thử thực thi lại khi đơn đang ở trạng thái Lỗi thực thi");
        }
        String staffName = resolveUserDisplayName(staffId, staffNameHint, "Cán bộ vận hành");
        return executeAndFinalize(c, staffId, staffName, "Thử thực thi lại sau lỗi đồng bộ");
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

        if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
            notificationClient.sendInAppNotification(
                    saved.getHrUserId(),
                    "Đơn khiếu nại học viên đã được đóng/hủy",
                    "Đơn khiếu nại đối với học viên " + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                            + " đã được Staff hủy với lý do: " + safeReason,
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", saved.getId().toString())
            );
            if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(prev)) {
                notificationClient.sendInAppNotification(
                        saved.getMentorId(),
                        "Đơn khiếu nại học viên đã được hủy",
                        "Đơn khiếu nại học viên " + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                                + " đã được Staff hủy: " + safeReason,
                        "/mentor/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", saved.getId().toString())
                );
            }
        } else if ("HR".equals(normRole)) {
            notifyReviewers(
                    "HR đã hủy đơn khiếu nại học viên",
                    actorName + " (" + saved.getCompanyName() + ") đã hủy đơn khiếu nại học viên "
                            + displayName(saved.getViolatingUserName(), saved.getViolatingUserEmail())
                            + ". Lý do: " + safeReason,
                    "/staff/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_CANCELLED_BY_HR", "complaintId", saved.getId().toString())
            );
        }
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
    public List<InternComplaintResponse> listForHr(UUID companyId, String statusFilter, UUID jobIdFilter) {
        if (companyId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn doanh nghiệp");
        }
        List<InternComplaint> rows = jobIdFilter != null
                ? complaintRepository.findByCompanyIdAndJobIdOrderByUpdatedAtDesc(companyId, jobIdFilter)
                : complaintRepository.findByCompanyIdOrderByUpdatedAtDesc(companyId);
        return filterAndMap(rows, statusFilter, null, null);
    }

    @Transactional(readOnly = true)
    public List<InternComplaintResponse> listForStaff(String statusFilter, UUID companyIdFilter, UUID jobIdFilter) {
        List<InternComplaint> rows = complaintRepository.findAllByOrderByUpdatedAtDesc();
        return filterAndMap(rows, statusFilter, companyIdFilter, jobIdFilter);
    }

    @Transactional(readOnly = true)
    public List<InternComplaintResponse> listForMentor(UUID mentorId, String statusFilter) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản Mentor");
        }
        List<InternComplaint> rows = complaintRepository.findByMentorIdOrderByUpdatedAtDesc(mentorId);
        return filterAndMap(rows, statusFilter, null, null);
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
            String staffName,
            String approvalNote
    ) {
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
                    staffId, "STAFF", staffName, prevStatus, failed.getStatus(),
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
                staffId, "STAFF", staffName, prevStatus, executed.getStatus(),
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
        auditEventClient.emitAdminAction("INTERN_COMPLAINT_EXECUTED", "INTERN_COMPLAINT", executed.getId(), staffId, auditDetail);

        String internLabel = displayName(executed.getViolatingUserName(), executed.getViolatingUserEmail());
        String actionText = actionLabel(executed.getProposedAction());
        String replacementText = executed.getReplacementUserId() != null
                ? " | Học viên thay thế: " + displayName(executed.getReplacementUserName(), executed.getReplacementUserEmail())
                : "";
        String severityNote = restrictionSummaryText(executed.getProposedAction(), effectiveViolation, executed.getIocBatchId());

        // Mandatory Notification #1: HR
        notificationClient.sendInAppNotification(
                executed.getHrUserId(),
                "Khiếu nại học viên vi phạm đã được giải quyết & thực thi",
                "Đơn khiếu nại học viên " + internLabel + " trên JD \"" + executed.getJobTitle()
                        + "\" đã được Staff phê duyệt và thực thi. Mức độ: " + violationLabel(effectiveViolation)
                        + " | Phương án: " + actionText + replacementText + severityNote,
                "/hr/intern-complaints",
                Map.of(
                        "kind", "INTERN_COMPLAINT_EXECUTED_HR",
                        "complaintId", executed.getId().toString(),
                        "jobId", executed.getJobId().toString(),
                        "action", executed.getProposedAction()
                )
        );

        // Mandatory Notification #2: Mentor
        notificationClient.sendInAppNotification(
                executed.getMentorId(),
                "Phương án xử lý khiếu nại của bạn đã được duyệt & thực thi",
                "Staff đã phê duyệt và thực thi phương án \"" + actionText + "\" đối với học viên "
                        + internLabel + " trên JD \"" + executed.getJobTitle() + "\"" + replacementText
                        + ". Danh sách thực tập IOC đã được cập nhật đồng bộ.",
                "/mentor/intern-complaints",
                Map.of(
                        "kind", "INTERN_COMPLAINT_EXECUTED_MENTOR",
                        "complaintId", executed.getId().toString(),
                        "jobId", executed.getJobId().toString(),
                        "action", executed.getProposedAction()
                )
        );

        // Notification #3: Violating Candidate
        if (executed.getViolatingUserId() != null) {
            boolean kept = InternComplaint.ACTION_KEEP_INTERN.equals(executed.getProposedAction());
            String candTitle = kept
                    ? "Kết quả xử lý khiếu nại thực tập IOC"
                    : "Thông báo quyết định kỷ luật & gỡ khỏi đợt thực tập IOC";
            String candBody = kept
                    ? "Đơn khiếu nại liên quan đến quá trình thực tập của bạn tại JD \"" + executed.getJobTitle()
                            + "\" (" + executed.getCompanyName() + ") đã được xem xét và bạn tiếp tục tham gia đợt thực tập."
                    : "Bạn đã bị gỡ khỏi JD thực tập nội bộ \"" + executed.getJobTitle() + "\" tại "
                            + executed.getCompanyName() + " (Đợt " + executed.getIocBatchId()
                            + ") do " + violationLabel(effectiveViolation) + "." + severityNote;
            notificationClient.sendInAppNotification(
                    executed.getViolatingUserId(),
                    candTitle,
                    candBody,
                    "/profile/internships",
                    Map.of(
                            "kind", "INTERN_COMPLAINT_EXECUTED_CANDIDATE",
                            "complaintId", executed.getId().toString(),
                            "jobId", executed.getJobId().toString(),
                            "action", executed.getProposedAction()
                    )
            );
        }

        // Notification #4: Replacement Candidate (when REMOVE_AND_REPLACE)
        if (InternComplaint.ACTION_REMOVE_AND_REPLACE.equals(executed.getProposedAction())
                && executed.getReplacementUserId() != null) {
            notificationClient.sendInAppNotification(
                    executed.getReplacementUserId(),
                    "Bạn đã được bổ sung vào đợt thực tập nội bộ IOC",
                    "Bạn vừa được Mentor và Cán bộ vận hành bổ sung tham gia JD thực tập nội bộ \""
                            + executed.getJobTitle() + "\" tại " + executed.getCompanyName()
                            + " (Đợt " + executed.getIocBatchId() + ").",
                    "/profile/internships",
                    Map.of(
                            "kind", "INTERN_COMPLAINT_REPLACEMENT_ENROLLED",
                            "complaintId", executed.getId().toString(),
                            "jobId", executed.getJobId().toString()
                    )
            );
        }

        return toResponse(executed);
    }

    private List<InternComplaintResponse> filterAndMap(
            List<InternComplaint> rows, String statusFilter, UUID companyIdFilter, UUID jobIdFilter) {
        String normStatus = statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter.trim())
                ? statusFilter.trim().toUpperCase(Locale.ROOT)
                : null;
        return rows.stream()
                .filter(c -> normStatus == null || normStatus.equalsIgnoreCase(c.getStatus()))
                .filter(c -> companyIdFilter == null || companyIdFilter.equals(c.getCompanyId()))
                .filter(c -> jobIdFilter == null || jobIdFilter.equals(c.getJobId()))
                .map(this::toResponse)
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
                .map(h -> new InternComplaintHistoryItem(
                        h.getId(), h.getRoundNo(), h.getEventType(), h.getActorId(), h.getActorRole(),
                        h.getActorName(), h.getFromStatus(), h.getToStatus(), h.getProposedAction(),
                        h.getReplacementUserId(), h.getReplacementUserName(), h.getReason(),
                        h.getSuggestion(), h.getCreatedAt()))
                .toList();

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
