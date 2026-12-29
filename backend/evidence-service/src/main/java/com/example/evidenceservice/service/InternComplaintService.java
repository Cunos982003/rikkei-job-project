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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Supplier;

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

    private <T> T executeInTx(Supplier<T> action) {
        return transactionTemplate != null
                ? transactionTemplate.execute(status -> action.get())
                : action.get();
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
        if (ctx.ownerHrId() != null && !ctx.ownerHrId().equals(hrUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp");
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

    public InternComplaintResponse staffReviewStep1(
            UUID complaintId,
            UUID staffId,
            String actorRole,
            String staffNameHint,
            StaffStep1ReviewRequest request
    ) {
        InternComplaint precheck = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(precheck.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt vòng 1");
        }
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String defaultActorName = actorTitle(normRole);
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String note = trimToNull(request.note());
        String confirmedViolation = validateViolationType(request.confirmedViolationType(), false);
        if ("REJECT".equals(decision) && note == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do từ chối đơn khiếu nại");
        }
        if (!"REJECT".equals(decision) && !"APPROVE_TO_MENTOR".equals(decision)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quyết định duyệt không hợp lệ (APPROVE_TO_MENTOR hoặc REJECT)");
        }
        String staffName = resolveUserDisplayName(staffId, staffNameHint, defaultActorName);
        String roleLabel = actorTitle(normRole);

        InternComplaintResponse response = executeInTx(() -> {
            InternComplaint c = loadComplaint(complaintId);
            if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt vòng 1");
            }
            if (confirmedViolation != null) {
                c.setConfirmedViolationType(confirmedViolation);
            }
            c.setStaffReviewerId(staffId);
            c.setStaffReviewNote(note);
            c.setStaffReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));

            String prev = c.getStatus();
            if ("REJECT".equals(decision)) {
                c.setStatus(InternComplaint.STATUS_REJECTED_BY_STAFF);
                InternComplaint saved = complaintRepository.save(c);
                appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_REJECTED_COMPLAINT",
                        staffId, normRole, staffName, prev, saved.getStatus(), null, null, null, note, null);
                return toResponse(saved);
            }

            c.setStatus(InternComplaint.STATUS_ASSIGNED_TO_MENTOR);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_FORWARDED_TO_MENTOR",
                    staffId, normRole, staffName, prev, saved.getStatus(), null, null, null,
                    note != null ? note : "Đã duyệt và chuyển tiếp cho Mentor trực tiếp phụ trách", null);
            return toResponse(saved);
        });

        if ("REJECT".equals(decision)) {
            notificationClient.sendInAppNotification(
                    response.hrUserId(),
                    "Đơn khiếu nại học viên không được phê duyệt",
                    roleLabel + " đã từ chối khiếu nại về học viên "
                            + displayName(response.violatingUserName(), response.violatingUserEmail())
                            + " với lý do: " + note,
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REJECTED", "complaintId", response.id().toString())
            );
            return response;
        }

        notificationClient.sendInAppNotification(
                response.mentorId(),
                "Có đơn khiếu nại học viên vi phạm cần bạn xử lý",
                roleLabel + " đã duyệt đơn khiếu nại từ " + response.companyName()
                        + " (" + violationLabel(response.effectiveViolationType()) + ") đối với học viên "
                        + displayName(response.violatingUserName(), response.violatingUserEmail())
                        + " trên JD \"" + response.jobTitle() + "\". Vui lòng đề xuất phương án xử lý.",
                "/mentor/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_ASSIGNED_MENTOR", "complaintId", response.id().toString())
        );
        if (response.hrUserId() != null) {
            notificationClient.sendInAppNotification(
                    response.hrUserId(),
                    "Đơn khiếu nại đã được duyệt và chuyển Mentor xử lý",
                    roleLabel + " đã tiếp nhận khiếu nại đối với học viên "
                            + displayName(response.violatingUserName(), response.violatingUserEmail())
                            + " và chuyển tới Mentor "
                            + displayName(response.mentorName(), response.mentorEmail()) + " đề xuất phương án.",
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_FORWARDED_HR", "complaintId", response.id().toString())
            );
        }
        return response;
    }

    public InternComplaintResponse mentorProposeResolution(
            UUID complaintId,
            UUID mentorId,
            String mentorNameHint,
            MentorResolutionRequest request
    ) {
        InternComplaint precheck = loadComplaint(complaintId);
        if (mentorId == null || !mentorId.equals(precheck.getMentorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải Mentor quản lý trực tiếp học viên trong đơn khiếu nại này");
        }
        if (!InternComplaint.STATUS_ASSIGNED_TO_MENTOR.equals(precheck.getStatus())
                && !InternComplaint.STATUS_REVISION_REQUIRED.equals(precheck.getStatus())) {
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
            if (replacementId.equals(precheck.getViolatingUserId())) {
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

        String mentorName = resolveUserDisplayName(mentorId, mentorNameHint != null ? mentorNameHint : precheck.getMentorName(), "Mentor");
        final UUID finalReplacementId = replacementId;
        final String finalReplacementName = replacementName;
        final String finalReplacementEmail = replacementEmail;

        InternComplaintResponse response = executeInTx(() -> {
            InternComplaint c = loadComplaint(complaintId);
            if (!mentorId.equals(c.getMentorId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải Mentor quản lý trực tiếp học viên trong đơn khiếu nại này");
            }
            if (!InternComplaint.STATUS_ASSIGNED_TO_MENTOR.equals(c.getStatus())
                    && !InternComplaint.STATUS_REVISION_REQUIRED.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại hiện không chờ Mentor gửi phương án xử lý");
            }

            String prev = c.getStatus();
            int nextRound = c.getRevisionRound() + 1;
            c.setRevisionRound(nextRound);
            c.setProposedAction(action);
            c.setMentorResolutionNote(resolutionNote);
            c.setReplacementUserId(finalReplacementId);
            c.setReplacementUserName(finalReplacementName);
            c.setReplacementUserEmail(finalReplacementEmail);
            c.setMentorRespondedAt(OffsetDateTime.now(ZoneOffset.UTC));
            c.setExecutionError(null);
            c.setStatus(InternComplaint.STATUS_PENDING_STAFF_APPROVAL);

            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), nextRound, "MENTOR_PROPOSED_RESOLUTION",
                    mentorId, "MENTOR", mentorName, prev, saved.getStatus(),
                    action, finalReplacementId, displayName(finalReplacementName, finalReplacementEmail),
                    resolutionNote, null);
            return toResponse(saved);
        });

        String violatingLabel = displayName(response.violatingUserName(), response.violatingUserEmail());
        String repDisplay = response.replacementUserId() != null
                ? displayName(response.replacementUserName(), response.replacementUserEmail())
                : null;
        notifyReviewers(
                "Mentor đã gửi phương án xử lý khiếu nại học viên (Vòng " + response.revisionRound() + ")",
                mentorName + " đề xuất phương án \"" + actionLabel(action) + "\" cho học viên "
                        + violatingLabel
                        + (repDisplay != null ? " (thay thế bằng " + repDisplay + ")" : "")
                        + ". Vui lòng kiểm tra và phê duyệt thực thi.",
                "/staff/intern-complaints",
                Map.of("kind", "INTERN_COMPLAINT_MENTOR_PROPOSED", "complaintId", response.id().toString(), "round", response.revisionRound())
        );

        return response;
    }

    public InternComplaintResponse staffResolutionDecision(
            UUID complaintId,
            UUID staffId,
            String actorRole,
            String staffNameHint,
            StaffStep2DecisionRequest request
    ) {
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String roleLabel = actorTitle(normRole);
        String decision = request.decision() != null ? request.decision().trim().toUpperCase(Locale.ROOT) : "";
        String confirmedViolation = validateViolationType(request.confirmedViolationType(), false);

        if ("REJECT_FOR_REVISION".equals(decision)) {
            InternComplaint precheck = loadComplaint(complaintId);
            String preStatus = precheck.getStatus();
            if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(preStatus)
                    && !InternComplaint.STATUS_EXECUTION_FAILED.equals(preStatus)
                    && !InternComplaint.STATUS_COMPENSATION_PENDING.equals(preStatus)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể trả lại phương án khi đơn đang chờ duyệt phương án, lỗi thực thi hoặc đang chờ hoàn tác");
            }
            String rejectionReason = trimToNull(request.rejectionReason());
            if (rejectionReason == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do từ chối phương án của Mentor");
            }
            String suggestion = trimToNull(request.suggestion());
            String staffName = resolveUserDisplayName(staffId, staffNameHint, roleLabel);

            compensateDownstreamIfNeeded(complaintId, preStatus, staffId, normRole, staffName, rejectionReason);

            InternComplaintResponse saved = executeInTx(() -> {
                InternComplaint c = loadComplaint(complaintId);
                String cur = c.getStatus();
                if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(cur)
                        && !InternComplaint.STATUS_COMPENSATION_PENDING.equals(cur)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái đơn khiếu nại vừa thay đổi, vui lòng tải lại");
                }
                if (confirmedViolation != null) {
                    c.setConfirmedViolationType(confirmedViolation);
                }
                c.setStaffApproverId(staffId);
                c.setStaffRejectionReason(rejectionReason);
                c.setStaffSuggestion(suggestion);
                c.setExecutionError(null);
                c.setStatus(InternComplaint.STATUS_REVISION_REQUIRED);

                InternComplaint updated = complaintRepository.save(c);
                appendHistory(updated.getId(), updated.getRevisionRound(), "STAFF_REQUESTED_REVISION",
                        staffId, normRole, staffName, cur, updated.getStatus(),
                        updated.getProposedAction(), updated.getReplacementUserId(),
                        displayName(updated.getReplacementUserName(), updated.getReplacementUserEmail()),
                        rejectionReason, suggestion);
                return toResponse(updated);
            });

            StringBuilder body = new StringBuilder();
            body.append(roleLabel).append(" đã từ chối phương án xử lý khiếu nại học viên ")
                    .append(displayName(saved.violatingUserName(), saved.violatingUserEmail()))
                    .append(" (Vòng ").append(saved.revisionRound()).append("). ")
                    .append("Lý do: ").append(rejectionReason);
            if (suggestion != null) {
                body.append(" | Đề xuất từ ").append(roleLabel).append(": ").append(suggestion);
            }
            body.append(". Vui lòng cập nhật và gửi lại phương án mới.");

            notificationClient.sendInAppNotification(
                    saved.mentorId(),
                    "Phương án xử lý khiếu nại cần chỉnh sửa lại",
                    body.toString(),
                    "/mentor/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_REVISION_REQUIRED", "complaintId", saved.id().toString(), "round", saved.revisionRound())
            );
            return saved;
        }

        if ("APPROVE_AND_EXECUTE".equals(decision)) {
            InternComplaint precheck = loadComplaint(complaintId);
            if (!InternComplaint.STATUS_PENDING_STAFF_APPROVAL.equals(precheck.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại không ở trạng thái Chờ Staff duyệt phương án");
            }
            String staffName = resolveUserDisplayName(staffId, staffNameHint, roleLabel);
            String approvalNote = trimToNull(request.approvalNote());
            return executeAndFinalize(
                    precheck, InternComplaint.STATUS_PENDING_STAFF_APPROVAL, confirmedViolation, staffId, normRole, staffName, approvalNote);
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ (APPROVE_AND_EXECUTE hoặc REJECT_FOR_REVISION)");
    }

    public InternComplaintResponse retryExecution(UUID complaintId, UUID staffId, String actorRole, String staffNameHint) {
        InternComplaint precheck = loadComplaint(complaintId);
        if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(precheck.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể thử thực thi lại khi đơn đang ở trạng thái Lỗi thực thi");
        }
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String staffName = resolveUserDisplayName(staffId, staffNameHint, actorTitle(normRole));
        return executeAndFinalize(
                precheck, InternComplaint.STATUS_EXECUTION_FAILED, null, staffId, normRole, staffName, "Thử thực thi lại sau lỗi đồng bộ");
    }

    public InternComplaintResponse cancelComplaint(
            UUID complaintId,
            UUID actorId,
            String actorRole,
            UUID actorCompanyId,
            String actorNameHint,
            String reason
    ) {
        InternComplaint precheck = loadComplaint(complaintId);
        if (TERMINAL_STATUSES.contains(precheck.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đã ở trạng thái kết thúc, không thể hủy");
        }
        if (InternComplaint.STATUS_EXECUTING.equals(precheck.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đang được thực thi đồng bộ, vui lòng đợi hoàn tất");
        }
        String normRole = normalizeRole(actorRole);
        if ("HR".equals(normRole)) {
            if (actorCompanyId == null || !actorCompanyId.equals(precheck.getCompanyId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền hủy đơn khiếu nại này");
            }
            verifyHrCanAccessComplaintJob(actorId, actorCompanyId, precheck.getJobId());
            if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(precheck.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "HR chỉ có thể hủy đơn khi đơn đang Chờ Staff duyệt vòng 1");
            }
        } else if (!"STAFF".equals(normRole) && !"ADMIN".equals(normRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền hủy đơn khiếu nại");
        }

        String safeReason = trimToNull(reason) != null ? reason.trim() : "Đơn khiếu nại đã được hủy";
        String actorName = resolveUserDisplayName(actorId, actorNameHint, "HR".equals(normRole) ? "HR doanh nghiệp" : actorTitle(normRole));

        compensateDownstreamIfNeeded(complaintId, precheck.getStatus(), actorId, normRole, actorName, safeReason);

        record CancelResult(InternComplaintResponse response, String prevStatus) {}
        CancelResult txRes = executeInTx(() -> {
            InternComplaint c = loadComplaint(complaintId);
            if (TERMINAL_STATUSES.contains(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đã ở trạng thái kết thúc, không thể hủy");
            }
            if ("HR".equals(normRole) && !InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "HR chỉ có thể hủy đơn khi đơn đang Chờ Staff duyệt vòng 1");
            }
            String prev = c.getStatus();
            c.setStatus(InternComplaint.STATUS_CANCELLED);
            c.setExecutionError(null);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "CANCELLED",
                    actorId, normRole, actorName, prev, saved.getStatus(), null, null, null, safeReason, null);
            return new CancelResult(toResponse(saved), prev);
        });

        InternComplaintResponse saved = txRes.response();
        String prev = txRes.prevStatus();

        String violatingLabel = displayName(saved.violatingUserName(), saved.violatingUserEmail());
        String roleLabel = actorTitle(normRole);
        if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
            notificationClient.sendInAppNotification(
                    saved.hrUserId(),
                    "Đơn khiếu nại học viên đã được đóng/hủy",
                    "Đơn khiếu nại đối với học viên " + violatingLabel
                            + " đã được " + roleLabel + " hủy với lý do: " + safeReason,
                    "/hr/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", saved.id().toString())
            );
            if (!InternComplaint.STATUS_PENDING_STAFF_REVIEW.equals(prev)) {
                notificationClient.sendInAppNotification(
                        saved.mentorId(),
                        "Đơn khiếu nại học viên đã được hủy",
                        "Đơn khiếu nại học viên " + violatingLabel
                                + " đã được " + roleLabel + " hủy: " + safeReason,
                        "/mentor/intern-complaints",
                        Map.of("kind", "INTERN_COMPLAINT_CANCELLED", "complaintId", saved.id().toString())
                );
            }
        } else if ("HR".equals(normRole)) {
            notifyReviewers(
                    "HR đã hủy đơn khiếu nại học viên",
                    actorName + " (" + saved.companyName() + ") đã hủy đơn khiếu nại học viên "
                            + violatingLabel
                            + ". Lý do: " + safeReason,
                    "/staff/intern-complaints",
                    Map.of("kind", "INTERN_COMPLAINT_CANCELLED_BY_HR", "complaintId", saved.id().toString())
            );
        }
        return saved;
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
        return listForHr(null, companyId, statusFilter, jobIdFilter, page, size);
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForHr(
            UUID hrUserId, UUID companyId, String statusFilter, UUID jobIdFilter, int page, int size) {
        if (companyId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn doanh nghiệp");
        }
        Set<UUID> excludedJobIds = hrUserId != null
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrUserId)
                : Set.of();
        if (jobIdFilter != null && excludedJobIds.contains(jobIdFilter)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp");
        }
        return queryPaged(statusFilter, companyId, jobIdFilter, null, excludedJobIds, page, size);
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForStaff(String statusFilter, UUID companyIdFilter, UUID jobIdFilter, int page, int size) {
        return queryPaged(statusFilter, companyIdFilter, jobIdFilter, null, Set.of(), page, size);
    }

    @Transactional(readOnly = true)
    public PageData<InternComplaintResponse> listForMentor(UUID mentorId, String statusFilter, int page, int size) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản Mentor");
        }
        return queryPaged(statusFilter, null, null, mentorId, Set.of(), page, size);
    }

    private PageData<InternComplaintResponse> queryPaged(
            String statusFilter,
            UUID companyIdFilter,
            UUID jobIdFilter,
            UUID mentorIdFilter,
            Set<UUID> excludedJobIds,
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
            if (excludedJobIds != null && !excludedJobIds.isEmpty()) {
                predicates.add(cb.not(root.get("jobId").in(excludedJobIds)));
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
            verifyHrCanAccessComplaintJob(actorId, actorCompanyId, c.getJobId());
            return toResponse(c);
        }
        if ("MENTOR".equals(role) && actorId != null && actorId.equals(c.getMentorId())) {
            return toResponse(c);
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem đơn khiếu nại này");
    }

    private void verifyHrCanAccessComplaintJob(UUID hrUserId, UUID companyId, UUID jobId) {
        if (hrUserId == null || companyId == null || jobId == null) {
            return;
        }
        Set<UUID> restricted = jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrUserId);
        if (restricted != null && restricted.contains(jobId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp");
        }
    }

    private void compensateDownstreamIfNeeded(
            UUID complaintId,
            String observedStatus,
            UUID actorId,
            String actorRole,
            String actorName,
            String reason) {
        if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(observedStatus)
                && !InternComplaint.STATUS_COMPENSATION_PENDING.equals(observedStatus)) {
            return;
        }
        try {
            executeInTx(() -> {
                InternComplaint c = loadComplaint(complaintId);
                String cur = c.getStatus();
                if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(cur)
                        && !InternComplaint.STATUS_COMPENSATION_PENDING.equals(cur)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái đơn khiếu nại vừa thay đổi, vui lòng tải lại");
                }
                if (!InternComplaint.STATUS_COMPENSATION_PENDING.equals(cur)) {
                    c.setStatus(InternComplaint.STATUS_COMPENSATION_PENDING);
                    complaintRepository.save(c);
                    appendHistory(c.getId(), c.getRevisionRound(), "COMPENSATION_STARTED",
                            actorId, actorRole, actorName, cur, InternComplaint.STATUS_COMPENSATION_PENDING,
                            c.getProposedAction(), c.getReplacementUserId(),
                            displayName(c.getReplacementUserName(), c.getReplacementUserEmail()),
                            reason, null);
                }
                return null;
            });
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đang được người khác xử lý đồng thời", ex);
        }

        boolean compensated = jobServiceClient.compensateComplaintAction(complaintId, actorId, reason);
        if (!compensated) {
            executeInTx(() -> {
                InternComplaint c = loadComplaint(complaintId);
                if (InternComplaint.STATUS_COMPENSATION_PENDING.equals(c.getStatus())) {
                    c.setExecutionError("Hoàn tác thay đổi trên job-service thất bại; đơn đang ở trạng thái chờ hoàn tác (COMPENSATION_PENDING). Vui lòng thử lại.");
                    complaintRepository.save(c);
                }
                return null;
            });
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể hoàn tác dữ liệu trên job-service. Đơn đã được giữ ở trạng thái COMPENSATION_PENDING để thử hoàn tác lại an toàn.");
        }
    }

    private InternComplaintResponse executeAndFinalize(
            InternComplaint precheck,
            String expectedStatus,
            String confirmedViolation,
            UUID staffId,
            String actorRole,
            String staffName,
            String approvalNote
    ) {
        String normRole = normalizeStaffOrAdminRole(actorRole);
        String roleLabel = actorTitle(normRole);
        String effectiveViolation = confirmedViolation != null ? confirmedViolation : precheck.getEffectiveViolationType();

        // M2-03: Khóa trạng thái SAGA -> EXECUTING bằng @Version trước khi gọi job-service
        try {
            executeInTx(() -> {
                InternComplaint c = loadComplaint(precheck.getId());
                if (!expectedStatus.equals(c.getStatus())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái đơn khiếu nại vừa thay đổi, vui lòng tải lại");
                }
                c.setStatus(InternComplaint.STATUS_EXECUTING);
                complaintRepository.save(c);
                return null;
            });
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn khiếu nại đang được xử lý đồng thời, vui lòng tải lại", ex);
        }

        // Call downstream job-service OUTSIDE DB transaction to avoid holding locks or causing split-brain
        JobServiceClient.ExecutionOutcome outcome;
        try {
            outcome = jobServiceClient.executeComplaintAction(
                    precheck.getJobId(),
                    new JobServiceClient.ExecuteComplaintActionPayload(
                            precheck.getId(),
                            precheck.getProposedAction(),
                            effectiveViolation,
                            precheck.getViolatingUserId(),
                            precheck.getReplacementUserId(),
                            staffId,
                            "[" + violationLabel(effectiveViolation) + "] " + precheck.getTitle()
                                    + (approvalNote != null ? " — " + approvalNote : "")
                    )
            );
        } catch (RuntimeException ex) {
            executeInTx(() -> {
                InternComplaint c = loadComplaint(precheck.getId());
                if (InternComplaint.STATUS_EXECUTING.equals(c.getStatus())) {
                    c.setStatus(InternComplaint.STATUS_EXECUTION_FAILED);
                    c.setExecutionError(ex.getMessage());
                    complaintRepository.save(c);
                }
                return null;
            });
            throw ex;
        }

        // Non-retryable 4xx business conflict: restore prior non-terminal status, do NOT trap in EXECUTION_FAILED
        if (outcome.businessConflict()) {
            executeInTx(() -> {
                InternComplaint c = loadComplaint(precheck.getId());
                if (InternComplaint.STATUS_EXECUTING.equals(c.getStatus())) {
                    c.setStatus(expectedStatus);
                    complaintRepository.save(c);
                }
                return null;
            });
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Không thể thực thi phương án do xung đột nghiệp vụ: " + outcome.errorMessage()
                            + ". Vui lòng đẩy lại Mentor chọn phương án khác hoặc hủy đơn.");
        }

        // Retryable 5xx / network / PARTIAL_FAILED
        if (outcome.retryableFailure() || !outcome.synced()) {
            return executeInTx(() -> {
                InternComplaint c = loadComplaint(precheck.getId());
                if (!InternComplaint.STATUS_EXECUTING.equals(c.getStatus())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái đơn khiếu nại vừa thay đổi, vui lòng tải lại");
                }
                if (confirmedViolation != null) {
                    c.setConfirmedViolationType(confirmedViolation);
                }
                c.setStaffApproverId(staffId);
                if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(expectedStatus)) {
                    c.setStaffApprovalNote(approvalNote);
                }
                c.setStatus(InternComplaint.STATUS_EXECUTION_FAILED);
                c.setExecutionError(outcome.errorMessage());
                InternComplaint failed = complaintRepository.save(c);
                appendHistory(failed.getId(), failed.getRevisionRound(), "EXECUTION_FAILED",
                        staffId, normRole, staffName, expectedStatus, failed.getStatus(),
                        failed.getProposedAction(), failed.getReplacementUserId(),
                        displayName(failed.getReplacementUserName(), failed.getReplacementUserEmail()),
                        outcome.errorMessage(), null);
                return toResponse(failed);
            });
        }

        // Execution succeeded -> persist EXECUTED state in short transaction, then audit & notify
        InternComplaintResponse executed = executeInTx(() -> {
            InternComplaint c = loadComplaint(precheck.getId());
            if (!InternComplaint.STATUS_EXECUTING.equals(c.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Trạng thái đơn khiếu nại vừa thay đổi, vui lòng tải lại");
            }
            if (confirmedViolation != null) {
                c.setConfirmedViolationType(confirmedViolation);
            }
            c.setStaffApproverId(staffId);
            if (!InternComplaint.STATUS_EXECUTION_FAILED.equals(expectedStatus)) {
                c.setStaffApprovalNote(approvalNote);
            }
            if (outcome.replacementCandidateName() != null && !outcome.replacementCandidateName().isBlank()) {
                c.setReplacementUserName(outcome.replacementCandidateName());
            }
            if (outcome.replacementCandidateEmail() != null && !outcome.replacementCandidateEmail().isBlank()) {
                c.setReplacementUserEmail(outcome.replacementCandidateEmail());
            }
            c.setStatus(InternComplaint.STATUS_EXECUTED);
            c.setExecutedAt(OffsetDateTime.now(ZoneOffset.UTC));
            c.setExecutionError(null);
            InternComplaint saved = complaintRepository.save(c);
            appendHistory(saved.getId(), saved.getRevisionRound(), "STAFF_APPROVED_AND_EXECUTED",
                    staffId, normRole, staffName, expectedStatus, saved.getStatus(),
                    saved.getProposedAction(), saved.getReplacementUserId(),
                    displayName(saved.getReplacementUserName(), saved.getReplacementUserEmail()),
                    approvalNote != null ? approvalNote : "Đã phê duyệt và thực thi thành công", null);
            return toResponse(saved);
        });

        String resolvedViolation = executed.effectiveViolationType();
        Map<String, Object> auditDetail = new LinkedHashMap<>();
        auditDetail.put("complaintId", executed.id().toString());
        auditDetail.put("jobId", executed.jobId().toString());
        auditDetail.put("iocBatchId", executed.iocBatchId());
        auditDetail.put("violatingUserId", executed.violatingUserId().toString());
        auditDetail.put("violationType", resolvedViolation);
        auditDetail.put("proposedAction", executed.proposedAction());
        auditDetail.put("appliedRestrictionType", outcome.appliedRestrictionType() != null ? outcome.appliedRestrictionType() : "NONE");
        if (executed.replacementUserId() != null) {
            auditDetail.put("replacementUserId", executed.replacementUserId().toString());
        }

        UUID executedId = executed.id();
        UUID hrUserId = executed.hrUserId();
        UUID mentorUserId = executed.mentorId();
        UUID violatingUserId = executed.violatingUserId();
        UUID replacementUserId = executed.replacementUserId();
        UUID jobId = executed.jobId();
        String jobTitle = executed.jobTitle();
        String companyName = executed.companyName();
        String batchId = executed.iocBatchId();
        String proposedAction = executed.proposedAction();
        String internLabel = displayName(executed.violatingUserName(), executed.violatingUserEmail());
        String actionText = actionLabel(proposedAction);
        String replacementText = replacementUserId != null
                ? " | Học viên thay thế: " + displayName(executed.replacementUserName(), executed.replacementUserEmail())
                : "";
        String severityNote = restrictionSummaryText(proposedAction, resolvedViolation, batchId);

        auditEventClient.emitAdminAction("INTERN_COMPLAINT_EXECUTED", "INTERN_COMPLAINT", executedId, staffId, auditDetail);

        // Mandatory Notification #1: HR
        notificationClient.sendInAppNotification(
                hrUserId,
                "Khiếu nại học viên vi phạm đã được giải quyết & thực thi",
                "Đơn khiếu nại học viên " + internLabel + " trên JD \"" + jobTitle
                        + "\" đã được " + roleLabel + " phê duyệt và thực thi. Mức độ: " + violationLabel(resolvedViolation)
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
                roleLabel + " đã phê duyệt và thực thi phương án \"" + actionText + "\" đối với học viên "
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
                            + ") do " + violationLabel(resolvedViolation) + "." + severityNote;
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
                    "Bạn vừa được Mentor và " + roleLabel + " bổ sung tham gia JD thực tập nội bộ \""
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

        return executed;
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

    private static String actorTitle(String normRole) {
        return "ADMIN".equals(normRole) ? "Quản trị viên" : "Staff";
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
