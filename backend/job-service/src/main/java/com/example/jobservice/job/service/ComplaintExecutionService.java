package com.example.jobservice.job.service;

import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.IocBatchOptionDto;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.dto.CandidateSummaryDto;
import com.example.jobservice.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class ComplaintExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ComplaintExecutionService.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static final String ACTION_REMOVE_ONLY = "REMOVE_ONLY";
    public static final String ACTION_REMOVE_AND_REPLACE = "REMOVE_AND_REPLACE";
    public static final String ACTION_KEEP_INTERN = "KEEP_INTERN";

    public static final String VIOLATION_POLICY = "POLICY_VIOLATION";
    public static final String VIOLATION_SERIOUS = "SERIOUS_VIOLATION";
    public static final String VIOLATION_ETHICS = "ETHICS_VIOLATION";

    public record EnrollmentContextDto(
            UUID jobId,
            String jobTitle,
            UUID companyId,
            String companyName,
            String iocBatchId,
            String iocBatchName,
            UUID mentorId,
            String mentorName,
            String mentorEmail,
            UUID candidateUserId,
            String candidateName,
            String candidateEmail,
            boolean activeEnrolled,
            UUID ownerHrId
    ) {
        public EnrollmentContextDto(
                UUID jobId,
                String jobTitle,
                UUID companyId,
                String companyName,
                String iocBatchId,
                String iocBatchName,
                UUID mentorId,
                String mentorName,
                String mentorEmail,
                UUID candidateUserId,
                String candidateName,
                String candidateEmail,
                boolean activeEnrolled
        ) {
            this(jobId, jobTitle, companyId, companyName, iocBatchId, iocBatchName, mentorId,
                    mentorName, mentorEmail, candidateUserId, candidateName, candidateEmail, activeEnrolled, null);
        }
    }

    public record ExecuteComplaintActionRequest(
            UUID complaintId,
            String actionType,
            String violationType,
            UUID violatingUserId,
            UUID replacementUserId,
            UUID actorId,
            String reason
    ) {}

    public record ExecuteComplaintActionResponse(
            UUID complaintId,
            String syncStatus,
            List<String> warnings,
            boolean idempotentReplay,
            String appliedRestrictionType,
            String replacementCandidateName,
            String replacementCandidateEmail
    ) {}

    public record CompensateComplaintRequest(
            UUID actorId,
            String reason
    ) {}

    public record ReleaseIocEnrollmentsRequest(
            UUID jobId,
            String batchId,
            List<UUID> userIds,
            String targetStatus,
            UUID actorId,
            String reason
    ) {}

    public record EnrolledInternSkillItem(
            String name,
            Integer score,
            String level,
            Boolean verified
    ) {}

    public record EnrolledInternDetailItem(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            String headline,
            String avatarUrl,
            Integer overallScore,
            String status,
            OffsetDateTime enrolledAt,
            OffsetDateTime removedAt,
            String removalReason,
            List<EnrolledInternSkillItem> skills
    ) {}

    public record EnrolledInternsResponse(
            UUID jobId,
            String jobTitle,
            String visibility,
            String status,
            String iocBatchId,
            String iocBatchName,
            String batchStartDate,
            String batchEndDate,
            Integer durationWeeks,
            UUID mentorId,
            String mentorName,
            String mentorEmail,
            List<EnrolledInternDetailItem> interns
    ) {}

    public record DisciplinaryRestrictionDto(
            UUID id,
            UUID userId,
            UUID sourceComplaintId,
            String restrictionType,
            String scopeBatchId,
            String reason,
            boolean active,
            OffsetDateTime createdAt,
            OffsetDateTime liftedAt
    ) {}

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;
    private final JobEnrolledCandidateRepository enrolledRepository;
    private final ComplaintExecutionLogRepository executionLogRepository;
    private final InternDisciplinaryRestrictionRepository restrictionRepository;
    private final InternalIocSyncClient iocSyncClient;
    private final CandidateSkillClient candidateSkillClient;
    private NotificationClient notificationClient;
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private <T> T runInTx(boolean readOnly, Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    @Autowired
    public ComplaintExecutionService(
            JobRepository jobRepository,
            CompanyRepository companyRepository,
            JobEnrolledCandidateRepository enrolledRepository,
            ComplaintExecutionLogRepository executionLogRepository,
            InternDisciplinaryRestrictionRepository restrictionRepository,
            @Autowired(required = false) InternalIocSyncClient iocSyncClient,
            @Autowired(required = false) CandidateSkillClient candidateSkillClient) {
        this.jobRepository = jobRepository;
        this.companyRepository = companyRepository;
        this.enrolledRepository = enrolledRepository;
        this.executionLogRepository = executionLogRepository;
        this.restrictionRepository = restrictionRepository;
        this.iocSyncClient = iocSyncClient;
        this.candidateSkillClient = candidateSkillClient;
    }

    @Transactional(readOnly = true)
    public EnrollmentContextDto getEnrollmentContext(UUID jobId, UUID candidateUserId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
        if (job.getVisibility() != JobVisibility.PRIVATE || job.getStatus() != JobStatus.APPROVED) {
            throw new ConflictException("Chỉ hỗ trợ khiếu nại học viên trên JD Nội bộ (Private) đang hoạt động");
        }
        JobEnrolledCandidate enrolled = enrolledRepository.findByJobIdAndUserId(jobId, candidateUserId)
                .filter(e -> JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(e.getStatus()))
                .orElseThrow(() -> new ConflictException("Ứng viên này hiện không nằm trong danh sách thực tập đang hoạt động của JD"));

        Company company = companyRepository.findById(job.getCompanyId()).orElse(null);
        String companyName = company != null ? company.getName() : "Doanh nghiệp";

        String candName = enrolled.getCandidateName();
        String candEmail = enrolled.getCandidateEmail();
        if ((!StringUtils.hasText(candName) || !StringUtils.hasText(candEmail)) && iocSyncClient != null) {
            CandidateLookupDto info = iocSyncClient.getCandidatesBatch(Set.of(candidateUserId)).get(candidateUserId);
            if (info != null) {
                if (!StringUtils.hasText(candName)) candName = info.fullName();
                if (!StringUtils.hasText(candEmail)) candEmail = info.email();
            }
        }

        UUID resolvedOwnerHrId = com.example.jobservice.job.JobOwnershipGuard.resolveOwnerHrId(job);
        return new EnrollmentContextDto(
                job.getId(),
                job.getTitle(),
                job.getCompanyId(),
                companyName,
                StringUtils.hasText(enrolled.getBatchId()) ? enrolled.getBatchId() : job.getIocBatchId(),
                job.getIocBatchName(),
                job.getAssignedMentorId(),
                job.getAssignedMentorName(),
                job.getAssignedMentorEmail(),
                candidateUserId,
                candName,
                candEmail,
                true,
                resolvedOwnerHrId
        );
    }

    public ExecuteComplaintActionResponse executeComplaintAction(UUID jobId, ExecuteComplaintActionRequest request) {
        if (request == null || request.complaintId() == null || request.violatingUserId() == null
                || !StringUtils.hasText(request.actionType())) {
            throw new BadRequestException("Thiếu thông tin thực thi khiếu nại (complaintId, actionType, violatingUserId)");
        }
        UUID complaintId = request.complaintId();
        String actionType = request.actionType().trim().toUpperCase(Locale.ROOT);
        String violationType = normalizeViolationType(request.violationType());

        if (!ACTION_KEEP_INTERN.equals(actionType)
                && !ACTION_REMOVE_ONLY.equals(actionType)
                && !ACTION_REMOVE_AND_REPLACE.equals(actionType)) {
            throw new BadRequestException("Phương án xử lý không hợp lệ: " + actionType);
        }

        // 1. Short TX: Idempotency check + load job/company & validate local invariants (NO HTTP inside TX)
        record PrecheckState(
                ExecuteComplaintActionResponse immediateResponse,
                String jobTitle,
                String jobPosition,
                String batchId,
                String iocBatchName,
                Integer durationWeeks,
                LocalDate deadline,
                UUID companyId,
                String companyName,
                UUID assignedMentorId,
                String assignedMentorEmail) {}

        PrecheckState precheck = runInTx(false, () -> {
            Optional<ComplaintExecutionLog> existingOpt = executionLogRepository.findById(complaintId);
            if (existingOpt.isPresent() && "SYNCED".equalsIgnoreCase(existingOpt.get().getSyncStatus())) {
                ComplaintExecutionLog done = existingOpt.get();
                String repName = null;
                String repEmail = null;
                if (done.getReplacementUserId() != null) {
                    Optional<JobEnrolledCandidate> rep = enrolledRepository.findByJobIdAndUserId(jobId, done.getReplacementUserId());
                    if (rep.isPresent()) {
                        repName = rep.get().getCandidateName();
                        repEmail = rep.get().getCandidateEmail();
                    }
                }
                return new PrecheckState(
                        new ExecuteComplaintActionResponse(
                                complaintId,
                                "SYNCED",
                                List.of(),
                                true,
                                resolveRestrictionType(actionType, violationType),
                                repName,
                                repEmail),
                        null, null, null, null, null, null, null, null, null, null);
            }

            Job job = jobRepository.findById(jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getVisibility() != JobVisibility.PRIVATE || job.getStatus() != JobStatus.APPROVED) {
                throw new ConflictException("JD nội bộ không còn ở trạng thái Đã phê duyệt, không thể thực thi thay đổi học viên");
            }
            Company company = companyRepository.findById(job.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

            if (ACTION_KEEP_INTERN.equals(actionType)) {
                saveExecutionLog(complaintId, jobId, actionType, violationType, request.violatingUserId(), null, "SYNCED", List.of(), request.actorId());
                return new PrecheckState(
                        new ExecuteComplaintActionResponse(complaintId, "SYNCED", List.of(), false, null, null, null),
                        null, null, null, null, null, null, null, null, null, null);
            }

            return new PrecheckState(
                    null,
                    job.getTitle(),
                    job.getPosition(),
                    job.getIocBatchId(),
                    job.getIocBatchName(),
                    job.getDurationWeeks(),
                    job.getDeadline(),
                    company.getId(),
                    company.getName(),
                    job.getAssignedMentorId(),
                    job.getAssignedMentorEmail());
        });

        if (precheck.immediateResponse() != null) {
            return precheck.immediateResponse();
        }

        // 2. Outside DB transaction: HTTP eligibility check & replacement lookup + IOC batch metadata
        String batchId = precheck.batchId();
        UUID replacementId = request.replacementUserId();
        CandidateLookupDto repInfoPreloaded = null;
        LocalDate[] batchDatesPreloaded = null;
        if (ACTION_REMOVE_AND_REPLACE.equals(actionType)) {
            if (replacementId == null) {
                throw new BadRequestException("Phương án thay thế bắt buộc phải chọn học viên mới");
            }
            if (replacementId.equals(request.violatingUserId())) {
                throw new ConflictException("Học viên thay thế không thể trùng với học viên vi phạm");
            }
            validateCandidateEligibility(replacementId, batchId, jobId, complaintId);
            if (iocSyncClient != null) {
                repInfoPreloaded = iocSyncClient.getCandidatesBatch(Set.of(replacementId)).get(replacementId);
                batchDatesPreloaded = resolveBatchDates(batchId, precheck.durationWeeks(), precheck.deadline());
            }
        }
        final CandidateLookupDto finalRepInfo = repInfoPreloaded;
        final LocalDate[] finalBatchDates = batchDatesPreloaded;

        // 3. Short Write TX: mutate job_enrolled_candidates + restrictions + initial execution log inside job_db
        record LocalMutationResult(
                String appliedRestriction,
                String replacementName,
                String replacementEmail) {}

        LocalMutationResult localResult = runInTx(false, () -> {
            JobEnrolledCandidate violating = enrolledRepository.findByJobIdAndUserId(jobId, request.violatingUserId())
                    .orElseThrow(() -> new ConflictException("Không tìm thấy bản ghi học viên vi phạm trong JD này"));
            if (JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(violating.getStatus())) {
                violating.setStatus(JobEnrolledCandidate.STATUS_REMOVED);
                violating.setRemovedAt(OffsetDateTime.now(ZoneOffset.UTC));
                violating.setRemovalReason(StringUtils.hasText(request.reason()) ? request.reason().trim() : "Vi phạm theo khiếu nại từ HR");
                violating.setSourceComplaintId(complaintId);
                enrolledRepository.save(violating);
            } else if (!complaintId.equals(violating.getSourceComplaintId())) {
                throw new ConflictException("Học viên vi phạm đã rời khỏi JD trước đó bởi một thao tác khác");
            }

            String appliedRestriction = applyDisciplinaryRestriction(
                    request.violatingUserId(), complaintId, violationType, batchId, request.reason(), request.actorId());

            String replacementName = null;
            String replacementEmail = null;
            if (ACTION_REMOVE_AND_REPLACE.equals(actionType) && replacementId != null) {
                JobEnrolledCandidate repRow = enrolledRepository.findByJobIdAndUserId(jobId, replacementId)
                        .orElseGet(JobEnrolledCandidate::new);
                repRow.setJobId(jobId);
                repRow.setUserId(replacementId);
                repRow.setBatchId(batchId);
                repRow.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);
                repRow.setRemovedAt(null);
                repRow.setRemovalReason(null);
                repRow.setSourceComplaintId(complaintId);
                if (repRow.getEnrolledBy() == null) {
                    repRow.setEnrolledBy(request.actorId());
                }
                if (finalRepInfo != null) {
                    if (StringUtils.hasText(finalRepInfo.fullName())) repRow.setCandidateName(finalRepInfo.fullName());
                    if (StringUtils.hasText(finalRepInfo.email())) repRow.setCandidateEmail(finalRepInfo.email());
                }
                enrolledRepository.save(repRow);
                replacementName = repRow.getCandidateName();
                replacementEmail = repRow.getCandidateEmail();
            }

            saveExecutionLog(complaintId, jobId, actionType, violationType, request.violatingUserId(),
                    replacementId, "PARTIAL_FAILED", List.of(), request.actorId());
            return new LocalMutationResult(appliedRestriction, replacementName, replacementEmail);
        });

        // 4. Outside DB transaction: Downstream IOC sync (recruitment-service + profile-service)
        List<String> warnings = new ArrayList<>();
        boolean syncOk = true;
        if (iocSyncClient != null) {
            InternalIocSyncClient.SyncOutcome unenrollOutcome = iocSyncClient.unenrollPrivateJobIntern(
                    jobId, request.violatingUserId(), batchId, request.actorId(), request.reason());
            if (!"SYNCED".equalsIgnoreCase(unenrollOutcome.status())) {
                syncOk = false;
                warnings.addAll(unenrollOutcome.warnings());
            }

            if (ACTION_REMOVE_AND_REPLACE.equals(actionType) && replacementId != null) {
                LocalDate[] batchDates = finalBatchDates != null
                        ? finalBatchDates
                        : resolveBatchDates(batchId, precheck.durationWeeks(), precheck.deadline());
                InternalIocSyncClient.SyncOutcome enrollOutcome = iocSyncClient.syncPrivateJobEnrollment(
                        new InternalIocSyncClient.PrivateJobIocSyncCommand(
                                jobId,
                                precheck.companyId(),
                                precheck.companyName(),
                                precheck.jobTitle(),
                                precheck.jobPosition(),
                                batchId,
                                precheck.iocBatchName(),
                                "Nhóm " + precheck.companyName(),
                                precheck.jobTitle(),
                                precheck.assignedMentorId(),
                                precheck.assignedMentorEmail(),
                                batchDates[0],
                                batchDates[1],
                                request.actorId(),
                                List.of(new InternalIocSyncClient.EnrolledCandidatePayload(
                                        replacementId, localResult.replacementEmail(), localResult.replacementName()))
                        )
                );
                if (!"SYNCED".equalsIgnoreCase(enrollOutcome.status())) {
                    syncOk = false;
                    warnings.addAll(enrollOutcome.warnings());
                }
            }
        }

        String syncStatus = syncOk ? "SYNCED" : "PARTIAL_FAILED";
        runInTx(false, () -> {
            saveExecutionLog(complaintId, jobId, actionType, violationType, request.violatingUserId(),
                    replacementId, syncStatus, warnings, request.actorId());
            return null;
        });

        return new ExecuteComplaintActionResponse(
                complaintId,
                syncStatus,
                warnings,
                false,
                localResult.appliedRestriction(),
                localResult.replacementName(),
                localResult.replacementEmail()
        );
    }

    @Transactional
    public Map<String, Object> compensateComplaintAction(UUID complaintId, CompensateComplaintRequest request) {
        if (complaintId == null) {
            return Map.of("compensated", false);
        }
        UUID actorId = request != null ? request.actorId() : null;
        String reason = request != null && StringUtils.hasText(request.reason())
                ? request.reason().trim()
                : "Hoàn tác khiếu nại từ trạng thái lỗi thực thi";

        boolean restrictionLifted = false;
        Optional<InternDisciplinaryRestriction> restrictionOpt = restrictionRepository.findBySourceComplaintId(complaintId);
        if (restrictionOpt.isPresent() && restrictionOpt.get().isActive()) {
            InternDisciplinaryRestriction r = restrictionOpt.get();
            r.setActive(false);
            r.setLiftedBy(actorId);
            r.setLiftedAt(OffsetDateTime.now(ZoneOffset.UTC));
            restrictionRepository.save(r);
            restrictionLifted = true;
        }

        Optional<ComplaintExecutionLog> logOpt = executionLogRepository.findById(complaintId);
        if (logOpt.isPresent()) {
            ComplaintExecutionLog execLog = logOpt.get();
            UUID jobId = execLog.getJobId();
            Job job = jobId != null ? jobRepository.findById(jobId).orElse(null) : null;
            String batchId = job != null ? job.getIocBatchId() : null;

            if (execLog.getViolatingUserId() != null && jobId != null) {
                enrolledRepository.findByJobIdAndUserId(jobId, execLog.getViolatingUserId()).ifPresent(v -> {
                    if (complaintId.equals(v.getSourceComplaintId())
                            && JobEnrolledCandidate.STATUS_REMOVED.equalsIgnoreCase(v.getStatus())) {
                        v.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);
                        v.setRemovedAt(null);
                        v.setRemovalReason(null);
                        v.setSourceComplaintId(null);
                        enrolledRepository.save(v);
                    }
                });
            }
            if (execLog.getReplacementUserId() != null && jobId != null) {
                UUID repId = execLog.getReplacementUserId();
                enrolledRepository.findByJobIdAndUserId(jobId, repId).ifPresent(rep -> {
                    if (complaintId.equals(rep.getSourceComplaintId())
                            && JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(rep.getStatus())) {
                        rep.setStatus(JobEnrolledCandidate.STATUS_REMOVED);
                        rep.setRemovedAt(OffsetDateTime.now(ZoneOffset.UTC));
                        rep.setRemovalReason(reason);
                        enrolledRepository.save(rep);
                    }
                });
                if (iocSyncClient != null) {
                    Runnable unenroll = () -> iocSyncClient.unenrollPrivateJobIntern(jobId, repId, batchId, actorId, reason);
                    if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                                new org.springframework.transaction.support.TransactionSynchronization() {
                                    @Override
                                    public void afterCommit() {
                                        unenroll.run();
                                    }
                                });
                    } else {
                        unenroll.run();
                    }
                }
            }
            execLog.setSyncStatus("COMPENSATED");
            executionLogRepository.save(execLog);
        }

        return Map.of("complaintId", complaintId.toString(), "compensated", true, "restrictionLifted", restrictionLifted);
    }

    @Transactional
    public int releaseIocEnrollments(ReleaseIocEnrollmentsRequest request) {
        if (request == null) {
            return 0;
        }
        String target = StringUtils.hasText(request.targetStatus())
                ? request.targetStatus().trim().toUpperCase(Locale.ROOT)
                : "CLOSED";
        if (!Set.of("COMPLETED", "CLOSED", "REMOVED").contains(target)) {
            target = "CLOSED";
        }
        List<JobEnrolledCandidate> candidates;
        if (request.jobId() != null) {
            candidates = enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(
                    request.jobId(), JobEnrolledCandidate.STATUS_ACTIVE);
        } else if (StringUtils.hasText(request.batchId())) {
            candidates = enrolledRepository.findByBatchIdAndStatus(
                    request.batchId().trim(), JobEnrolledCandidate.STATUS_ACTIVE);
        } else if (request.userIds() != null && !request.userIds().isEmpty()) {
            candidates = enrolledRepository.findByUserIdInAndStatus(
                    request.userIds(), JobEnrolledCandidate.STATUS_ACTIVE);
        } else {
            return 0;
        }

        Set<UUID> filterUsers = request.userIds() != null && !request.userIds().isEmpty()
                ? new HashSet<>(request.userIds())
                : null;
        int released = 0;
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        for (JobEnrolledCandidate row : candidates) {
            if (filterUsers != null && !filterUsers.contains(row.getUserId())) {
                continue;
            }
            row.setStatus(target);
            row.setRemovedAt(now);
            if (StringUtils.hasText(request.reason())) {
                row.setRemovalReason(request.reason().trim());
            }
            enrolledRepository.save(row);
            released++;
        }
        return released;
    }

    public void validateCandidateEligibility(UUID candidateId, String batchId, UUID currentJobId, UUID allowedComplaintId) {
        validateCandidateEligibility(candidateId, batchId, currentJobId, allowedComplaintId, true);
    }

    public void validateCandidateEligibilityLocalOnly(UUID candidateId, String batchId, UUID currentJobId, UUID allowedComplaintId) {
        validateCandidateEligibility(candidateId, batchId, currentJobId, allowedComplaintId, false);
    }

    private void validateCandidateEligibility(
            UUID candidateId,
            String batchId,
            UUID currentJobId,
            UUID allowedComplaintId,
            boolean checkRemoteActiveInternship) {
        if (candidateId == null) return;

        // Check active disciplinary restrictions
        List<InternDisciplinaryRestriction> activeRestrictions = restrictionRepository.findByUserIdAndActiveTrue(candidateId);
        for (InternDisciplinaryRestriction r : activeRestrictions) {
            if (InternDisciplinaryRestriction.TYPE_GLOBAL_INTERNAL_REVOKED.equals(r.getRestrictionType())) {
                throw new ConflictException("Học viên này đã bị thu hồi quyền tham gia thực tập nội bộ do vi phạm đạo đức nghề nghiệp");
            }
            if (InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED.equals(r.getRestrictionType())
                    && StringUtils.hasText(batchId)
                    && batchId.equalsIgnoreCase(r.getScopeBatchId())) {
                throw new ConflictException("Học viên này đang bị đình chỉ tham gia thực tập nội bộ trong đợt " + batchId);
            }
        }

        // Check max 1 active IOC internship across live jobs (ignoring CLOSED / REJECTED jobs)
        List<JobEnrolledCandidate> existingActive = enrolledRepository.findByUserIdAndStatus(
                candidateId, JobEnrolledCandidate.STATUS_ACTIVE);
        if (!existingActive.isEmpty()) {
            Set<UUID> enrolledJobIds = existingActive.stream()
                    .map(JobEnrolledCandidate::getJobId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<UUID, Job> jobsById = enrolledJobIds.isEmpty()
                    ? Map.of()
                    : jobRepository.findAllById(enrolledJobIds).stream()
                            .collect(Collectors.toMap(Job::getId, j -> j, (a, b) -> a));

            for (JobEnrolledCandidate row : existingActive) {
                boolean sameComplaintRetry = allowedComplaintId != null
                        && allowedComplaintId.equals(row.getSourceComplaintId())
                        && Objects.equals(currentJobId, row.getJobId());
                if (sameComplaintRetry) {
                    continue;
                }
                Job parentJob = row.getJobId() != null ? jobsById.get(row.getJobId()) : null;
                if (parentJob != null
                        && (parentJob.getStatus() == JobStatus.CLOSED || parentJob.getStatus() == JobStatus.REJECTED)) {
                    continue;
                }
                if (Objects.equals(currentJobId, row.getJobId())) {
                    throw new ConflictException("Học viên này hiện đã nằm trong danh sách thực tập của JD này");
                }
                if (StringUtils.hasText(batchId) && batchId.equalsIgnoreCase(row.getBatchId())) {
                    throw new ConflictException("Học viên này đang tham gia 1 JD thực tập nội bộ khác trong đợt " + batchId);
                }
                String otherLabel = parentJob != null && StringUtils.hasText(parentJob.getTitle())
                        ? parentJob.getTitle()
                        : (StringUtils.hasText(row.getBatchId()) ? "đợt " + row.getBatchId() : "khác");
                throw new ConflictException("Học viên này hiện đang tham gia JD thực tập nội bộ (" + otherLabel + ")");
            }
        }

        // Check global active internship placement from recruitment-service (skipped when prefetched before TX)
        if (checkRemoteActiveInternship && iocSyncClient != null) {
            Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeMap =
                    iocSyncClient.findActiveInternships(Set.of(candidateId));
            InternalIocSyncClient.ActiveInternshipMatch active = activeMap != null ? activeMap.get(candidateId) : null;
            if (active != null && !Objects.equals(currentJobId, active.jobId())) {
                String label = StringUtils.hasText(active.jobTitle())
                        ? active.jobTitle()
                        : (StringUtils.hasText(active.batchId()) ? "đợt " + active.batchId() : "hiện tại");
                throw new ConflictException("Học viên này hiện đang có vị trí thực tập đang hoạt động (" + label + ")");
            }
        }
    }

    public EnrolledInternsResponse getEnrolledInternsDetail(UUID jobId, UserPrincipal principal) {
        record EnrolledSnapshot(
                UUID jobId,
                String title,
                JobVisibility visibility,
                JobStatus status,
                String iocBatchId,
                String iocBatchName,
                Integer durationWeeks,
                UUID assignedMentorId,
                String assignedMentorName,
                String assignedMentorEmail,
                List<JobEnrolledCandidate> enrolledRows) {}

        EnrolledSnapshot snapshot = runInTx(true, () -> {
            Job job = jobRepository.findById(jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

            String role = principal != null && principal.getRole() != null ? principal.getRole() : "";
            if (role.startsWith("ROLE_")) role = role.substring(5);

            if ("HR".equalsIgnoreCase(role)) {
                if (principal.getCompanyId() == null || !job.getCompanyId().equals(principal.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
                if (job.getVisibility() == JobVisibility.PRIVATE) {
                    UUID ownerHrId = com.example.jobservice.job.JobOwnershipGuard.resolveOwnerHrId(job);
                    if (ownerHrId != null && (principal.getId() == null || !ownerHrId.equals(principal.getId()))) {
                        throw new com.example.jobservice.common.exception.ForbiddenException(
                                com.example.jobservice.job.JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);
                    }
                }
            } else if ("MENTOR".equalsIgnoreCase(role)) {
                boolean assigned = principal.getId() != null && principal.getId().equals(job.getAssignedMentorId())
                        || (StringUtils.hasText(principal.getEmail()) && StringUtils.hasText(job.getAssignedMentorEmail())
                        && principal.getEmail().trim().equalsIgnoreCase(job.getAssignedMentorEmail().trim()));
                if (!assigned) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
            } else if (!"STAFF".equalsIgnoreCase(role) && !"ADMIN".equalsIgnoreCase(role)) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }

            List<JobEnrolledCandidate> rows = enrolledRepository.findByJobIdOrderByEnrolledAtAsc(jobId);
            return new EnrolledSnapshot(
                    job.getId(),
                    job.getTitle(),
                    job.getVisibility(),
                    job.getStatus(),
                    job.getIocBatchId(),
                    job.getIocBatchName(),
                    job.getDurationWeeks(),
                    job.getAssignedMentorId(),
                    job.getAssignedMentorName(),
                    job.getAssignedMentorEmail(),
                    rows);
        });

        List<JobEnrolledCandidate> enrolledRows = snapshot.enrolledRows();
        List<UUID> userIds = enrolledRows.stream().map(JobEnrolledCandidate::getUserId).distinct().toList();

        Map<UUID, CandidateLookupDto> basicById = (!userIds.isEmpty() && iocSyncClient != null)
                ? iocSyncClient.getCandidatesBatch(userIds)
                : Map.of();

        Map<UUID, CandidateSummaryDto> summaryById = new HashMap<>();
        if (!userIds.isEmpty() && candidateSkillClient != null) {
            try {
                for (CandidateSummaryDto s : candidateSkillClient.getBatchSummaries(userIds)) {
                    if (s != null && s.userId() != null) {
                        summaryById.put(s.userId(), s);
                    }
                }
            } catch (Exception ex) {
                log.warn("Không tải được batch summary kỹ năng học viên cho job {}: {}", jobId, ex.getMessage());
            }
        }

        List<EnrolledInternDetailItem> items = new ArrayList<>();
        for (JobEnrolledCandidate row : enrolledRows) {
            UUID uid = row.getUserId();
            CandidateLookupDto basic = basicById.get(uid);
            CandidateSummaryDto summary = summaryById.get(uid);

            String fullName = StringUtils.hasText(row.getCandidateName()) ? row.getCandidateName()
                    : (summary != null && StringUtils.hasText(summary.fullName()) ? summary.fullName()
                    : (basic != null && StringUtils.hasText(basic.fullName()) ? basic.fullName() : row.getCandidateEmail()));
            String email = StringUtils.hasText(row.getCandidateEmail()) ? row.getCandidateEmail()
                    : (basic != null ? basic.email() : null);
            String classCode = basic != null ? basic.classCode() : (summary != null ? summary.program() : null);

            List<EnrolledInternSkillItem> skills = new ArrayList<>();
            if (summary != null && summary.skills() != null) {
                for (CandidateSummaryDto.SkillItemDto sk : summary.skills()) {
                    skills.add(new EnrolledInternSkillItem(sk.name(), sk.score(), sk.level(), sk.verified()));
                }
            } else if (summaryById.isEmpty() && candidateSkillClient != null) {
                // Only fall back when batch endpoint returned empty/failed; avoid N+1 when batch summary succeeded
                try {
                    for (CandidateSkillScore sk : candidateSkillClient.getSkills(uid)) {
                        Integer score = sk.verifiedScore() != null ? sk.verifiedScore() : sk.selfScore();
                        skills.add(new EnrolledInternSkillItem(
                                StringUtils.hasText(sk.skillName()) ? sk.skillName() : sk.skillCode(),
                                score,
                                null,
                                sk.verifiedScore() != null
                        ));
                    }
                } catch (Exception ignored) {
                }
            }

            items.add(new EnrolledInternDetailItem(
                    uid,
                    fullName,
                    email,
                    classCode,
                    summary != null ? summary.headline() : null,
                    summary != null ? summary.avatarUrl() : null,
                    summary != null ? summary.overallScore() : null,
                    row.getStatus(),
                    row.getEnrolledAt(),
                    row.getRemovedAt(),
                    row.getRemovalReason(),
                    skills
            ));
        }

        String batchStart = null;
        String batchEnd = null;
        Integer durationWeeks = snapshot.durationWeeks();
        if (StringUtils.hasText(snapshot.iocBatchId()) && iocSyncClient != null) {
            for (IocBatchOptionDto b : iocSyncClient.fetchIocBatches()) {
                if (snapshot.iocBatchId().equalsIgnoreCase(b.id())) {
                    batchStart = b.startDate();
                    batchEnd = b.endDate();
                    if (b.durationWeeks() != null) {
                        durationWeeks = b.durationWeeks();
                    }
                    break;
                }
            }
        }

        return new EnrolledInternsResponse(
                snapshot.jobId(),
                snapshot.title(),
                snapshot.visibility() != null ? snapshot.visibility().name() : JobVisibility.PUBLIC.name(),
                snapshot.status() != null ? snapshot.status().name() : JobStatus.DRAFT.name(),
                snapshot.iocBatchId(),
                snapshot.iocBatchName(),
                batchStart,
                batchEnd,
                durationWeeks,
                snapshot.assignedMentorId(),
                snapshot.assignedMentorName(),
                snapshot.assignedMentorEmail(),
                items
        );
    }

    @Transactional(readOnly = true)
    public List<DisciplinaryRestrictionDto> listActiveRestrictions() {
        return restrictionRepository.findByActiveTrueOrderByCreatedAtDesc().stream()
                .map(r -> new DisciplinaryRestrictionDto(
                        r.getId(), r.getUserId(), r.getSourceComplaintId(), r.getRestrictionType(),
                        r.getScopeBatchId(), r.getReason(), r.isActive(), r.getCreatedAt(), r.getLiftedAt()))
                .toList();
    }

    @Transactional
    public DisciplinaryRestrictionDto liftRestriction(UUID restrictionId, UUID staffId) {
        InternDisciplinaryRestriction r = restrictionRepository.findById(restrictionId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bản ghi hạn chế kỷ luật"));
        r.setActive(false);
        r.setLiftedBy(staffId);
        r.setLiftedAt(OffsetDateTime.now(ZoneOffset.UTC));
        InternDisciplinaryRestriction saved = restrictionRepository.save(r);
        if (notificationClient != null && saved.getUserId() != null) {
            try {
                String scopeDesc = InternDisciplinaryRestriction.TYPE_GLOBAL_INTERNAL_REVOKED.equals(saved.getRestrictionType())
                        ? "hạn chế quyền tham gia thực tập nội bộ toàn hệ thống"
                        : ("đình chỉ thực tập nội bộ đợt " + (StringUtils.hasText(saved.getScopeBatchId()) ? saved.getScopeBatchId() : "IOC"));
                notificationClient.sendNotification(
                        saved.getUserId(),
                        "CANDIDATE",
                        "INTERN_COMPLAINT",
                        "Hạn chế kỷ luật thực tập của bạn đã được gỡ bỏ",
                        "Cán bộ vận hành đã gỡ bỏ " + scopeDesc + ". Bạn đã có thể tiếp tục tham gia các đợt thực tập nội bộ IOC.",
                        "/profile/internships",
                        Map.of("kind", "RESTRICTION_LIFTED", "restrictionId", saved.getId().toString()),
                        "restriction-lifted:" + saved.getId()
                );
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo gỡ hạn chế kỷ luật cho userId={}: {}", saved.getUserId(), ex.getMessage());
            }
        }
        return new DisciplinaryRestrictionDto(
                saved.getId(), saved.getUserId(), saved.getSourceComplaintId(), saved.getRestrictionType(),
                saved.getScopeBatchId(), saved.getReason(), saved.isActive(), saved.getCreatedAt(), saved.getLiftedAt());
    }

    private String applyDisciplinaryRestriction(
            UUID userId, UUID complaintId, String violationType, String batchId, String reason, UUID actorId) {
        String restrictionType = resolveRestrictionType(ACTION_REMOVE_ONLY, violationType);
        if (restrictionType == null) {
            return null;
        }
        InternDisciplinaryRestriction row = restrictionRepository.findBySourceComplaintId(complaintId)
                .orElseGet(InternDisciplinaryRestriction::new);
        row.setUserId(userId);
        row.setSourceComplaintId(complaintId);
        row.setRestrictionType(restrictionType);
        row.setScopeBatchId(InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED.equals(restrictionType) ? batchId : null);
        row.setReason(StringUtils.hasText(reason) ? reason.trim() : null);
        row.setActive(true);
        row.setCreatedBy(actorId);
        restrictionRepository.save(row);
        return restrictionType;
    }

    private void saveExecutionLog(
            UUID complaintId, UUID jobId, String actionType, String violationType,
            UUID violatingUserId, UUID replacementUserId, String syncStatus,
            List<String> warnings, UUID actorId) {
        ComplaintExecutionLog logRow = executionLogRepository.findById(complaintId)
                .orElseGet(ComplaintExecutionLog::new);
        logRow.setComplaintId(complaintId);
        logRow.setJobId(jobId);
        logRow.setActionType(actionType);
        logRow.setViolationType(violationType);
        logRow.setViolatingUserId(violatingUserId);
        logRow.setReplacementUserId(replacementUserId);
        logRow.setSyncStatus(syncStatus);
        logRow.setSyncWarnings(warnings == null || warnings.isEmpty() ? null : String.join(" | ", warnings));
        logRow.setExecutedBy(actorId);
        logRow.setExecutedAt(OffsetDateTime.now(ZoneOffset.UTC));
        executionLogRepository.save(logRow);
    }

    private LocalDate[] resolveBatchDates(String batchId, Integer durationWeeks, LocalDate fallbackDeadline) {
        if (StringUtils.hasText(batchId) && iocSyncClient != null) {
            for (IocBatchOptionDto b : iocSyncClient.fetchIocBatches()) {
                if (batchId.equalsIgnoreCase(b.id()) && StringUtils.hasText(b.startDate()) && StringUtils.hasText(b.endDate())) {
                    try {
                        return new LocalDate[]{LocalDate.parse(b.startDate()), LocalDate.parse(b.endDate())};
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        LocalDate start = LocalDate.now(VIETNAM_ZONE);
        LocalDate end = (durationWeeks != null && durationWeeks > 0) ? start.plusWeeks(durationWeeks) : fallbackDeadline;
        return new LocalDate[]{start, end};
    }

    private static String normalizeViolationType(String raw) {
        if (!StringUtils.hasText(raw)) return VIOLATION_POLICY;
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (VIOLATION_SERIOUS.equals(upper) || VIOLATION_ETHICS.equals(upper) || VIOLATION_POLICY.equals(upper)) {
            return upper;
        }
        return VIOLATION_POLICY;
    }

    private static String resolveRestrictionType(String actionType, String violationType) {
        if (ACTION_KEEP_INTERN.equals(actionType)) return null;
        if (VIOLATION_ETHICS.equals(violationType)) return InternDisciplinaryRestriction.TYPE_GLOBAL_INTERNAL_REVOKED;
        if (VIOLATION_SERIOUS.equals(violationType)) return InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED;
        return null; // POLICY_VIOLATION -> keeps eligibility for other internal JDs
    }
}
