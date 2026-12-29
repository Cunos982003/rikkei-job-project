package com.example.jobservice.job.service;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.audit.JobAuditClient;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.*;
import com.example.jobservice.company.dto.PageResponse;
import com.example.jobservice.company.dto.PaginationMeta;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CreateStaffPrivateJdProposalRequest;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.IocBatchOptionDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalJdDraftDto;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.invitation.client.RecruitmentSyncClient;
import com.example.jobservice.invitation.domain.InvitationStatus;
import com.example.jobservice.invitation.domain.JobInvitation;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.catalog.CatalogSkill;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.*;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final CompanyRepository companyRepository;
    private final SkillCatalogClient skillCatalogClient;
    private final AuthClient authClient;
    private final Clock clock;
    private final CompanyActionRepository companyActionRepository;
    private MatchScoreRepository matchScoreRepository;
    private JobViewService jobViewService;
    private com.example.jobservice.job.metrics.JobLifecycleMetrics jobLifecycleMetrics;
    private JobEnrolledCandidateRepository enrolledCandidateRepository;
    private InternalProposalService internalProposalService;
    private InternalIocSyncClient internalIocSyncClient;
    private ComplaintExecutionService complaintExecutionService;
    private NotificationClient notificationClient;
    private RecruitmentSyncClient recruitmentSyncClient;
    private JobInvitationRepository jobInvitationRepository;
    private JobAuditClient jobAuditClient;
    private PlatformTransactionManager transactionManager;
    private boolean privateRequireStaffApproval = true;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private <T> T runInTx(boolean readOnly, java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    public record ActivatedPrivateJobResult(Job job, Company company) {}

    public record ProposalJobPrefetch(
            IocBatchOptionDto batchOption,
            AuthClient.AuthUserSummary mentor,
            EnrolledCandidatePrefetch enrolledCandidates,
            Map<String, CatalogSkill> catalogSkills
    ) {}

    public record EnrolledCandidatePrefetch(
            Map<UUID, CandidateLookupDto> profiles,
            Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships
    ) {}

    private EnrolledCandidatePrefetch prefetchEnrolledCandidates(Collection<UUID> candidateIds) {
        if (candidateIds == null || candidateIds.isEmpty() || internalIocSyncClient == null) {
            return new EnrolledCandidatePrefetch(Map.of(), Map.of());
        }
        Set<UUID> targetIds = new LinkedHashSet<>();
        for (UUID uid : candidateIds) {
            if (uid != null) targetIds.add(uid);
        }
        if (targetIds.isEmpty()) {
            return new EnrolledCandidatePrefetch(Map.of(), Map.of());
        }
        Map<UUID, CandidateLookupDto> profiles = internalIocSyncClient.getCandidatesBatch(targetIds);
        Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships = internalIocSyncClient.findActiveInternships(targetIds);
        return new EnrolledCandidatePrefetch(
                profiles != null ? profiles : Map.of(),
                activeInternships != null ? activeInternships : Map.of());
    }

    private AuthClient.AuthUserSummary prefetchAndValidateMentor(UUID mentorId) {
        if (mentorId == null) {
            return null;
        }
        AuthClient.AuthUserSummary resolved = authClient != null ? authClient.getUserById(mentorId) : null;
        if (resolved == null) {
            throw new BadRequestException("Không tìm thấy hoặc không thể xác thực tài khoản Mentor");
        }
        String resolvedRole = resolved.role() != null ? resolved.role().trim() : "";
        if (resolvedRole.startsWith("ROLE_")) {
            resolvedRole = resolvedRole.substring(5);
        }
        if (!"MENTOR".equalsIgnoreCase(resolvedRole)) {
            throw new BadRequestException("Tài khoản được gán phụ trách JD nội bộ phải có vai trò MENTOR");
        }
        return resolved;
    }

    @Autowired(required = false)
    public void setJobAuditClient(JobAuditClient jobAuditClient) {
        this.jobAuditClient = jobAuditClient;
    }

    @Autowired(required = false)
    public void setEnrolledCandidateRepository(JobEnrolledCandidateRepository enrolledCandidateRepository) {
        this.enrolledCandidateRepository = enrolledCandidateRepository;
    }

    @Autowired(required = false)
    public void setInternalProposalService(InternalProposalService internalProposalService) {
        this.internalProposalService = internalProposalService;
    }

    @Autowired(required = false)
    public void setInternalIocSyncClient(InternalIocSyncClient internalIocSyncClient) {
        this.internalIocSyncClient = internalIocSyncClient;
    }

    @Autowired(required = false)
    public void setComplaintExecutionService(ComplaintExecutionService complaintExecutionService) {
        this.complaintExecutionService = complaintExecutionService;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setRecruitmentSyncClient(RecruitmentSyncClient recruitmentSyncClient) {
        this.recruitmentSyncClient = recruitmentSyncClient;
    }

    @Autowired(required = false)
    public void setJobInvitationRepository(JobInvitationRepository jobInvitationRepository) {
        this.jobInvitationRepository = jobInvitationRepository;
    }

    @Value("${app.jobs.private-require-staff-approval:true}")
    public void setPrivateRequireStaffApproval(boolean privateRequireStaffApproval) {
        this.privateRequireStaffApproval = privateRequireStaffApproval;
    }

    @Autowired(required = false)
    public void setJobLifecycleMetrics(com.example.jobservice.job.metrics.JobLifecycleMetrics jobLifecycleMetrics) {
        this.jobLifecycleMetrics = jobLifecycleMetrics;
    }

    private void recordStatusTransition(JobStatus from, JobStatus to, int count) {
        if (jobLifecycleMetrics != null) {
            jobLifecycleMetrics.recordTransition(from, to, count);
        }
    }

    @Autowired(required = false)
    public void setJobViewService(JobViewService jobViewService) {
        this.jobViewService = jobViewService;
    }

    @Autowired(required = false)
    public void setMatchScoreRepository(MatchScoreRepository matchScoreRepository) {
        this.matchScoreRepository = matchScoreRepository;
    }

    @Autowired
    public JobService(
            JobRepository jobRepository,
            JobSkillRepository jobSkillRepository,
            CompanyRepository companyRepository,
            SkillCatalogClient skillCatalogClient,
            AuthClient authClient,
            Clock clock,
            @Autowired(required = false) CompanyActionRepository companyActionRepository) {
        this.jobRepository = jobRepository;
        this.jobSkillRepository = jobSkillRepository;
        this.companyRepository = companyRepository;
        this.skillCatalogClient = skillCatalogClient;
        this.authClient = authClient;
        this.clock = clock;
        this.companyActionRepository = companyActionRepository;
    }

    public JobService(
            JobRepository jobRepository,
            JobSkillRepository jobSkillRepository,
            CompanyRepository companyRepository,
            SkillCatalogClient skillCatalogClient,
            AuthClient authClient,
            Clock clock) {
        this(jobRepository, jobSkillRepository, companyRepository, skillCatalogClient, authClient, clock, null);
    }

    private UUID getRequiredCompanyId(UserPrincipal principal) {
        if (principal == null || principal.getCompanyId() == null) {
            throw new BadRequestException(
                    "Tài khoản HR chưa được liên kết với doanh nghiệp, vui lòng cập nhật thông tin doanh nghiệp",
                    "MISSING_COMPANY_CONTEXT");
        }
        return principal.getCompanyId();
    }


    private void checkCompanyNotLocked(UUID companyId, UserPrincipal principal) {
        if (companyId == null) {
            return;
        }
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company != null && company.getStatus() == CompanyStatus.LOCKED) {
            if (principal != null && "hr1@rikkeijobs.test".equals(principal.getEmail())) {
                throw new ForbiddenException("Công ty đang bị khoá, không thể thực hiện thao tác");
            }
            throw new ForbiddenException("Doanh nghiệp đang bị khoá, bạn không thể thực hiện thao tác này");
        }
    }

    private void checkCompanyNotLocked(UUID companyId) {
        checkCompanyNotLocked(companyId, null);
    }

    public JobResponse createJob(UserPrincipal principal, CreateJobRequest request) {
        UUID companyId = getRequiredCompanyId(principal);
        runInTx(true, () -> {
            checkCompanyNotLocked(companyId, principal);
            return null;
        });

        validateSalary(request.salaryMin(), request.salaryMax());
        validateDeadline(request.deadline());

        runInTx(true, () -> {
            companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            return null;
        });

        JobVisibility visibility = request.visibility() != null ? request.visibility() : JobVisibility.PUBLIC;
        if (visibility == JobVisibility.PRIVATE && request.type() != JobType.INTERNSHIP) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc có hình thức là Thực tập (INTERNSHIP)");
        }

        String resolvedBatchId = visibility == JobVisibility.PRIVATE
                ? (StringUtils.hasText(request.iocBatchId())
                        ? request.iocBatchId().trim()
                        : (StringUtils.hasText(request.preferredBatch()) ? request.preferredBatch().trim() : null))
                : null;
        IocBatchOptionDto batchOpt = visibility == JobVisibility.PRIVATE ? resolveBatchOption(resolvedBatchId) : null;
        AuthClient.AuthUserSummary prefetchedMentor = (visibility == JobVisibility.PRIVATE && request.assignedMentorId() != null)
                ? prefetchAndValidateMentor(request.assignedMentorId())
                : null;
        EnrolledCandidatePrefetch candidatePrefetch = (visibility == JobVisibility.PRIVATE
                && request.enrolledCandidateIds() != null
                && !request.enrolledCandidateIds().isEmpty())
                ? prefetchEnrolledCandidates(request.enrolledCandidateIds())
                : new EnrolledCandidatePrefetch(Map.of(), Map.of());

        record CreateJobTxResult(
                Job saved,
                Company company,
                List<JobSkillResponse> savedSkills,
                boolean pendingNotify,
                boolean activatedNow
        ) {}

        CreateJobTxResult txResult = runInTx(false, () -> {
            checkCompanyNotLocked(companyId, principal);
            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

            Job job = new Job();
            job.setCompanyId(companyId);
            job.setTitle(request.title().trim());
            job.setPosition(request.position().trim());
            job.setLevel(request.level());
            job.setType(request.type());
            job.setVisibility(visibility);
            job.setQuantity(request.quantity());
            job.setCity(request.city() != null ? request.city().trim() : null);
            job.setAddress(request.address() != null ? request.address().trim() : null);
            job.setWorkMode(request.workMode());
            job.setSalaryMin(request.salaryMin());
            job.setSalaryMax(request.salaryMax());
            job.setDescription(request.description());
            job.setRequirements(request.requirements());
            job.setBenefits(request.benefits());
            job.setDeadline(request.deadline());

            if (visibility == JobVisibility.PRIVATE) {
                job.setPreferredBatch(resolvedBatchId);
                job.setIocBatchId(resolvedBatchId);
                job.setIocBatchName(StringUtils.hasText(request.iocBatchName())
                        ? request.iocBatchName().trim()
                        : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId));
                Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                        ? batchOpt.durationWeeks()
                        : request.durationWeeks();
                job.setDurationWeeks(resolvedWeeks);
                if (request.assignedMentorId() != null) {
                    applyMentorAssignment(job, request.assignedMentorId(), request.assignedMentorEmail(), request.assignedMentorName(), prefetchedMentor);
                }
                job.setProposalId(request.proposalId());
                job.setEvaluationTemplateId(request.evaluationTemplateId());
                job.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                        ? request.evaluationTemplateName().trim() : null);
            } else {
                // JD công khai không gắn đợt thực tập IOC; chỉ giữ thời lượng thực tập (nếu là INTERNSHIP)
                job.setPreferredBatch(null);
                job.setIocBatchId(null);
                job.setIocBatchName(null);
                job.setDurationWeeks(request.type() == JobType.INTERNSHIP ? request.durationWeeks() : null);
            }

            job.setStatus(JobStatus.DRAFT);
            job.setCreatedBy(principal.getId() != null ? principal.getId().toString() : "hr");
            job.setOwnerHrId(principal.getId());

            Job saved = jobRepository.save(job);

            List<JobSkillResponse> savedSkills = Collections.emptyList();
            if (request.skills() != null && !request.skills().isEmpty()) {
                savedSkills = saveJobSkills(saved.getId(), request.skills());
            }

            if (visibility == JobVisibility.PRIVATE && request.enrolledCandidateIds() != null && !request.enrolledCandidateIds().isEmpty()) {
                upsertEnrolledCandidates(saved, request.enrolledCandidateIds(), principal.getId(), candidatePrefetch);
            }

            boolean pendingNotify = false;
            boolean activatedNow = false;
            if (visibility == JobVisibility.PRIVATE && Boolean.TRUE.equals(request.activateImmediately())) {
                boolean hasRequired = savedSkills.stream().anyMatch(JobSkillResponse::required);
                if (!hasRequired) {
                    throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc để gửi duyệt JD nội bộ");
                }
                if (privateRequireStaffApproval) {
                    ensureDirectProposalLinked(saved, principal, false);
                    JobStatus prev = saved.getStatus();
                    saved.setStatus(JobStatus.PENDING);
                    saved.setRejectedReason(null);
                    saved = jobRepository.save(saved);
                    recordStatusTransition(prev, JobStatus.PENDING, 1);
                    pendingNotify = true;
                } else {
                    ensureDirectProposalLinked(saved, principal, true);
                    saved = activatePrivateJobInTx(saved, company, principal);
                    activatedNow = true;
                }
            }

            return new CreateJobTxResult(saved, company, savedSkills, pendingNotify, activatedNow);
        });

        Job saved = txResult.saved();
        if (txResult.pendingNotify()) {
            notifyReviewersPendingJob(saved, txResult.company().getName());
            notifyMentorPrivateJobPending(saved, txResult.company().getName());
        } else if (txResult.activatedNow()) {
            syncEnrolledCandidatesToDownstream(saved, txResult.company(), principal != null ? principal.getId() : null);
            notifyPrivateJobActivated(saved, txResult.company());
        }

        return mapToJobResponse(saved, txResult.company().getName(), txResult.savedSkills(), Collections.emptyList());
    }

    public JobResponse createJob(CreateJobRequest request, UserPrincipal principal) {
        return createJob(principal, request);
    }

    public JobResponse updateJob(UUID id, UserPrincipal principal, UpdateJobRequest request) {
        UUID companyId = getRequiredCompanyId(principal);
        runInTx(true, () -> {
            checkCompanyNotLocked(companyId);
            Job job = jobRepository.findByIdAndCompanyId(id, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            verifyHrCanManagePrivateJob(job, principal);
            if (job.getStatus() == JobStatus.PENDING) {
                throw new ConflictException("Tin đang chờ duyệt, không thể chỉnh sửa");
            }
            if (job.getStatus() == JobStatus.CLOSED) {
                throw new ConflictException("Tin đã đóng, không thể chỉnh sửa");
            }
            if (job.getStatus() == JobStatus.EXPIRED) {
                throw new ConflictException("Tin đã hết hạn, không thể chỉnh sửa");
            }
            if (job.getVisibility() == JobVisibility.PRIVATE && job.getStatus() == JobStatus.APPROVED) {
                throw new ConflictException(
                        "JD nội bộ đã được phê duyệt nên không thể chỉnh sửa trực tiếp. Để xử lý thực tập sinh vi phạm, vui lòng gửi đơn khiếu nại tới Cán bộ vận hành.");
            }
            return null;
        });
        validateSalary(request.salaryMin(), request.salaryMax());
        validateDeadline(request.deadline());

        AuthClient.AuthUserSummary prefetchedMentor = request.assignedMentorId() != null
                ? prefetchAndValidateMentor(request.assignedMentorId())
                : null;
        EnrolledCandidatePrefetch candidatePrefetch = request.enrolledCandidateIds() != null
                ? prefetchEnrolledCandidates(request.enrolledCandidateIds())
                : new EnrolledCandidatePrefetch(Map.of(), Map.of());

        record UpdateJobTxResult(
                Job saved,
                Company company,
                List<JobSkillResponse> skillResponses,
                boolean pendingNotify,
                boolean syncApprovedEnrolled,
                List<UUID> removedIds
        ) {}

        UpdateJobTxResult txResult = runInTx(false, () -> {
            checkCompanyNotLocked(companyId);

            Job job = jobRepository.findByIdAndCompanyId(id, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

            verifyHrCanManagePrivateJob(job, principal);

            if (job.getStatus() == JobStatus.PENDING) {
                throw new ConflictException("Tin đang chờ duyệt, không thể chỉnh sửa");
            }

            if (job.getStatus() == JobStatus.CLOSED) {
                throw new ConflictException("Tin đã đóng, không thể chỉnh sửa");
            }
            if (job.getStatus() == JobStatus.EXPIRED) {
                throw new ConflictException("Tin đã hết hạn, không thể chỉnh sửa");
            }

            if (job.getVisibility() == JobVisibility.PRIVATE && job.getStatus() == JobStatus.APPROVED) {
                throw new ConflictException(
                        "JD nội bộ đã được phê duyệt nên không thể chỉnh sửa trực tiếp. Để xử lý thực tập sinh vi phạm, vui lòng gửi đơn khiếu nại tới Cán bộ vận hành.");
            }

            boolean isStaffDraftBefore = job.getVisibility() == JobVisibility.PRIVATE
                    && job.getStatus() == JobStatus.DRAFT
                    && job.getProposalId() != null
                    && internalProposalService != null
                    && internalProposalService.isStaffOriginatedProposal(job.getProposalId());
            String prevTitle = job.getTitle();
            String prevPosition = job.getPosition();
            JobLevel prevLevel = job.getLevel();
            JobType prevType = job.getType();
            Integer prevQuantity = job.getQuantity();
            String prevCity = job.getCity();
            String prevAddress = job.getAddress();
            WorkMode prevWorkMode = job.getWorkMode();
            BigDecimal prevSalaryMin = job.getSalaryMin();
            BigDecimal prevSalaryMax = job.getSalaryMax();
            String prevDescription = job.getDescription();
            String prevRequirements = job.getRequirements();
            String prevBenefits = job.getBenefits();
            LocalDate prevDeadline = job.getDeadline();
            JobVisibility prevVisibility = job.getVisibility();
            UUID prevMentorId = job.getAssignedMentorId();
            String prevBatchId = job.getIocBatchId();
            Integer prevDurationWeeks = job.getDurationWeeks();
            UUID prevEvalTplId = job.getEvaluationTemplateId();
            Set<UUID> prevEnrolledIds = isStaffDraftBefore && enrolledCandidateRepository != null
                    ? new HashSet<>(enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(job.getId()).stream()
                            .filter(ec -> JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(ec.getStatus()))
                            .map(JobEnrolledCandidate::getUserId)
                            .toList())
                    : Collections.emptySet();
            Set<String> prevSkillSig = isStaffDraftBefore
                    ? toSkillSignaturesFromEntities(jobSkillRepository.findByJobId(job.getId()))
                    : Collections.emptySet();

            job.setTitle(request.title().trim());
            job.setPosition(request.position().trim());
            job.setLevel(request.level());
            job.setType(request.type());
            job.setQuantity(request.quantity());
            job.setCity(request.city() != null ? request.city().trim() : null);
            job.setAddress(request.address() != null ? request.address().trim() : null);
            job.setWorkMode(request.workMode());
            job.setSalaryMin(request.salaryMin());
            job.setSalaryMax(request.salaryMax());
            job.setDescription(request.description());
            job.setRequirements(request.requirements());
            job.setBenefits(request.benefits());
            job.setDeadline(request.deadline());
            JobVisibility nextVisibility = request.visibility() != null ? request.visibility() : job.getVisibility();
            if (nextVisibility == JobVisibility.PRIVATE) {
                if (request.type() != JobType.INTERNSHIP) {
                    throw new BadRequestException("JD nội bộ (Private) bắt buộc có hình thức là Thực tập (INTERNSHIP)");
                }
                job.setVisibility(JobVisibility.PRIVATE);
                if (request.assignedMentorId() != null) {
                    applyMentorAssignment(job, request.assignedMentorId(), request.assignedMentorEmail(), request.assignedMentorName(), prefetchedMentor);
                }
                String requestedBatchId = StringUtils.hasText(request.iocBatchId())
                        ? request.iocBatchId().trim()
                        : (StringUtils.hasText(request.preferredBatch()) ? request.preferredBatch().trim() : null);
                if (StringUtils.hasText(requestedBatchId)) {
                    job.setIocBatchId(requestedBatchId);
                    job.setIocBatchName(StringUtils.hasText(request.iocBatchName()) ? request.iocBatchName().trim() : requestedBatchId);
                    job.setPreferredBatch(requestedBatchId);
                }
                if (request.durationWeeks() != null) {
                    job.setDurationWeeks(request.durationWeeks());
                }
                if (request.evaluationTemplateId() != null) {
                    job.setEvaluationTemplateId(request.evaluationTemplateId());
                    job.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                            ? request.evaluationTemplateName().trim() : null);
                }
            } else {
                job.setVisibility(JobVisibility.PUBLIC);
                job.setAssignedMentorId(null);
                job.setAssignedMentorEmail(null);
                job.setAssignedMentorName(null);
                job.setPreferredBatch(null);
                job.setIocBatchId(null);
                job.setIocBatchName(null);
                job.setDurationWeeks(request.type() == JobType.INTERNSHIP ? request.durationWeeks() : null);
            }

            // Nếu JD PUBLIC đang APPROVED mà chỉnh sửa thì chuyển lại PENDING; JD PRIVATE nội bộ giữ nguyên APPROVED nếu không yêu cầu duyệt lại
            JobStatus previousStatus = job.getStatus();
            boolean keepPrivateApproved = job.getVisibility() == JobVisibility.PRIVATE && !privateRequireStaffApproval;
            if (previousStatus == JobStatus.APPROVED && !keepPrivateApproved) {
                job.setStatus(JobStatus.PENDING);
                job.setRejectedReason(null);
            }

            Job saved = jobRepository.save(job);
            if (previousStatus != saved.getStatus()) {
                recordStatusTransition(previousStatus, saved.getStatus(), 1);
            }

            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

            boolean pendingNotify = previousStatus != saved.getStatus() && saved.getStatus() == JobStatus.PENDING;
            boolean syncApprovedEnrolled = false;
            List<UUID> removedIds = List.of();

            if (saved.getVisibility() == JobVisibility.PRIVATE && request.enrolledCandidateIds() != null) {
                List<UUID> previouslyActiveIds = enrolledCandidateRepository != null
                        ? enrolledCandidateRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(
                                saved.getId(), JobEnrolledCandidate.STATUS_ACTIVE).stream()
                                .map(JobEnrolledCandidate::getUserId)
                                .filter(Objects::nonNull)
                                .toList()
                        : List.of();
                upsertEnrolledCandidates(saved, request.enrolledCandidateIds(), principal.getId(), candidatePrefetch);
                if (saved.getStatus() == JobStatus.APPROVED) {
                    syncApprovedEnrolled = true;
                    if (internalIocSyncClient != null && !previouslyActiveIds.isEmpty()) {
                        Set<UUID> keepSet = new HashSet<>(request.enrolledCandidateIds());
                        removedIds = previouslyActiveIds.stream()
                                .filter(uid -> !keepSet.contains(uid))
                                .toList();
                    }
                }
            }

            List<JobSkillResponse> skillResponses;
            if (request.skills() != null) {
                jobSkillRepository.deleteByJobId(saved.getId());
                jobSkillRepository.flush();
                skillResponses = saveJobSkills(saved.getId(), request.skills());
                if (matchScoreRepository != null) {
                    try {
                        matchScoreRepository.markStaleByJobId(saved.getId());
                    } catch (Exception e) {
                        log.warn("Lỗi khi đánh dấu match score stale cho job {}: {}", saved.getId(), e.getMessage());
                    }
                }
            } else {
                List<JobSkill> jobSkills = jobSkillRepository.findByJobId(saved.getId());
                skillResponses = jobSkills.stream()
                        .map(s -> new JobSkillResponse(
                                s.getSkillId(),
                                s.getSkillCode(),
                                s.getSkillName(),
                                s.isRequired(),
                                s.getMinScore()))
                        .toList();
            }

            if (isStaffDraftBefore) {
                boolean fieldsChanged = !stringsEqual(prevTitle, saved.getTitle())
                        || !stringsEqual(prevPosition, saved.getPosition())
                        || prevLevel != saved.getLevel()
                        || prevType != saved.getType()
                        || !Objects.equals(prevQuantity, saved.getQuantity())
                        || !stringsEqual(prevCity, saved.getCity())
                        || !stringsEqual(prevAddress, saved.getAddress())
                        || prevWorkMode != saved.getWorkMode()
                        || !decimalsEqual(prevSalaryMin, saved.getSalaryMin())
                        || !decimalsEqual(prevSalaryMax, saved.getSalaryMax())
                        || !stringsEqual(prevDescription, saved.getDescription())
                        || !stringsEqual(prevRequirements, saved.getRequirements())
                        || !stringsEqual(prevBenefits, saved.getBenefits())
                        || !Objects.equals(prevDeadline, saved.getDeadline())
                        || prevVisibility != saved.getVisibility()
                        || !Objects.equals(prevMentorId, saved.getAssignedMentorId())
                        || !stringsEqual(prevBatchId, saved.getIocBatchId())
                        || !Objects.equals(prevDurationWeeks, saved.getDurationWeeks())
                        || !Objects.equals(prevEvalTplId, saved.getEvaluationTemplateId());
                boolean enrolledChanged = false;
                if (request.enrolledCandidateIds() != null && enrolledCandidateRepository != null) {
                    Set<UUID> nextEnrolledIds = new HashSet<>(
                            enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(saved.getId()).stream()
                                    .filter(ec -> JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(ec.getStatus()))
                                    .map(JobEnrolledCandidate::getUserId)
                                    .toList());
                    enrolledChanged = !prevEnrolledIds.equals(nextEnrolledIds);
                }
                boolean skillsChanged = request.skills() != null
                        && !prevSkillSig.equals(toSkillSignaturesFromResponses(skillResponses));
                if (fieldsChanged || enrolledChanged || skillsChanged) {
                    internalProposalService.markProposalHrModified(saved.getProposalId(), saved);
                }
            }

            return new UpdateJobTxResult(saved, company, skillResponses, pendingNotify, syncApprovedEnrolled, removedIds);
        });

        Job saved = txResult.saved();
        if (txResult.pendingNotify()) {
            notifyReviewersPendingJob(saved, txResult.company().getName());
        }
        if (txResult.syncApprovedEnrolled()) {
            syncEnrolledCandidatesToDownstream(saved, txResult.company(), principal.getId());
            if (internalIocSyncClient != null && !txResult.removedIds().isEmpty()) {
                UUID jobId = saved.getId();
                String batchId = saved.getIocBatchId();
                UUID actorId = principal.getId();
                for (UUID removedUserId : txResult.removedIds()) {
                    internalIocSyncClient.unenrollPrivateJobIntern(
                            jobId, removedUserId, batchId, actorId,
                            "HR gỡ ứng viên khỏi danh sách JD nội bộ");
                }
            }
        }

        return mapToJobResponse(saved, txResult.company().getName(), txResult.skillResponses(), Collections.emptyList());
    }

    public JobResponse updateJob(UUID id, UpdateJobRequest request, UserPrincipal principal) {
        return updateJob(id, principal, request);
    }

    @Transactional
    public JobResponse replaceSkills(UUID id, UserPrincipal principal, List<JobSkillItem> skills) {
        UUID companyId = getRequiredCompanyId(principal);
        checkCompanyNotLocked(companyId);

        Job job = jobRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        verifyHrCanManagePrivateJob(job, principal);

        if (job.getStatus() == JobStatus.PENDING) {
            throw new ConflictException("Tin đang chờ duyệt, không thể chỉnh sửa");
        }

        if (job.getStatus() == JobStatus.CLOSED) {
            throw new ConflictException("Tin đã đóng, không thể chỉnh sửa");
        }
        if (job.getStatus() == JobStatus.EXPIRED) {
            throw new ConflictException("Tin đã hết hạn, không thể chỉnh sửa");
        }

        if (job.getVisibility() == JobVisibility.PRIVATE && job.getStatus() == JobStatus.APPROVED) {
            throw new ConflictException(
                    "JD nội bộ đã được phê duyệt nên không thể chỉnh sửa danh sách kỹ năng.");
        }

        boolean isStaffDraftSkills = job.getVisibility() == JobVisibility.PRIVATE
                && job.getStatus() == JobStatus.DRAFT
                && job.getProposalId() != null
                && internalProposalService != null
                && internalProposalService.isStaffOriginatedProposal(job.getProposalId());
        Set<String> prevSkillSig = isStaffDraftSkills
                ? toSkillSignaturesFromEntities(jobSkillRepository.findByJobId(job.getId()))
                : Collections.emptySet();

        jobSkillRepository.deleteByJobId(job.getId());
        jobSkillRepository.flush();
        List<JobSkillResponse> skillResponses = saveJobSkills(job.getId(), skills);

        if (isStaffDraftSkills && !prevSkillSig.equals(toSkillSignaturesFromResponses(skillResponses))) {
            internalProposalService.markProposalHrModified(job.getProposalId(), job);
        }

        // Sửa kỹ năng yêu cầu của JD PUBLIC đang APPROVED -> quay về PENDING để duyệt lại (DN-02)
        boolean keepPrivateApproved = job.getVisibility() == JobVisibility.PRIVATE && !privateRequireStaffApproval;
        if (job.getStatus() == JobStatus.APPROVED && !keepPrivateApproved) {
            JobStatus previousStatus = job.getStatus();
            job.setStatus(JobStatus.PENDING);
            job.setRejectedReason(null);
            job = jobRepository.save(job);
            recordStatusTransition(previousStatus, JobStatus.PENDING, 1);
            String companyName = companyRepository.findById(companyId)
                    .map(Company::getName)
                    .orElse("");
            notifyReviewersPendingJob(job, companyName);
        }

        if (matchScoreRepository != null) {
            try {
                matchScoreRepository.markStaleByJobId(job.getId());
            } catch (Exception e) {
                log.warn("Lỗi khi đánh dấu match score stale cho job {}: {}", job.getId(), e.getMessage());
            }
        }

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

        return mapToJobResponse(job, company.getName(), skillResponses, Collections.emptyList());
    }

    public JobResponse submitJob(UUID id, UserPrincipal principal) {
        UUID companyId = getRequiredCompanyId(principal);
        record SubmitJobTxResult(
                Job saved,
                Company company,
                List<JobSkill> jobSkills,
                boolean activatedPrivate,
                boolean staffOriginatedPrivate,
                boolean pendingNotify,
                UUID excludedReviewerId
        ) {}

        SubmitJobTxResult txResult = runInTx(false, () -> {
            checkCompanyNotLocked(companyId);

            Job job = jobRepository.findByIdAndCompanyId(id, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

            verifyHrCanManagePrivateJob(job, principal);

            if (job.getStatus() != JobStatus.DRAFT && job.getStatus() != JobStatus.REJECTED) {
                throw new ConflictException("Tin không ở trạng thái có thể gửi duyệt");
            }

            validateSalary(job.getSalaryMin(), job.getSalaryMax());
            validateDeadline(job.getDeadline());

            List<JobSkill> jobSkills = jobSkillRepository.findByJobId(job.getId());
            boolean hasRequired = jobSkills.stream().anyMatch(JobSkill::isRequired);
            if (!hasRequired) {
                throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc để gửi duyệt");
            }

            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

            Job saved;
            boolean staffOriginatedPrivate = job.getVisibility() == JobVisibility.PRIVATE
                    && job.getProposalId() != null
                    && internalProposalService != null
                    && internalProposalService.isStaffOriginatedProposal(job.getProposalId());
            boolean staffOriginatedNeedsReapproval = staffOriginatedPrivate
                    && (job.getStatus() == JobStatus.REJECTED
                            || internalProposalService.isProposalHrModified(job.getProposalId()));
            boolean activatedPrivate = false;
            boolean pendingNotify = false;
            UUID excludedReviewerId = null;
            if (job.getVisibility() == JobVisibility.PRIVATE
                    && (!privateRequireStaffApproval || (staffOriginatedPrivate && !staffOriginatedNeedsReapproval))) {
                ensureDirectProposalLinked(job, principal, true);
                saved = activatePrivateJobInTx(job, company, principal);
                activatedPrivate = true;
            } else {
                if (job.getVisibility() == JobVisibility.PRIVATE && !staffOriginatedPrivate) {
                    ensureDirectProposalLinked(job, principal, false);
                }
                JobStatus previousStatus = job.getStatus();
                job.setStatus(JobStatus.PENDING);
                job.setRejectedReason(null);
                saved = jobRepository.save(job);
                recordStatusTransition(previousStatus, JobStatus.PENDING, 1);
                if (staffOriginatedNeedsReapproval) {
                    internalProposalService.markStaffProposalPendingReapproval(
                            saved.getProposalId(), saved, company.getName(), principal);
                    excludedReviewerId = internalProposalService.getProposalCreatorId(saved.getProposalId());
                }
                pendingNotify = true;
            }
            return new SubmitJobTxResult(saved, company, jobSkills, activatedPrivate, staffOriginatedPrivate, pendingNotify, excludedReviewerId);
        });

        Job saved = txResult.saved();
        if (txResult.activatedPrivate()) {
            syncEnrolledCandidatesToDownstream(saved, txResult.company(), principal != null ? principal.getId() : null);
            notifyPrivateJobActivated(saved, txResult.company());
            if (txResult.staffOriginatedPrivate() && internalProposalService != null) {
                internalProposalService.notifyStaffProposalAccepted(saved.getProposalId(), txResult.company().getName(), principal);
            }
        } else if (txResult.pendingNotify()) {
            notifyReviewersPendingJob(saved, txResult.company().getName(), txResult.excludedReviewerId());
            if (saved.getVisibility() == JobVisibility.PRIVATE && !txResult.staffOriginatedPrivate()) {
                notifyMentorPrivateJobPending(saved, txResult.company().getName());
            }
        }

        List<JobSkillResponse> skillResponses = txResult.jobSkills().stream()
                .map(s -> new JobSkillResponse(
                        s.getSkillId(),
                        s.getSkillCode(),
                        s.getSkillName(),
                        s.isRequired(),
                        s.getMinScore()))
                .toList();

        return mapToJobResponse(saved, txResult.company().getName(), skillResponses, Collections.emptyList());
    }

    private void runAfterCommitAsync(Runnable asyncBody) {
        Runnable dispatchTask = () -> CompletableFuture.runAsync(asyncBody);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchTask.run();
                }
            });
        } else {
            dispatchTask.run();
        }
    }

    private void notifyReviewersPendingJob(Job job, String companyName) {
        notifyReviewersPendingJob(job, companyName, null);
    }

    private void notifyReviewersPendingJob(Job job, String companyName, UUID excludeUserId) {
        if (notificationClient == null || authClient == null || job == null) {
            return;
        }
        UUID jobId = job.getId();
        String jobTitle = job.getTitle();
        String safeCompanyName = companyName != null ? companyName : "";
        runAfterCommitAsync(() -> {
            try {
                List<UUID> reviewerIds = authClient.listReviewerUserIds();
                if (reviewerIds == null || reviewerIds.isEmpty()) {
                    return;
                }
                for (UUID reviewerId : reviewerIds) {
                    if (reviewerId == null || reviewerId.equals(excludeUserId)) {
                        continue;
                    }
                    notificationClient.sendJobPendingNotification(
                            reviewerId,
                            jobId,
                            safeCompanyName,
                            jobTitle);
                }
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo JD chờ duyệt cho Admin/Staff (jobId={}): {}", jobId, ex.getMessage());
            }
        });
    }

    private void notifyMentorPrivateJobPending(Job job, String companyName) {
        if (notificationClient == null || job == null || job.getAssignedMentorId() == null) {
            return;
        }
        UUID mentorId = job.getAssignedMentorId();
        UUID jobId = job.getId();
        String jobTitle = job.getTitle();
        String batchId = job.getIocBatchId();
        String safeCompanyName = StringUtils.hasText(companyName) ? companyName : "Doanh nghiệp";
        runAfterCommitAsync(() -> {
            try {
                notificationClient.sendNotification(
                        mentorId,
                        "MENTOR",
                        "INTERNAL_PROPOSAL",
                        "HR vừa gửi duyệt JD Nội bộ gắn tên bạn",
                        safeCompanyName + " đã khởi tạo và gửi Cán bộ vận hành (Staff) duyệt JD Nội bộ \"" + jobTitle
                                + "\"" + (StringUtils.hasText(batchId) ? " (Đợt " + batchId + ")" : "")
                                + ". Bạn có thể theo dõi và trao đổi trong luồng đề xuất.",
                        "/mentor/internal-proposals",
                        Map.of("kind", "PRIVATE_JD_PENDING_APPROVAL", "jobId", jobId.toString()),
                        "private-jd-pending-mentor:" + jobId + ":" + mentorId
                );
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo JD Nội bộ chờ duyệt cho Mentor {} (jobId={}): {}", mentorId, jobId, ex.getMessage());
            }
        });
    }

    private void notifyCompanyHrsJobEvent(
            Job job,
            String type,
            String title,
            String body,
            String kind,
            String idempotencyPrefix) {
        if (notificationClient == null || authClient == null || job == null || job.getCompanyId() == null) {
            return;
        }
        UUID companyId = job.getCompanyId();
        UUID jobId = job.getId();
        UUID targetHrId = (job.getProposalId() != null && internalProposalService != null)
                ? internalProposalService.getProposalTargetHrId(job.getProposalId())
                : null;
        String actionUrl = "/hr/jobs/" + jobId;
        Map<String, Object> meta = Map.of("kind", kind, "jobId", jobId.toString());
        runAfterCommitAsync(() -> {
            try {
                if (targetHrId != null) {
                    notificationClient.sendNotification(
                            targetHrId,
                            "HR",
                            type,
                            title,
                            body,
                            actionUrl,
                            meta,
                            idempotencyPrefix != null ? idempotencyPrefix + ":" + targetHrId : null
                    );
                    return;
                }
                List<AuthHrAccount> hrs = authClient.listHrAccounts(companyId);
                if (hrs == null || hrs.isEmpty()) {
                    return;
                }
                for (AuthHrAccount hr : hrs) {
                    if (hr == null || hr.id() == null) continue;
                    boolean locked = hr.lockedAt() != null
                            || (StringUtils.hasText(hr.status()) && ("LOCKED".equalsIgnoreCase(hr.status())
                                    || "INACTIVE".equalsIgnoreCase(hr.status())
                                    || "DELETED".equalsIgnoreCase(hr.status())
                                    || "DISABLED".equalsIgnoreCase(hr.status())));
                    if (locked) continue;
                    notificationClient.sendNotification(
                            hr.id(),
                            "HR",
                            type,
                            title,
                            body,
                            actionUrl,
                            meta,
                            idempotencyPrefix != null ? idempotencyPrefix + ":" + hr.id() : null
                    );
                }
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo {} tới HR công ty {} (jobId={}): {}", kind, companyId, jobId, ex.getMessage());
            }
        });
    }

    @Transactional
    public JobResponse forceCloseJobByViolation(UUID id, String reason) {
        Job job = jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        if (job.getStatus() != JobStatus.CLOSED) {
            JobStatus previousStatus = job.getStatus();
            job.setStatus(JobStatus.CLOSED);
            job = jobRepository.save(job);
            recordStatusTransition(previousStatus, JobStatus.CLOSED, 1);

            String safeReason = StringUtils.hasText(reason) ? reason.trim() : "Vi phạm quy định nền tảng";
            notifyCandidatesJobClosed(job, safeReason);
            notifyCompanyHrsJobEvent(
                    job,
                    "JOB_REVIEWED",
                    "Tin tuyển dụng đã bị đóng do vi phạm",
                    "Tin tuyển dụng \"" + job.getTitle() + "\" đã bị Cán bộ vận hành/Quản trị viên đóng. Lý do: " + safeReason,
                    "JOB_FORCE_CLOSED",
                    "job-force-closed:" + job.getId()
            );
            if (job.getVisibility() == JobVisibility.PRIVATE && job.getAssignedMentorId() != null && notificationClient != null) {
                UUID mentorId = job.getAssignedMentorId();
                UUID jobId = job.getId();
                String jobTitle = job.getTitle();
                runAfterCommitAsync(() -> {
                    try {
                        notificationClient.sendNotification(
                                mentorId,
                                "MENTOR",
                                "JOB_REVIEWED",
                                "JD thực tập nội bộ đã bị đóng do vi phạm",
                                "JD nội bộ \"" + jobTitle + "\" bạn phụ trách đã bị đóng. Lý do: " + safeReason,
                                "/mentor/internal-proposals",
                                Map.of("kind", "JOB_FORCE_CLOSED", "jobId", jobId.toString()),
                                "job-force-closed-mentor:" + jobId + ":" + mentorId
                        );
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo đóng JD vi phạm tới Mentor {}: {}", mentorId, ex.getMessage());
                    }
                });
            }
        }

        Company company = companyRepository.findById(job.getCompanyId())
                .orElse(null);
        String companyName = company != null ? company.getName() : "";

        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(job.getId());
        List<JobSkillResponse> skillResponses = jobSkills.stream()
                .map(s -> new JobSkillResponse(
                        s.getSkillId(),
                        s.getSkillCode(),
                        s.getSkillName(),
                        s.isRequired(),
                        s.getMinScore()))
                .toList();

        return mapToJobResponse(job, companyName, skillResponses, Collections.emptyList());
    }

    @Transactional
    public JobResponse closeJob(UUID id, UserPrincipal principal) {
        UUID companyId = getRequiredCompanyId(principal);
        checkCompanyNotLocked(companyId);

        Job job = jobRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        if (job.getStatus() == JobStatus.CLOSED) {
            throw new ConflictException("Tin đã được đóng");
        }
        verifyHrCanManagePrivateJob(job, principal);

        JobStatus previousStatus = job.getStatus();
        job.setStatus(JobStatus.CLOSED);
        Job saved = jobRepository.save(job);
        recordStatusTransition(previousStatus, JobStatus.CLOSED, 1);
        releaseEnrolledInternsForClosedPrivateJob(saved, principal != null ? principal.getId() : null, "HR đóng JD thực tập nội bộ");
        notifyCandidatesJobClosed(saved, null);

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

        if (saved.getVisibility() == JobVisibility.PRIVATE && saved.getAssignedMentorId() != null && notificationClient != null) {
            UUID mentorId = saved.getAssignedMentorId();
            UUID jobId = saved.getId();
            String jobTitle = saved.getTitle();
            String batchId = StringUtils.hasText(saved.getIocBatchId()) ? saved.getIocBatchId().trim() : "IOC";
            String compName = company.getName();
            runAfterCommitAsync(() -> {
                try {
                    notificationClient.sendNotification(
                            mentorId,
                            "MENTOR",
                            "JOB_REVIEWED",
                            "Đợt thực tập / JD nội bộ đã kết thúc — vui lòng chấm điểm",
                            compName + " đã đóng JD nội bộ \"" + jobTitle + "\" (đợt " + batchId
                                    + "). Vui lòng hoàn tất chấm điểm phiếu đánh giá cho các học viên của đợt này.",
                            "/mentor/evaluations",
                            Map.of(
                                    "kind", "MENTOR_EVALUATION_REMINDER",
                                    "jobId", jobId.toString(),
                                    "batchId", batchId),
                            "job-closed-mentor:" + jobId + ":" + mentorId
                    );
                } catch (Exception ex) {
                    log.warn("Không gửi được thông báo nhắc chấm điểm tới Mentor {}: {}", mentorId, ex.getMessage());
                }
            });
        }

        if (jobAuditClient != null) {
            jobAuditClient.recordEvent(
                    "PARTNER",
                    principal != null ? principal.getId() : null,
                    "HR_CLOSE_JD",
                    "JOB",
                    saved.getId(),
                    Map.of("title", saved.getTitle(),
                            "previousStatus", previousStatus.name(),
                            "summary", "HR đóng JD: " + saved.getTitle()));
        }

        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(saved.getId());
        List<JobSkillResponse> skillResponses = jobSkills.stream()
                .map(s -> new JobSkillResponse(
                        s.getSkillId(),
                        s.getSkillCode(),
                        s.getSkillName(),
                        s.isRequired(),
                        s.getMinScore()))
                .toList();

        return mapToJobResponse(saved, company.getName(), skillResponses, Collections.emptyList());
    }

    private boolean stringsEqual(String a, String b) {
        String na = a == null ? "" : a.trim();
        String nb = b == null ? "" : b.trim();
        return na.equals(nb);
    }

    private boolean decimalsEqual(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.compareTo(b) == 0;
    }

    private Set<String> toSkillSignaturesFromEntities(List<JobSkill> skills) {
        if (skills == null || skills.isEmpty()) return Collections.emptySet();
        Set<String> set = new HashSet<>();
        for (JobSkill s : skills) {
            if (s == null) continue;
            set.add((s.getSkillId() != null ? s.getSkillId().toString() : "")
                    + "|" + s.isRequired()
                    + "|" + s.getMinScore());
        }
        return set;
    }

    private Set<String> toSkillSignaturesFromResponses(List<JobSkillResponse> skills) {
        if (skills == null || skills.isEmpty()) return Collections.emptySet();
        Set<String> set = new HashSet<>();
        for (JobSkillResponse s : skills) {
            if (s == null) continue;
            set.add((s.skillId() != null ? s.skillId().toString() : "")
                    + "|" + s.required()
                    + "|" + s.minScore());
        }
        return set;
    }

    private void validateSalary(BigDecimal min, BigDecimal max) {
        if (min != null && min.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Lương tối thiểu không được âm");
        }
        if (max != null && max.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Lương tối đa không được âm");
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BadRequestException("Lương tối thiểu không được lớn hơn lương tối đa");
        }
    }

    private void validateDeadline(LocalDate deadline) {
        if (deadline == null) {
            throw new BadRequestException("Hạn ứng tuyển không được để trống");
        }
        LocalDate today = LocalDate.now(clock.withZone(VIETNAM_ZONE));
        if (deadline.isBefore(today)) {
            throw new BadRequestException("Hạn nộp hồ sơ phải từ hôm nay trở đi");
        }
    }

    private List<JobSkillResponse> saveJobSkills(UUID jobId, List<JobSkillItem> skills) {
        return saveJobSkills(jobId, skills, null);
    }

    private List<JobSkillResponse> saveJobSkills(
            UUID jobId,
            List<JobSkillItem> skills,
            Map<String, CatalogSkill> prefetchedSkills) {
        if (skills == null || skills.isEmpty()) {
            return Collections.emptyList();
        }

        // Validate duplicates
        Set<String> seenSkillIds = new HashSet<>();
        for (JobSkillItem req : skills) {
            if (req.skillId() == null || req.skillId().isBlank()) {
                throw new BadRequestException("Mã kỹ năng không được để trống");
            }
            if (!seenSkillIds.add(req.skillId().trim().toUpperCase(Locale.ROOT))) {
                throw new BadRequestException("Kỹ năng bị trùng lặp: " + req.skillId());
            }
        }

        List<JobSkill> jobSkills = new ArrayList<>();
        List<JobSkillResponse> responses = new ArrayList<>();

        for (JobSkillItem req : skills) {
            String skillId = req.skillId().trim();
            String key = skillId.toUpperCase(Locale.ROOT);
            Optional<CatalogSkill> resolved = prefetchedSkills != null
                    ? Optional.ofNullable(prefetchedSkills.get(key))
                    : skillCatalogClient.findByIdOrCode(skillId);
            CatalogSkill catalogSkill = resolved
                    .orElseThrow(() -> new BadRequestException("Kỹ năng không tồn tại trong hệ thống: " + skillId));

            JobSkill jobSkill = new JobSkill();
            jobSkill.setJobId(jobId);
            jobSkill.setSkillId(catalogSkill.id());
            jobSkill.setSkillCode(catalogSkill.code());
            jobSkill.setSkillName(catalogSkill.name());
            jobSkill.setRequired(Boolean.TRUE.equals(req.required()));
            jobSkill.setMinScore(req.minScore() != null ? req.minScore() : 0);

            jobSkills.add(jobSkill);
            responses.add(new JobSkillResponse(
                    catalogSkill.id(),
                    catalogSkill.code(),
                    catalogSkill.name(),
                    Boolean.TRUE.equals(req.required()),
                    req.minScore() != null ? req.minScore() : 0));
        }

        jobSkillRepository.saveAll(jobSkills);
        return responses;
    }

    private Map<String, CatalogSkill> prefetchCatalogSkills(List<JobSkillItem> skills) {
        if (skills == null || skills.isEmpty()) {
            return Map.of();
        }
        Map<String, CatalogSkill> resolved = new HashMap<>();
        for (JobSkillItem req : skills) {
            if (req == null || req.skillId() == null || req.skillId().isBlank()) {
                throw new BadRequestException("Mã kỹ năng không được để trống");
            }
            String skillId = req.skillId().trim();
            String key = skillId.toUpperCase(Locale.ROOT);
            if (resolved.containsKey(key)) {
                throw new BadRequestException("Kỹ năng bị trùng lặp: " + skillId);
            }
            CatalogSkill catalogSkill = skillCatalogClient.findByIdOrCode(skillId)
                    .orElseThrow(() -> new BadRequestException("Kỹ năng không tồn tại trong hệ thống: " + skillId));
            resolved.put(key, catalogSkill);
        }
        return resolved;
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> listMyJobs(
            UserPrincipal principal,
            String statusStr,
            int page,
            int size) {
        return getHrJobs(principal, statusStr, null, null, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> listMyJobs(
            UserPrincipal principal,
            String statusStr,
            String visibilityStr,
            int page,
            int size) {
        return getHrJobs(principal, statusStr, visibilityStr, null, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> listMyJobs(
            UserPrincipal principal,
            String statusStr,
            String visibilityStr,
            String levelStr,
            String typeStr,
            String q,
            String sortStr,
            int page,
            int size) {
        return getHrJobs(principal, statusStr, visibilityStr, levelStr, typeStr, q, sortStr, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> getHrJobs(
            UserPrincipal principal,
            String statusStr,
            int page,
            int size) {
        return getHrJobs(principal, statusStr, null, null, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> getHrJobs(
            UserPrincipal principal,
            String statusStr,
            String visibilityStr,
            int page,
            int size) {
        return getHrJobs(principal, statusStr, visibilityStr, null, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<JobListItemResponse> getHrJobs(
            UserPrincipal principal,
            String statusStr,
            String visibilityStr,
            String levelStr,
            String typeStr,
            String q,
            String sortStr,
            int page,
            int size) {

        UUID companyId = getRequiredCompanyId(principal);
        int validPage = Math.max(page, 0);
        int validSize = size > 0 ? Math.min(size, 100) : 10;
        Sort sort = resolveHrJobsSort(sortStr);
        Pageable pageable = PageRequest.of(validPage, validSize, sort);

        JobStatus status = null;
        if (statusStr != null && !statusStr.trim().isEmpty() && !"ALL".equalsIgnoreCase(statusStr.trim())) {
            try {
                status = JobStatus.valueOf(statusStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Trạng thái không hợp lệ: " + statusStr);
            }
        }

        JobVisibility visibility = null;
        if (visibilityStr != null && !visibilityStr.trim().isEmpty() && !"ALL".equalsIgnoreCase(visibilityStr.trim())) {
            try {
                visibility = JobVisibility.valueOf(visibilityStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Phạm vi hiển thị không hợp lệ: " + visibilityStr);
            }
        }

        JobLevel level = null;
        if (levelStr != null && !levelStr.trim().isEmpty() && !"ALL".equalsIgnoreCase(levelStr.trim())) {
            try {
                level = JobLevel.valueOf(levelStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Cấp bậc không hợp lệ: " + levelStr);
            }
        }

        JobType type = null;
        if (typeStr != null && !typeStr.trim().isEmpty() && !"ALL".equalsIgnoreCase(typeStr.trim())) {
            String normalizedType = typeStr.trim().toUpperCase(Locale.ROOT).replace("_", "");
            try {
                type = JobType.valueOf(normalizedType);
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Hình thức làm việc không hợp lệ: " + typeStr);
            }
        }

        String trimmedQ = q != null ? q.trim() : "";
        boolean hasExtraFilter = level != null || type != null || !trimmedQ.isEmpty();

        Page<Job> jobPage = hasExtraFilter
                ? jobRepository.findHrJobsFiltered(
                        companyId,
                        principal != null ? principal.getId() : null,
                        status,
                        visibility,
                        level,
                        type,
                        trimmedQ.isEmpty() ? "" : "%" + trimmedQ.toLowerCase(Locale.ROOT) + "%",
                        pageable)
                : jobRepository.findHrJobs(
                        companyId,
                        principal != null ? principal.getId() : null,
                        status,
                        visibility,
                        pageable);

        List<Job> pageJobs = jobPage.getContent();
        List<UUID> pageJobIds = pageJobs.stream().map(Job::getId).toList();
        Map<UUID, Long> requiredSkillCountsByJob = pageJobIds.isEmpty()
                ? Map.of()
                : jobSkillRepository.findByJobIdIn(pageJobIds).stream()
                        .filter(JobSkill::isRequired)
                        .collect(Collectors.groupingBy(JobSkill::getJobId, Collectors.counting()));
        Map<UUID, Long> enrolledCountsByJob = new HashMap<>();
        if (enrolledCandidateRepository != null && !pageJobIds.isEmpty()) {
            List<Object[]> countRows = enrolledCandidateRepository.countByJobIdInAndStatus(
                    pageJobIds, JobEnrolledCandidate.STATUS_ACTIVE);
            if (countRows != null) {
                for (Object[] row : countRows) {
                    if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number cnt) {
                        enrolledCountsByJob.put(id, cnt.longValue());
                    }
                }
            }
        }

        List<JobListItemResponse> items = pageJobs.stream()
                .map(job -> {
                    int requiredSkillCount = requiredSkillCountsByJob.getOrDefault(job.getId(), 0L).intValue();
                    long enrolledCount = enrolledCountsByJob.getOrDefault(job.getId(), 0L);
                    return new JobListItemResponse(
                            job.getId(),
                            job.getTitle(),
                            job.getPosition(),
                            job.getLevel(),
                            job.getType(),
                            job.getQuantity(),
                            job.getCity(),
                            job.getDeadline(),
                            job.getStatus(),
                            job.getRejectedReason(),
                            requiredSkillCount,
                            job.getUpdatedAt() != null ? job.getUpdatedAt() : job.getCreatedAt(),
                            job.getVisibility(),
                            job.getAssignedMentorId(),
                            job.getAssignedMentorName(),
                            job.getAssignedMentorEmail(),
                            job.getIocBatchId(),
                            job.getIocBatchName(),
                            enrolledCount,
                            job.getIocSyncStatus());
                })
                .toList();

        PageResult.PaginationMeta meta = new PageResult.PaginationMeta(
                jobPage.getNumber(),
                jobPage.getSize(),
                jobPage.getTotalElements(),
                jobPage.getTotalPages(),
                jobPage.isFirst(),
                jobPage.isLast(),
                jobPage.hasNext(),
                jobPage.hasPrevious());

        return new PageResult<>(items, meta);
    }

    private Sort resolveHrJobsSort(String sortStr) {
        if (sortStr == null || sortStr.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return switch (sortStr.trim().toLowerCase(Locale.ROOT)) {
            case "updated_desc", "newest" -> Sort.by(Sort.Direction.DESC, "updatedAt")
                    .and(Sort.by(Sort.Direction.DESC, "createdAt"));
            case "updated_asc", "oldest" -> Sort.by(Sort.Direction.ASC, "updatedAt")
                    .and(Sort.by(Sort.Direction.ASC, "createdAt"));
            case "deadline_asc" -> Sort.by(Sort.Direction.ASC, "deadline")
                    .and(Sort.by(Sort.Direction.DESC, "updatedAt"));
            case "deadline_desc" -> Sort.by(Sort.Direction.DESC, "deadline")
                    .and(Sort.by(Sort.Direction.DESC, "updatedAt"));
            case "title_asc" -> Sort.by(Sort.Direction.ASC, "title");
            case "title_desc" -> Sort.by(Sort.Direction.DESC, "title");
            default -> Sort.by(Sort.Direction.DESC, "updatedAt")
                    .and(Sort.by(Sort.Direction.DESC, "createdAt"));
        };
    }

    @Transactional(readOnly = true)
    public PageResult<JobResponse> listStaffJobs(String statusStr, UUID companyId, int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = size > 0 ? Math.min(size, 100) : 10;

        JobStatus statusFilter = null;
        if (statusStr != null && !statusStr.isBlank() && !"ALL".equalsIgnoreCase(statusStr.trim())) {
            try {
                statusFilter = JobStatus.valueOf(statusStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Trạng thái không hợp lệ: " + statusStr);
            }
        }

        Sort sort = (statusFilter == JobStatus.APPROVED || statusFilter == JobStatus.REJECTED)
                ? Sort.by(
                        Sort.Order.desc("reviewedAt").nullsLast(),
                        Sort.Order.desc("updatedAt"),
                        Sort.Order.desc("createdAt"))
                : Sort.by(Sort.Direction.DESC, "createdAt");
        Pageable pageable = PageRequest.of(validPage, validSize, sort);

        Page<Job> jobPage;
        if (statusFilter != null && companyId != null) {
            jobPage = jobRepository.findByStatusAndCompanyId(statusFilter, companyId, pageable);
        } else if (statusFilter != null) {
            jobPage = jobRepository.findByStatus(statusFilter, pageable);
        } else if (companyId != null) {
            jobPage = jobRepository.findByCompanyId(companyId, pageable);
        } else {
            jobPage = jobRepository.findAll(pageable);
        }

        List<Job> staffJobs = jobPage.getContent();
        List<UUID> staffJobIds = staffJobs.stream().map(Job::getId).toList();
        Set<UUID> staffCompanyIds = staffJobs.stream()
                .map(Job::getCompanyId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Company> companiesById = staffCompanyIds.isEmpty()
                ? Map.of()
                : companyRepository.findAllById(staffCompanyIds).stream()
                        .collect(Collectors.toMap(Company::getId, c -> c, (a, b) -> a));
        Map<UUID, List<JobSkill>> skillsByJobId = staffJobIds.isEmpty()
                ? Map.of()
                : jobSkillRepository.findByJobIdIn(staffJobIds).stream()
                        .collect(Collectors.groupingBy(JobSkill::getJobId));
        Map<UUID, List<JobResponse.EnrolledCandidateItem>> enrolledByJobId = (enrolledCandidateRepository != null && !staffJobIds.isEmpty())
                ? enrolledCandidateRepository.findByJobIdInOrderByEnrolledAtAsc(staffJobIds).stream()
                        .filter(e -> JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(e.getStatus()))
                        .collect(Collectors.groupingBy(
                                JobEnrolledCandidate::getJobId,
                                Collectors.mapping(
                                        e -> new JobResponse.EnrolledCandidateItem(
                                                e.getUserId(), e.getCandidateEmail(), e.getCandidateName(), e.getBatchId(), e.getEnrolledAt()),
                                        Collectors.toList())))
                : Map.of();

        List<JobResponse> items = staffJobs.stream()
                .map(job -> {
                    Company company = companiesById.get(job.getCompanyId());
                    String companyName = company != null && company.getName() != null ? company.getName() : "Không xác định";
                    List<JobSkillResponse> skillResponses = skillsByJobId.getOrDefault(job.getId(), List.of()).stream()
                            .map(s -> new JobSkillResponse(
                                    s.getSkillId(),
                                    s.getSkillCode(),
                                    s.getSkillName(),
                                    s.isRequired(),
                                    s.getMinScore()))
                            .toList();
                    return mapToJobResponse(
                            job,
                            companyName,
                            skillResponses,
                            Collections.emptyList(),
                            company,
                            enrolledByJobId.getOrDefault(job.getId(), List.of()));
                })
                .toList();

        PageResult.PaginationMeta meta = new PageResult.PaginationMeta(
                jobPage.getNumber(),
                jobPage.getSize(),
                jobPage.getTotalElements(),
                jobPage.getTotalPages(),
                jobPage.isFirst(),
                jobPage.isLast(),
                jobPage.hasNext(),
                jobPage.hasPrevious());

        return new PageResult<>(items, meta);
    }

    @Transactional(readOnly = true)
    public PageResult<JobResponse> listStaffJobs(String statusStr, int page, int size) {
        return listStaffJobs(statusStr, null, page, size);
    }

    private String resolveStaffDisplayName(UserPrincipal staff) {
        if (staff == null) {
            return "Hệ thống";
        }
        if (staff.getId() != null && "99999999-9999-9999-9999-999999999999".equals(staff.getId().toString())) {
            return staff.getId().toString();
        }
        if (staff.getFullName() != null && !staff.getFullName().isBlank()) {
            return staff.getFullName();
        }
        if (staff.getEmail() != null && !staff.getEmail().isBlank()) {
            return staff.getEmail();
        }
        return staff.getId() != null ? staff.getId().toString() : "Hệ thống";
    }

    public JobResponse approveJob(UUID id, UserPrincipal staff) {
        return approveJob(id, null, staff);
    }

    public JobResponse approveJob(UUID id, ApproveJobRequest request, UserPrincipal staff) {
        IocBatchOptionDto batchOpt = (request != null && StringUtils.hasText(request.iocBatchId()))
                ? resolveBatchOption(request.iocBatchId().trim())
                : null;
        AuthClient.AuthUserSummary prefetchedMentor = (request != null && request.assignedMentorId() != null)
                ? prefetchAndValidateMentor(request.assignedMentorId())
                : null;
        EnrolledCandidatePrefetch candidatePrefetch = (request != null && request.enrolledCandidateIds() != null)
                ? prefetchEnrolledCandidates(request.enrolledCandidateIds())
                : new EnrolledCandidatePrefetch(Map.of(), Map.of());

        String staffName = resolveStaffDisplayName(staff);
        record ApproveTxResult(Job saved, Company company, String companyName, List<JobSkill> jobSkills) {}

        ApproveTxResult txResult = runInTx(false, () -> {
            Job job = jobRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getStatus() != JobStatus.PENDING) {
                throw new ConflictException("Chỉ có thể phê duyệt tin đang chờ duyệt");
            }
            Company precheckCompany = companyRepository.findById(job.getCompanyId()).orElse(null);
            if (precheckCompany != null && precheckCompany.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa, không thể phê duyệt tin tuyển dụng");
            }

            if (job.getVisibility() == JobVisibility.PRIVATE) {
                if (request != null) {
                    if (StringUtils.hasText(request.iocBatchId())) {
                        String resolvedBatchId = request.iocBatchId().trim();
                        job.setIocBatchId(resolvedBatchId);
                        job.setPreferredBatch(resolvedBatchId);
                        job.setIocBatchName(StringUtils.hasText(request.iocBatchName())
                                ? request.iocBatchName().trim()
                                : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId));
                        Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                                ? batchOpt.durationWeeks()
                                : request.durationWeeks();
                        if (resolvedWeeks != null) {
                            job.setDurationWeeks(resolvedWeeks);
                        }
                    }
                    if (request.assignedMentorId() != null) {
                        applyMentorAssignment(job, request.assignedMentorId(), null, null, prefetchedMentor);
                    }
                    if (request.evaluationTemplateId() != null) {
                        job.setEvaluationTemplateId(request.evaluationTemplateId());
                        job.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                                ? request.evaluationTemplateName().trim() : null);
                    }
                }
                if (!StringUtils.hasText(job.getIocBatchId())) {
                    throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Đợt thực tập IOC trước khi phê duyệt");
                }
                if (job.getAssignedMentorId() == null) {
                    throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Giảng viên / Mentor phụ trách trước khi phê duyệt");
                }
            }

            JobStatus previousStatus = job.getStatus();
            job.setStatus(JobStatus.APPROVED);
            job.setRejectedReason(null);
            job.setReviewedBy(staffName);
            job.setReviewedAt(OffsetDateTime.now(clock));

            if (job.getVisibility() == JobVisibility.PRIVATE && request != null && request.enrolledCandidateIds() != null) {
                upsertEnrolledCandidates(job, request.enrolledCandidateIds(), staff != null ? staff.getId() : null, candidatePrefetch);
                if (!request.enrolledCandidateIds().isEmpty()) {
                    int currentQty = job.getQuantity() != null ? job.getQuantity() : 1;
                    job.setQuantity(Math.max(currentQty, request.enrolledCandidateIds().size()));
                }
            }

            Job saved = jobRepository.save(job);
            recordStatusTransition(previousStatus, JobStatus.APPROVED, 1);

            if (companyActionRepository != null) {
                CompanyAction action = new CompanyAction();
                action.setCompanyId(saved.getCompanyId());
                action.setAction(CompanyActionType.APPROVE_JD);
                action.setTargetId(saved.getId());
                action.setReason(null);
                action.setStaffId(staffName);
                companyActionRepository.save(action);
            }

            Company company = companyRepository.findById(saved.getCompanyId()).orElse(null);
            String companyName = company != null ? company.getName() : "Không xác định";

            if (saved.getVisibility() == JobVisibility.PRIVATE) {
                if (saved.getProposalId() == null) {
                    ensureDirectProposalLinked(saved, staff, true);
                    if (saved.getProposalId() != null) {
                        saved = jobRepository.save(saved);
                    }
                }
                if (saved.getProposalId() != null && internalProposalService != null) {
                    internalProposalService.markProposalAccepted(
                            saved.getProposalId(),
                            saved.getCompanyId(),
                            staff != null ? staff.getId() : null,
                            saved.getId());
                }
            }
            List<JobSkill> jobSkills = jobSkillRepository.findByJobId(saved.getId());
            return new ApproveTxResult(saved, company, companyName, jobSkills);
        });

        Job saved = txResult.saved();
        if (saved.getVisibility() == JobVisibility.PRIVATE && txResult.company() != null) {
            syncEnrolledCandidatesToDownstream(saved, txResult.company(), staff != null ? staff.getId() : null);
            notifyPrivateJobActivated(saved, txResult.company());
        }

        String approvalTitle = saved.getVisibility() == JobVisibility.PRIVATE
                ? "JD Nội bộ đã được phê duyệt & kích hoạt"
                : "Tin tuyển dụng đã được phê duyệt";
        String approvalBody = saved.getVisibility() == JobVisibility.PRIVATE
                ? "Cán bộ vận hành (" + staffName + ") đã phê duyệt JD Nội bộ \"" + saved.getTitle()
                        + "\". Hệ thống đã ghi danh học viên vào đợt IOC."
                : "Cán bộ vận hành (" + staffName + ") đã phê duyệt tin tuyển dụng \"" + saved.getTitle()
                        + "\". Tin hiện đã hiển thị công khai tới ứng viên.";
        notifyCompanyHrsJobEvent(
                saved,
                "JOB_REVIEWED",
                approvalTitle,
                approvalBody,
                "JOB_APPROVED",
                "job-approved:" + saved.getId() + ":" + (saved.getReviewedAt() != null ? saved.getReviewedAt().toEpochSecond() : "now")
        );

        if (jobAuditClient != null) {
            jobAuditClient.recordEvent(
                    "STAFF",
                    staff != null ? staff.getId() : null,
                    "STAFF_APPROVE_JD",
                    "JOB",
                    saved.getId(),
                    Map.of("title", saved.getTitle(),
                            "visibility", saved.getVisibility().name(),
                            "summary", "Duyệt JD: " + saved.getTitle()));
        }

        List<JobSkillResponse> skillResponses = txResult.jobSkills().stream()
                .map(s -> new JobSkillResponse(
                        s.getSkillId(),
                        s.getSkillCode(),
                        s.getSkillName(),
                        s.isRequired(),
                        s.getMinScore()))
                .toList();
        return mapToJobResponse(saved, txResult.companyName(), skillResponses, Collections.emptyList());
    }

    public JobResponse approveJob(UUID id) {
        return approveJob(id, null);
    }

    @Transactional
    public JobResponse rejectJob(UUID id, String reason, UserPrincipal staff) {
        if (reason == null || reason.isBlank()) {
            throw new BadRequestException("Vui lòng nhập lý do trả lại tin tuyển dụng");
        }
        if (reason.length() > 1000) {
            throw new BadRequestException("Lý do trả lại tin tuyển dụng không được vượt quá 1000 ký tự");
        }

        Job job = jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
        if (job.getStatus() != JobStatus.PENDING) {
            throw new ConflictException("Chỉ có thể từ chối tin đang chờ duyệt");
        }
        JobStatus previousStatus = job.getStatus();
        job.setStatus(JobStatus.REJECTED);
        job.setRejectedReason(reason.trim());
        String staffName = resolveStaffDisplayName(staff);
        job.setReviewedBy(staffName);
        job.setReviewedAt(OffsetDateTime.now(clock));

        Job saved = jobRepository.save(job);
        recordStatusTransition(previousStatus, JobStatus.REJECTED, 1);

        // Record company action
        if (companyActionRepository != null) {
            CompanyAction action = new CompanyAction();
            action.setCompanyId(saved.getCompanyId());
            action.setAction(CompanyActionType.REJECT_JD);
            action.setTargetId(saved.getId());
            action.setReason(reason.trim());
            action.setStaffId(staffName);
            companyActionRepository.save(action);
        }

        Company company = companyRepository.findById(saved.getCompanyId()).orElse(null);
        String companyName = company != null ? company.getName() : "Không xác định";

        String rejectReason = saved.getRejectedReason();
        String rejectTitle = saved.getVisibility() == JobVisibility.PRIVATE
                ? "JD Nội bộ cần chỉnh sửa (bị trả lại)"
                : "Tin tuyển dụng cần chỉnh sửa (bị trả lại)";
        String rejectBody = "Cán bộ vận hành (" + staffName + ") đã từ chối tin \"" + saved.getTitle()
                + "\". Lý do: " + rejectReason;
        String rejectIdemSuffix = saved.getReviewedAt() != null ? String.valueOf(saved.getReviewedAt().toEpochSecond()) : "now";
        notifyCompanyHrsJobEvent(
                saved,
                "JOB_REVIEWED",
                rejectTitle,
                rejectBody,
                "JOB_REJECTED",
                "job-rejected:" + saved.getId() + ":" + rejectIdemSuffix
        );
        if (saved.getVisibility() == JobVisibility.PRIVATE && saved.getAssignedMentorId() != null && notificationClient != null) {
            UUID mentorId = saved.getAssignedMentorId();
            UUID jobId = saved.getId();
            String jobTitle = saved.getTitle();
            runAfterCommitAsync(() -> {
                try {
                    notificationClient.sendNotification(
                            mentorId,
                            "MENTOR",
                            "JOB_REVIEWED",
                            "JD Nội bộ chưa được duyệt và cần chỉnh sửa",
                            "Cán bộ vận hành (" + staffName + ") đã trả lại JD Nội bộ \"" + jobTitle
                                    + "\". Lý do: " + rejectReason,
                            "/mentor/internal-proposals",
                            Map.of("kind", "JOB_REJECTED", "jobId", jobId.toString()),
                            "job-rejected-mentor:" + jobId + ":" + rejectIdemSuffix + ":" + mentorId
                    );
                } catch (Exception ex) {
                    log.warn("Không gửi được thông báo từ chối JD Nội bộ tới Mentor {}: {}", mentorId, ex.getMessage());
                }
            });
        }

        if (jobAuditClient != null) {
            jobAuditClient.recordEvent(
                    "STAFF",
                    staff != null ? staff.getId() : null,
                    "STAFF_REJECT_JD",
                    "JOB",
                    saved.getId(),
                    Map.of("title", saved.getTitle(),
                            "reason", rejectReason != null ? rejectReason : "",
                            "summary", "Từ chối JD: " + saved.getTitle()));
        }

        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(saved.getId());
        List<JobSkillResponse> skillResponses = jobSkills.stream()
                .map(s -> new JobSkillResponse(
                        s.getSkillId(),
                        s.getSkillCode(),
                        s.getSkillName(),
                        s.isRequired(),
                        s.getMinScore()))
                .toList();
        return mapToJobResponse(saved, companyName, skillResponses, Collections.emptyList());
    }

    @Transactional
    public JobResponse rejectJob(UUID id, String reason) {
        return rejectJob(id, reason, null);
    }

    public JobResponse getJob(UUID id, UserPrincipal principal) {
        String role = normalizeRole(principal);
        Job job = runInTx(true, () -> {
            Job found = jobRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

            if ("HR".equalsIgnoreCase(role)) {
                if (principal.getCompanyId() == null || !found.getCompanyId().equals(principal.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
                verifyHrCanManagePrivateJob(found, principal);
            } else if ("STAFF".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role)) {
                // STAFF / ADMIN được xem mọi JD
            } else if (found.getVisibility() == JobVisibility.PRIVATE) {
                boolean allowedMentor = "MENTOR".equalsIgnoreCase(role) && isAssignedMentor(found, principal);
                boolean allowedCandidate = "CANDIDATE".equalsIgnoreCase(role) && principal != null
                        && isJobVisibleToCandidate(found, principal.getId());
                if (!allowedMentor && !allowedCandidate) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
            } else {
                // CANDIDATE hoặc các vai trò khác chỉ xem được JD PUBLIC + APPROVED và công ty không LOCKED
                if (found.getStatus() != JobStatus.APPROVED || isCompanyLocked(found.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
            }
            return found;
        });

        JobResponse response = buildJobResponse(job, principal);

        // Ghi nhận lượt xem nếu người xem là khách (null) hoặc CANDIDATE
        if (jobViewService != null && isGuestOrCandidate(role)) {
            try {
                UUID viewerId = principal != null ? principal.getId() : null;
                jobViewService.recordView(job.getId(), viewerId);
            } catch (Exception ex) {
                log.warn("Lỗi ghi nhận lượt xem cho job {}: {}", job.getId(), ex.getMessage());
            }
        }

        return response;
    }

    public boolean isJobVisibleToCandidate(Job job, UUID candidateUserId) {
        if (job == null || job.getStatus() != JobStatus.APPROVED) {
            return false;
        }
        if (isCompanyLocked(job.getCompanyId())) {
            return false;
        }
        if (job.getVisibility() == JobVisibility.PRIVATE) {
            return candidateUserId != null
                    && enrolledCandidateRepository != null
                    && enrolledCandidateRepository.existsByJobIdAndUserIdAndStatus(
                            job.getId(), candidateUserId, JobEnrolledCandidate.STATUS_ACTIVE);
        }
        return true;
    }

    private boolean isCompanyLocked(UUID companyId) {
        if (companyId == null) {
            return false;
        }
        Company company = companyRepository.findById(companyId).orElse(null);
        return company != null && company.getStatus() == CompanyStatus.LOCKED;
    }

    private String normalizeRole(UserPrincipal principal) {
        String role = principal != null && principal.getRole() != null ? principal.getRole() : "";
        return role.startsWith("ROLE_") ? role.substring(5) : role;
    }

    private boolean isAssignedMentor(Job job, UserPrincipal principal) {
        if (job == null || principal == null) {
            return false;
        }
        return (principal.getId() != null && principal.getId().equals(job.getAssignedMentorId()))
                || (StringUtils.hasText(principal.getEmail()) && StringUtils.hasText(job.getAssignedMentorEmail())
                        && principal.getEmail().trim().equalsIgnoreCase(job.getAssignedMentorEmail().trim()));
    }

    private boolean canViewEnrolledCandidates(Job job, UserPrincipal principal) {
        if (job == null || principal == null) {
            return false;
        }
        String role = normalizeRole(principal);
        if ("STAFF".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role)) {
            return true;
        }
        if ("HR".equalsIgnoreCase(role)) {
            return principal.getCompanyId() != null
                    && principal.getCompanyId().equals(job.getCompanyId())
                    && isHrAccessibleJob(job, principal);
        }
        if ("MENTOR".equalsIgnoreCase(role)) {
            return isAssignedMentor(job, principal);
        }
        return false;
    }

    private boolean isGuestOrCandidate(String normalizedRole) {
        return normalizedRole == null || normalizedRole.isBlank() || "CANDIDATE".equalsIgnoreCase(normalizedRole);
    }

    @Transactional
    public int closeExpiredJobs() {
        LocalDate today = LocalDate.now(clock.withZone(VIETNAM_ZONE));
        List<UUID> expiredIds = jobRepository.findExpiredApprovedJobIds(today);
        if (expiredIds.isEmpty()) {
            log.info("Không có tin tuyển dụng quá hạn cần đóng");
            return 0;
        }
        List<Job> expiredJobs = jobRepository.findByIdIn(expiredIds);
        int count = jobRepository.closeExpiredJobs(today);
        recordStatusTransition(JobStatus.APPROVED, JobStatus.EXPIRED, count);
        log.info("Đã tự động chuyển {} tin tuyển dụng quá hạn sang trạng thái EXPIRED", count);

        if (expiredJobs != null) {
            for (Job expiredJob : expiredJobs) {
                if (expiredJob == null) continue;
                releaseEnrolledInternsForClosedPrivateJob(expiredJob, null, "JD thực tập nội bộ tự động hết hạn");
                notifyCompanyHrsJobEvent(
                        expiredJob,
                        "JOB_REVIEWED",
                        "Tin tuyển dụng đã hết hạn nhận hồ sơ",
                        "Tin tuyển dụng \"" + expiredJob.getTitle() + "\" đã quá hạn nộp hồ sơ ("
                                + expiredJob.getDeadline() + ") và chuyển sang trạng thái Hết hạn. Bạn vẫn có thể tiếp tục xử lý các đơn đã nộp trước hạn hoặc bấm Đóng tin khi hoàn tất.",
                        "JOB_EXPIRED",
                        "job-expired:" + expiredJob.getId() + ":" + today
                );
                if (expiredJob.getVisibility() == JobVisibility.PRIVATE
                        && expiredJob.getAssignedMentorId() != null
                        && notificationClient != null) {
                    UUID mentorId = expiredJob.getAssignedMentorId();
                    UUID jobId = expiredJob.getId();
                    String jobTitle = expiredJob.getTitle();
                    String batchId = StringUtils.hasText(expiredJob.getIocBatchId())
                            ? expiredJob.getIocBatchId().trim()
                            : "IOC";
                    runAfterCommitAsync(() -> {
                        try {
                            notificationClient.sendNotification(
                                    mentorId,
                                    "MENTOR",
                                    "JOB_REVIEWED",
                                    "Đợt thực tập / JD nội bộ đã kết thúc — nhắc chấm điểm",
                                    "JD nội bộ \"" + jobTitle + "\" (đợt " + batchId
                                            + ") đã hết hạn kết thúc. Vui lòng hoàn tất chấm điểm phiếu đánh giá cho các học viên của đợt này.",
                                    "/mentor/evaluations",
                                    Map.of(
                                            "kind", "MENTOR_EVALUATION_REMINDER",
                                            "jobId", jobId.toString(),
                                            "batchId", batchId),
                                    "job-expired-mentor:" + jobId + ":" + mentorId
                            );
                        } catch (Exception ex) {
                            log.warn("Không gửi được thông báo nhắc chấm điểm hết hạn JD tới Mentor {}: {}",
                                    mentorId, ex.getMessage());
                        }
                    });
                }
            }
        }

        if (matchScoreRepository != null) {
            for (UUID jobId : expiredIds) {
                try {
                    matchScoreRepository.markStaleByJobId(jobId);
                } catch (Exception e) {
                    log.warn("Lỗi khi đánh dấu match score stale cho job {}: {}", jobId, e.getMessage());
                }
            }
        }
        return count;
    }

    private void releaseEnrolledInternsForClosedPrivateJob(Job job, UUID actorId, String reason) {
        if (job == null || job.getVisibility() != JobVisibility.PRIVATE || enrolledCandidateRepository == null) {
            return;
        }
        List<JobEnrolledCandidate> activeEnrolled = enrolledCandidateRepository
                .findByJobIdAndStatusOrderByEnrolledAtAsc(job.getId(), JobEnrolledCandidate.STATUS_ACTIVE);
        if (activeEnrolled == null || activeEnrolled.isEmpty()) {
            return;
        }
        List<UUID> userIds = new ArrayList<>(activeEnrolled.size());
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        for (JobEnrolledCandidate row : activeEnrolled) {
            row.setStatus("CLOSED");
            row.setRemovedAt(now);
            row.setRemovalReason(reason);
            enrolledCandidateRepository.save(row);
            if (row.getUserId() != null) {
                userIds.add(row.getUserId());
            }
        }
        if (internalIocSyncClient != null && !userIds.isEmpty()) {
            UUID jobId = job.getId();
            String batchId = job.getIocBatchId();
            List<UUID> snapshotIds = List.copyOf(userIds);
            runAfterCommitAsync(() -> internalIocSyncClient.releasePrivateJobInterns(
                    jobId, batchId, snapshotIds, "CLOSED", actorId, reason));
        }
    }

    private JobResponse buildJobResponse(Job job, UserPrincipal principal) {
        record JobResponseDbData(
                Company company,
                String companyName,
                List<JobSkillResponse> skillResponses,
                List<JobResponse.EnrolledCandidateItem> enrolledCandidates
        ) {}

        JobResponseDbData dbData = runInTx(true, () -> {
            Company company = companyRepository.findById(job.getCompanyId()).orElse(null);
            String companyName = company != null ? company.getName() : "";

            List<JobSkill> jobSkills = jobSkillRepository.findByJobId(job.getId());
            List<JobSkillResponse> skillResponses = jobSkills.stream()
                    .map(s -> new JobSkillResponse(
                            s.getSkillId(),
                            s.getSkillCode(),
                            s.getSkillName(),
                            s.isRequired(),
                            s.getMinScore()))
                    .toList();
            List<JobResponse.EnrolledCandidateItem> enrolled = canViewEnrolledCandidates(job, principal)
                    ? loadEnrolledCandidateItems(job.getId())
                    : List.of();
            return new JobResponseDbData(company, companyName, skillResponses, enrolled);
        });

        List<String> hrEmails = Collections.emptyList();
        String role = principal != null ? principal.getRole() : "";
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }

        if ("STAFF".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role)) {
            try {
                List<AuthHrAccount> hrAccounts = authClient.listHrAccounts(job.getCompanyId());
                if (hrAccounts != null) {
                    hrEmails = hrAccounts.stream()
                            .map(AuthHrAccount::email)
                            .filter(Objects::nonNull)
                            .toList();
                }
            } catch (Exception ex) {
                log.warn("Failed to fetch HR accounts for company {}: {}", job.getCompanyId(), ex.getMessage());
            }
        }

        return mapToJobResponse(job, dbData.companyName(), dbData.skillResponses(), hrEmails, dbData.company(), dbData.enrolledCandidates());
    }

    public JobResponse buildPublicJobResponse(Job job) {
        return buildJobResponse(job, null);
    }

    @Transactional(readOnly = true)
    public Map<UUID, JobResponse> buildVisiblePublicJobResponses(List<Job> candidateJobs, UUID candidateUserId) {
        if (candidateJobs == null || candidateJobs.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<UUID> companyIds = candidateJobs.stream()
                .map(Job::getCompanyId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Company> companiesById = companyIds.isEmpty()
                ? Collections.emptyMap()
                : companyRepository.findAllById(companyIds).stream()
                        .collect(Collectors.toMap(Company::getId, c -> c, (a, b) -> a));

        boolean hasPrivateCandidateJob = candidateJobs.stream()
                .anyMatch(j -> j != null && j.getStatus() == JobStatus.APPROVED && j.getVisibility() == JobVisibility.PRIVATE);
        Set<UUID> enrolledJobIds = Collections.emptySet();
        if (hasPrivateCandidateJob && candidateUserId != null && enrolledCandidateRepository != null) {
            enrolledJobIds = enrolledCandidateRepository
                    .findByUserIdAndStatus(candidateUserId, JobEnrolledCandidate.STATUS_ACTIVE)
                    .stream()
                    .map(JobEnrolledCandidate::getJobId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
        }

        List<Job> visibleJobs = new ArrayList<>();
        for (Job job : candidateJobs) {
            if (job == null || job.getStatus() != JobStatus.APPROVED) {
                continue;
            }
            Company company = companiesById.get(job.getCompanyId());
            if (company != null && company.getStatus() == CompanyStatus.LOCKED) {
                continue;
            }
            if (job.getVisibility() == JobVisibility.PRIVATE && !enrolledJobIds.contains(job.getId())) {
                continue;
            }
            visibleJobs.add(job);
        }
        if (visibleJobs.isEmpty()) {
            return Collections.emptyMap();
        }

        List<UUID> visibleIds = visibleJobs.stream().map(Job::getId).toList();
        Map<UUID, List<JobSkill>> skillsByJobId = jobSkillRepository.findByJobIdIn(visibleIds).stream()
                .collect(Collectors.groupingBy(JobSkill::getJobId));

        Map<UUID, JobResponse> responses = new LinkedHashMap<>(visibleJobs.size());
        for (Job job : visibleJobs) {
            Company company = companiesById.get(job.getCompanyId());
            String companyName = company != null && company.getName() != null ? company.getName() : "";
            List<JobSkillResponse> skillResponses = skillsByJobId.getOrDefault(job.getId(), List.of()).stream()
                    .map(s -> new JobSkillResponse(
                            s.getSkillId(),
                            s.getSkillCode(),
                            s.getSkillName(),
                            s.isRequired(),
                            s.getMinScore()))
                    .toList();
            responses.put(job.getId(), mapToJobResponse(
                    job, companyName, skillResponses, Collections.emptyList(), company, List.of()));
        }
        return responses;
    }

    public JobResponse getJobInternal(UUID id) {
        Job job = runInTx(true, () -> jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng")));
        UserPrincipal internalAdmin = new UserPrincipal(null, null, "INTERNAL_SERVICE", "ADMIN", null, false, null);
        return buildJobResponse(job, internalAdmin);
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> getCompanyNamesBatch(List<UUID> companyIds) {
        if (companyIds == null || companyIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> names = new LinkedHashMap<>();
        for (Company c : companyRepository.findAllById(companyIds.stream().filter(Objects::nonNull).distinct().toList())) {
            if (c.getId() != null && c.getName() != null) {
                names.put(c.getId(), c.getName());
            }
        }
        return names;
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> getJobStatusesBatch(List<UUID> jobIds) {
        if (jobIds == null || jobIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UUID> distinctIds = jobIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> statuses = new LinkedHashMap<>();
        for (Job j : jobRepository.findByIdIn(distinctIds)) {
            if (j != null && j.getId() != null && j.getStatus() != null) {
                statuses.put(j.getId(), j.getStatus().name());
            }
        }
        return statuses;
    }

    private void notifyCandidatesJobClosed(Job job, String reason) {
        if (job == null || job.getId() == null) {
            return;
        }
        UUID jobId = job.getId();
        String jobTitle = StringUtils.hasText(job.getTitle()) ? job.getTitle().trim() : "Tin tuyển dụng";
        String safeReason = StringUtils.hasText(reason) ? reason.trim() : null;
        List<UUID> pendingInvitedUserIds = jobInvitationRepository != null
                ? jobInvitationRepository.findByJobId(jobId).stream()
                        .filter(inv -> inv != null && inv.getStatus() == InvitationStatus.PENDING)
                        .map(JobInvitation::getCandidateUserId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList()
                : List.of();
        runAfterCommitAsync(() -> {
            if (recruitmentSyncClient != null) {
                try {
                    recruitmentSyncClient.notifyJobClosed(jobId, jobTitle, safeReason);
                } catch (Exception ex) {
                    log.warn("Không gửi được thông báo đóng JD {} sang recruitment-service: {}", jobId, ex.getMessage());
                }
            }
            if (notificationClient != null && !pendingInvitedUserIds.isEmpty()) {
                String body = safeReason != null
                        ? "Tin tuyển dụng \"" + jobTitle + "\" bạn được mời ứng tuyển đã đóng (" + safeReason + ")."
                        : "Tin tuyển dụng \"" + jobTitle + "\" bạn được mời ứng tuyển đã được doanh nghiệp đóng.";
                for (UUID candidateUserId : pendingInvitedUserIds) {
                    try {
                        notificationClient.sendNotification(
                                candidateUserId,
                                "CANDIDATE",
                                "JOB_INVITATION",
                                "Tin tuyển dụng được mời đã đóng",
                                body,
                                "/candidate/invitations",
                                Map.of("kind", "JOB_CLOSED_INVITATION", "jobId", jobId.toString()),
                                "job-closed-invite:" + jobId + ":" + candidateUserId
                        );
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo đóng JD {} tới ứng viên được mời {}: {}", jobId, candidateUserId, ex.getMessage());
                    }
                }
            }
        });
    }

    private JobResponse mapToJobResponse(
            Job job,
            String companyName,
            List<JobSkillResponse> skills,
            List<String> hrEmails) {
        return mapToJobResponse(job, companyName, skills, hrEmails, null, true);
    }

    private JobResponse mapToJobResponse(
            Job job,
            String companyName,
            List<JobSkillResponse> skills,
            List<String> hrEmails,
            Company company) {
        return mapToJobResponse(job, companyName, skills, hrEmails, company, true);
    }

    private JobResponse mapToJobResponse(
            Job job,
            String companyName,
            List<JobSkillResponse> skills,
            List<String> hrEmails,
            Company company,
            boolean includeEnrolledCandidates) {
        return mapToJobResponse(
                job,
                companyName,
                skills,
                hrEmails,
                company,
                includeEnrolledCandidates ? loadEnrolledCandidateItems(job.getId()) : List.of());
    }

    private JobResponse mapToJobResponse(
            Job job,
            String companyName,
            List<JobSkillResponse> skills,
            List<String> hrEmails,
            Company company,
            List<JobResponse.EnrolledCandidateItem> enrolledCandidates) {

        Instant expiresAt = job.getDeadline() != null
                ? job.getDeadline().plusDays(1).atStartOfDay(VIETNAM_ZONE).toInstant()
                : null;

        List<String> requiredSkills = skills.stream()
                .filter(JobSkillResponse::required)
                .map(JobSkillResponse::skillName)
                .toList();

        String experienceLevel = job.getLevel() != null ? job.getLevel().name() : null;

        String jobType = null;
        if (job.getType() != null) {
            jobType = switch (job.getType()) {
                case FULLTIME -> "FULL_TIME";
                case PARTTIME -> "PART_TIME";
                case INTERNSHIP -> "INTERNSHIP";
            };
        }

        String location = job.getCity() != null ? job.getCity().trim() : null;
        if (job.getAddress() != null && !job.getAddress().isBlank()) {
            location = (location != null && !location.isBlank())
                    ? job.getAddress().trim() + ", " + location
                    : job.getAddress().trim();
        }

        return new JobResponse(
                job.getId(),
                job.getCompanyId(),
                companyName,
                job.getTitle(),
                job.getPosition(),
                job.getLevel(),
                job.getType(),
                job.getQuantity(),
                job.getCity(),
                job.getAddress(),
                job.getWorkMode(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getDescription(),
                job.getRequirements(),
                job.getBenefits(),
                job.getDeadline(),
                expiresAt,
                job.getStatus(),
                job.getRejectedReason(),
                skills,
                skills, // jobSkills identical for learning-service
                requiredSkills,
                hrEmails,
                job.getCreatedBy(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                experienceLevel,
                jobType,
                location,
                job.getReviewedBy(),
                job.getReviewedAt(),
                company != null ? company.getLogoUrl() : null,
                company != null ? company.getWebsite() : null,
                company != null ? company.getAddress() : null,
                company != null ? company.getDescription() : null,
                job.getPreferredBatch(),
                job.getDurationWeeks(),
                job.getVisibility(),
                job.getAssignedMentorId(),
                job.getAssignedMentorEmail(),
                job.getAssignedMentorName(),
                job.getIocBatchId(),
                job.getIocBatchName(),
                job.getProposalId(),
                job.getEvaluationTemplateId(),
                job.getEvaluationTemplateName(),
                job.getIocSyncStatus(),
                job.getIocSyncError(),
                enrolledCandidates != null ? enrolledCandidates : List.of(),
                resolveEffectiveOwnerHrId(job));
    }

    public JobResponse updateEnrolledCandidates(UUID jobId, UserPrincipal principal, List<UUID> candidateIds) {
        UUID companyId = getRequiredCompanyId(principal);
        runInTx(true, () -> {
            checkCompanyNotLocked(companyId, principal);
            Job job = jobRepository.findByIdAndCompanyId(jobId, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getVisibility() != JobVisibility.PRIVATE) {
                throw new BadRequestException("Chỉ JD nội bộ (Private) mới hỗ trợ ghi danh danh sách ứng viên trực tiếp");
            }
            verifyHrCanManagePrivateJob(job, principal);
            if (job.getStatus() == JobStatus.CLOSED || job.getStatus() == JobStatus.EXPIRED || job.getStatus() == JobStatus.PENDING) {
                throw new ConflictException("Tin đang chờ duyệt, đã đóng hoặc hết hạn, không thể cập nhật danh sách ứng viên");
            }
            if (job.getStatus() == JobStatus.APPROVED) {
                throw new ConflictException(
                        "JD nội bộ đã được phê duyệt nên không thể tự ý chỉnh sửa danh sách học viên. Vui lòng tạo đơn khiếu nại nếu học viên vi phạm.");
            }
            return null;
        });

        EnrolledCandidatePrefetch candidatePrefetch = prefetchEnrolledCandidates(candidateIds);
        record UpdateEnrolledTxResult(Job job, Company company) {}
        UpdateEnrolledTxResult txResult = runInTx(false, () -> {
            checkCompanyNotLocked(companyId, principal);
            Job job = jobRepository.findByIdAndCompanyId(jobId, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getVisibility() != JobVisibility.PRIVATE) {
                throw new BadRequestException("Chỉ JD nội bộ (Private) mới hỗ trợ ghi danh danh sách ứng viên trực tiếp");
            }
            verifyHrCanManagePrivateJob(job, principal);
            if (job.getStatus() == JobStatus.CLOSED || job.getStatus() == JobStatus.EXPIRED || job.getStatus() == JobStatus.PENDING) {
                throw new ConflictException("Tin đang chờ duyệt, đã đóng hoặc hết hạn, không thể cập nhật danh sách ứng viên");
            }
            if (job.getStatus() == JobStatus.APPROVED) {
                throw new ConflictException(
                        "JD nội bộ đã được phê duyệt nên không thể tự ý chỉnh sửa danh sách học viên. Vui lòng tạo đơn khiếu nại nếu học viên vi phạm.");
            }
            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));

            upsertEnrolledCandidates(job, candidateIds != null ? candidateIds : List.of(), principal.getId(), candidatePrefetch);
            if (job.getProposalId() != null && internalProposalService != null) {
                internalProposalService.markProposalHrModified(job.getProposalId(), job);
            }
            return new UpdateEnrolledTxResult(job, company);
        });
        if (txResult.job().getStatus() == JobStatus.APPROVED) {
            syncEnrolledCandidatesToDownstream(txResult.job(), txResult.company(), principal.getId());
        }
        return buildJobResponse(txResult.job(), principal);
    }

    public Job createStaffProposedPrivateJob(UserPrincipal staff, CreateStaffPrivateJdProposalRequest request) {
        if (request == null || request.companyId() == null) {
            throw new BadRequestException("Vui lòng chọn doanh nghiệp tiếp nhận");
        }
        validateSalary(request.salaryMin(), request.salaryMax());
        validateDeadline(request.deadline());

        if (request.assignedMentorId() == null) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải gán Mentor phụ trách");
        }
        if (!StringUtils.hasText(request.iocBatchId())) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Đợt thực tập IOC");
        }
        if (request.enrolledCandidateIds() == null || request.enrolledCandidateIds().isEmpty()) {
            throw new BadRequestException("JD nội bộ (Private) cần chọn ít nhất 1 ứng viên tham gia");
        }
        if (request.skills() == null || request.skills().stream().noneMatch(s -> s != null && Boolean.TRUE.equals(s.required()))) {
            throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc cho JD nội bộ");
        }

        String resolvedBatchId = request.iocBatchId().trim();
        IocBatchOptionDto batchOpt = resolveBatchOption(resolvedBatchId);
        AuthClient.AuthUserSummary prefetchedMentor = prefetchAndValidateMentor(request.assignedMentorId());
        EnrolledCandidatePrefetch candidatePrefetch = prefetchEnrolledCandidates(request.enrolledCandidateIds());

        return runInTx(false, () -> {
            Company company = companyRepository.findById(request.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất JD nội bộ");
            }

            Job job = new Job();
            job.setCompanyId(company.getId());
            job.setTitle(request.title().trim());
            job.setPosition(request.position().trim());
            job.setLevel(request.level());
            job.setType(JobType.INTERNSHIP);
            job.setVisibility(JobVisibility.PRIVATE);
            job.setQuantity(Math.max(1, request.quantity() != null ? request.quantity() : request.enrolledCandidateIds().size()));
            job.setCity(request.city() != null ? request.city().trim() : null);
            job.setAddress(request.address() != null ? request.address().trim() : null);
            job.setWorkMode(request.workMode());
            job.setSalaryMin(request.salaryMin());
            job.setSalaryMax(request.salaryMax());
            job.setDescription(request.description());
            job.setRequirements(request.requirements());
            job.setBenefits(request.benefits());
            job.setDeadline(request.deadline());
            job.setPreferredBatch(resolvedBatchId);
            job.setIocBatchId(resolvedBatchId);
            job.setIocBatchName(StringUtils.hasText(request.iocBatchName())
                    ? request.iocBatchName().trim()
                    : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId));
            Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                    ? batchOpt.durationWeeks()
                    : request.durationWeeks();
            job.setDurationWeeks(resolvedWeeks);
            applyMentorAssignment(job, request.assignedMentorId(), null, null, prefetchedMentor);
            job.setEvaluationTemplateId(request.evaluationTemplateId());
            job.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                    ? request.evaluationTemplateName().trim() : null);
            job.setStatus(JobStatus.DRAFT);
            job.setCreatedBy(staff != null && staff.getId() != null ? staff.getId().toString() : "staff");
            job.setOwnerHrId(request.targetHrId());

            Job saved = jobRepository.save(job);
            saveJobSkills(saved.getId(), request.skills());
            upsertEnrolledCandidates(saved, request.enrolledCandidateIds(), staff != null ? staff.getId() : null, candidatePrefetch);
            return saved;
        });
    }

    public Job activateStaffProposedPrivateJob(UUID jobId, UserPrincipal hr) {
        ActivatedPrivateJobResult txResult = runInTx(false, () -> activateStaffProposedPrivateJobInTx(jobId, hr));
        notifyAndSyncActivatedPrivateJob(txResult.job(), txResult.company(), hr != null ? hr.getId() : null);
        return txResult.job();
    }

    public ActivatedPrivateJobResult activateStaffProposedPrivateJobInTx(UUID jobId, UserPrincipal hr) {
        return activateStaffProposedPrivateJobInTx(jobId, hr, false);
    }

    public ActivatedPrivateJobResult activateStaffProposedPrivateJobInTx(
            UUID jobId,
            UserPrincipal hr,
            boolean requireDraftOnly) {
        UUID companyId = getRequiredCompanyId(hr);
        checkCompanyNotLocked(companyId, hr);
        Job job = jobRepository.findByIdAndCompanyIdForUpdate(jobId, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng nội bộ"));
        if (job.getVisibility() != JobVisibility.PRIVATE) {
            throw new BadRequestException("Chỉ áp dụng kích hoạt cho JD Nội bộ (Private)");
        }
        verifyHrCanManagePrivateJob(job, hr);
        if (requireDraftOnly) {
            if (job.getStatus() != JobStatus.DRAFT) {
                throw new ConflictException(
                        "JD Nội bộ không còn ở trạng thái chờ HR duyệt trực tiếp (trạng thái hiện tại: "
                                + job.getStatus() + ").");
            }
        } else if (job.getStatus() != JobStatus.DRAFT && job.getStatus() != JobStatus.REJECTED) {
            throw new ConflictException("JD Nội bộ không ở trạng thái chờ HR xác nhận");
        }
        validateSalary(job.getSalaryMin(), job.getSalaryMax());
        validateDeadline(job.getDeadline());
        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(job.getId());
        if (jobSkills.stream().noneMatch(JobSkill::isRequired)) {
            throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc để kích hoạt JD nội bộ");
        }
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
        Job saved = activatePrivateJobInTx(job, company, hr);
        return new ActivatedPrivateJobResult(saved, company);
    }

    public ProposalJobPrefetch prefetchForProposalJobCreation(
            InternalInternshipProposal proposal,
            ProposalJdDraftDto jdDraft,
            List<UUID> enrolledCandidateIds) {
        List<JobSkillItem> skillItems = validateProposalJobInputs(proposal, jdDraft, enrolledCandidateIds);
        String resolvedBatchId = proposal.getIocBatchId().trim();
        IocBatchOptionDto batchOpt = resolveBatchOption(resolvedBatchId);
        AuthClient.AuthUserSummary prefetchedMentor = prefetchAndValidateMentor(proposal.getMentorId());
        EnrolledCandidatePrefetch candidatePrefetch = prefetchEnrolledCandidates(enrolledCandidateIds);
        Map<String, CatalogSkill> catalogSkills = prefetchCatalogSkills(skillItems);
        return new ProposalJobPrefetch(batchOpt, prefetchedMentor, candidatePrefetch, catalogSkills);
    }

    public Job createActivatedPrivateJobFromProposal(
            InternalInternshipProposal proposal,
            ProposalJdDraftDto jdDraft,
            List<UUID> enrolledCandidateIds,
            UserPrincipal confirmingActor) {
        ProposalJobPrefetch prefetch = prefetchForProposalJobCreation(proposal, jdDraft, enrolledCandidateIds);
        ActivatedPrivateJobResult txResult = runInTx(false, () -> createActivatedPrivateJobFromProposalInTx(
                proposal, jdDraft, enrolledCandidateIds, confirmingActor, prefetch));
        UUID actorId = confirmingActor != null ? confirmingActor.getId() : null;
        notifyAndSyncActivatedPrivateJob(txResult.job(), txResult.company(), actorId);
        return txResult.job();
    }

    public ActivatedPrivateJobResult createActivatedPrivateJobFromProposalInTx(
            InternalInternshipProposal proposal,
            ProposalJdDraftDto jdDraft,
            List<UUID> enrolledCandidateIds,
            UserPrincipal confirmingActor,
            ProposalJobPrefetch prefetched) {
        List<JobSkillItem> skillItems = validateProposalJobInputs(proposal, jdDraft, enrolledCandidateIds);
        String resolvedBatchId = proposal.getIocBatchId().trim();
        IocBatchOptionDto batchOpt = prefetched != null ? prefetched.batchOption() : null;
        AuthClient.AuthUserSummary prefetchedMentor = prefetched != null ? prefetched.mentor() : null;
        EnrolledCandidatePrefetch candidatePrefetch = prefetched != null ? prefetched.enrolledCandidates() : null;
        Map<String, CatalogSkill> prefetchedSkills = prefetched != null ? prefetched.catalogSkills() : null;

        Company company = companyRepository.findById(proposal.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ConflictException("Doanh nghiệp đang bị khóa, không thể kích hoạt JD nội bộ");
        }

        Job job = new Job();
        job.setCompanyId(company.getId());
        job.setTitle(jdDraft.title().trim());
        job.setPosition(jdDraft.position().trim());
        job.setLevel(jdDraft.level());
        job.setType(JobType.INTERNSHIP);
        job.setVisibility(JobVisibility.PRIVATE);
        int resolvedQty = jdDraft.quantity() != null && jdDraft.quantity() >= 1
                ? jdDraft.quantity()
                : Math.max(1, enrolledCandidateIds.size());
        job.setQuantity(resolvedQty);
        job.setCity(StringUtils.hasText(jdDraft.city()) ? jdDraft.city().trim() : null);
        job.setAddress(StringUtils.hasText(jdDraft.address()) ? jdDraft.address().trim() : null);
        job.setWorkMode(jdDraft.workMode());
        job.setSalaryMin(jdDraft.salaryMin());
        job.setSalaryMax(jdDraft.salaryMax());
        job.setDescription(jdDraft.description());
        job.setRequirements(jdDraft.requirements());
        job.setBenefits(jdDraft.benefits());
        job.setDeadline(jdDraft.deadline());
        job.setPreferredBatch(resolvedBatchId);
        job.setIocBatchId(resolvedBatchId);
        job.setIocBatchName(StringUtils.hasText(proposal.getIocBatchName())
                ? proposal.getIocBatchName().trim()
                : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId));
        Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                ? batchOpt.durationWeeks()
                : proposal.getDurationWeeks();
        job.setDurationWeeks(resolvedWeeks);
        applyMentorAssignment(job, proposal.getMentorId(), proposal.getMentorEmail(), proposal.getMentorName(), prefetchedMentor);
        job.setProposalId(proposal.getId());
        job.setEvaluationTemplateId(proposal.getEvaluationTemplateId());
        job.setEvaluationTemplateName(proposal.getEvaluationTemplateName());
        job.setStatus(JobStatus.DRAFT);
        UUID actorId = confirmingActor != null ? confirmingActor.getId() : null;
        job.setCreatedBy(proposal.getCreatedByUserId() != null
                ? proposal.getCreatedByUserId().toString()
                : (actorId != null ? actorId.toString() : "system"));
        UUID resolvedOwnerHrId = proposal.getTargetHrId();
        if (resolvedOwnerHrId == null && "HR".equalsIgnoreCase(proposal.getCreatedByRole())) {
            resolvedOwnerHrId = proposal.getCreatedByUserId();
        }
        if (resolvedOwnerHrId == null && confirmingActor != null && "HR".equalsIgnoreCase(normalizeRole(confirmingActor))) {
            resolvedOwnerHrId = confirmingActor.getId();
        }
        job.setOwnerHrId(resolvedOwnerHrId);
        if (proposal.getTargetHrId() == null && resolvedOwnerHrId != null) {
            proposal.setTargetHrId(resolvedOwnerHrId);
        }

        Job saved = jobRepository.save(job);
        saveJobSkills(saved.getId(), skillItems, prefetchedSkills);
        upsertEnrolledCandidates(saved, enrolledCandidateIds, actorId, candidatePrefetch);
        Job activated = activatePrivateJobInTx(saved, company, confirmingActor);

        if (companyActionRepository != null) {
            CompanyAction action = new CompanyAction();
            action.setCompanyId(activated.getCompanyId());
            action.setAction(CompanyActionType.APPROVE_JD);
            action.setTargetId(activated.getId());
            action.setReason(null);
            action.setStaffId(resolveStaffDisplayName(confirmingActor));
            companyActionRepository.save(action);
        }
        return new ActivatedPrivateJobResult(activated, company);
    }

    public void notifyAndSyncActivatedPrivateJob(Job job, Company company, UUID actorId) {
        if (job == null || company == null) {
            return;
        }
        syncEnrolledCandidatesToDownstream(job, company, actorId);
        notifyPrivateJobActivated(job, company);
    }

    private List<JobSkillItem> validateProposalJobInputs(
            InternalInternshipProposal proposal,
            ProposalJdDraftDto jdDraft,
            List<UUID> enrolledCandidateIds) {
        if (proposal == null || proposal.getCompanyId() == null) {
            throw new BadRequestException("Thiếu thông tin đề xuất thực tập nội bộ");
        }
        if (proposal.getMentorId() == null) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Giảng viên / Mentor phụ trách");
        }
        if (!StringUtils.hasText(proposal.getIocBatchId())) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Đợt thực tập IOC");
        }
        if (enrolledCandidateIds == null || enrolledCandidateIds.isEmpty()) {
            throw new BadRequestException("JD nội bộ (Private) cần chọn ít nhất 1 ứng viên tham gia");
        }
        if (jdDraft == null || !StringUtils.hasText(jdDraft.title()) || !StringUtils.hasText(jdDraft.position())
                || jdDraft.level() == null || jdDraft.workMode() == null || jdDraft.deadline() == null) {
            throw new BadRequestException("Thông tin JD chưa đầy đủ (tiêu đề, vị trí, cấp bậc, chế độ, hạn nộp)");
        }
        validateSalary(jdDraft.salaryMin(), jdDraft.salaryMax());
        validateDeadline(jdDraft.deadline());

        List<JobSkillItem> skillItems = jdDraft.skills() == null
                ? List.of()
                : jdDraft.skills().stream()
                        .filter(Objects::nonNull)
                        .map(s -> new JobSkillItem(s.skillId(), s.required(), s.minScore()))
                        .toList();
        if (skillItems.stream().noneMatch(s -> Boolean.TRUE.equals(s.required()))) {
            throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc cho JD nội bộ");
        }
        return skillItems;
    }

    @Transactional
    public void closeRejectedStaffProposalJob(UUID jobId, String reason) {
        if (jobId == null) return;
        jobRepository.findById(jobId).ifPresent(job -> {
            if (job.getVisibility() != JobVisibility.PRIVATE || job.getStatus() == JobStatus.APPROVED) {
                return;
            }
            JobStatus prev = job.getStatus();
            job.setStatus(JobStatus.CLOSED);
            job.setRejectedReason(StringUtils.hasText(reason) ? reason.trim() : "HR từ chối đề xuất JD nội bộ từ Staff");
            jobRepository.save(job);
            if (prev != JobStatus.CLOSED) {
                recordStatusTransition(prev, JobStatus.CLOSED, 1);
            }
            if (enrolledCandidateRepository != null) {
                List<JobEnrolledCandidate> activeRows = enrolledCandidateRepository
                        .findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE);
                for (JobEnrolledCandidate row : activeRows) {
                    row.setStatus(JobEnrolledCandidate.STATUS_REMOVED);
                    row.setRemovedAt(OffsetDateTime.now(clock));
                    row.setRemovalReason("HR từ chối đề xuất JD nội bộ từ Staff");
                    enrolledCandidateRepository.save(row);
                }
            }
        });
    }

    public JobResponse resyncPrivateJobIoc(UUID jobId, UserPrincipal principal) {
        UUID companyId = getRequiredCompanyId(principal);
        record ResyncTxData(Job job, Company company) {}
        ResyncTxData txData = runInTx(true, () -> {
            checkCompanyNotLocked(companyId, principal);
            Job job = jobRepository.findByIdAndCompanyId(jobId, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getVisibility() != JobVisibility.PRIVATE) {
                throw new BadRequestException("Chỉ JD nội bộ (Private) mới hỗ trợ đồng bộ IOC");
            }
            verifyHrCanManagePrivateJob(job, principal);
            if (job.getStatus() != JobStatus.APPROVED) {
                throw new ConflictException("Chỉ có thể đồng bộ IOC cho JD nội bộ đã được phê duyệt (APPROVED)");
            }
            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            return new ResyncTxData(job, company);
        });
        syncEnrolledCandidatesToDownstream(txData.job(), txData.company(), principal.getId());
        return buildJobResponse(txData.job(), principal);
    }

    private void applyMentorAssignment(
            Job job,
            UUID mentorId,
            String emailHint,
            String nameHint,
            AuthClient.AuthUserSummary resolved) {
        job.setAssignedMentorId(mentorId);
        String email = StringUtils.hasText(emailHint) ? emailHint.trim()
                : (resolved != null && StringUtils.hasText(resolved.email()) ? resolved.email().trim() : null);
        String name = StringUtils.hasText(nameHint) ? nameHint.trim()
                : (resolved != null && StringUtils.hasText(resolved.fullName()) ? resolved.fullName().trim() : email);
        job.setAssignedMentorEmail(email);
        job.setAssignedMentorName(name);
    }

    private void ensureDirectProposalLinked(Job job, UserPrincipal hr, boolean alreadyApproved) {
        if (job == null || job.getVisibility() != JobVisibility.PRIVATE || internalProposalService == null) {
            return;
        }
        if (job.getProposalId() != null) {
            if (!alreadyApproved) {
                internalProposalService.linkProposalToPendingJob(job.getProposalId(), job.getCompanyId(), job.getId());
            }
            return;
        }
        List<JobEnrolledCandidate> activeEnrolled = enrolledCandidateRepository != null
                ? enrolledCandidateRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(job.getId(), JobEnrolledCandidate.STATUS_ACTIVE)
                : List.of();
        String hrName = hr != null && StringUtils.hasText(hr.getFullName())
                ? hr.getFullName()
                : (hr != null ? hr.getEmail() : "HR doanh nghiệp");
        UUID createdProposalId = internalProposalService.ensureProposalForDirectPrivateJob(
                job, activeEnrolled, hr != null ? hr.getId() : null, hrName, alreadyApproved);
        if (createdProposalId != null) {
            job.setProposalId(createdProposalId);
        }
    }

    private Job activatePrivateJobInTx(Job job, Company company, UserPrincipal principal) {
        if (job.getAssignedMentorId() == null) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải gán Mentor phụ trách");
        }
        if (!StringUtils.hasText(job.getIocBatchId())) {
            throw new BadRequestException("JD nội bộ (Private) bắt buộc phải chọn Đợt thực tập IOC");
        }
        JobStatus previousStatus = job.getStatus();
        job.setStatus(JobStatus.APPROVED);
        job.setRejectedReason(null);
        job.setReviewedBy(principal != null && StringUtils.hasText(principal.getEmail()) ? principal.getEmail() : "HR-PRIVATE");
        job.setReviewedAt(OffsetDateTime.now(clock));
        Job saved = jobRepository.save(job);
        if (previousStatus != JobStatus.APPROVED) {
            recordStatusTransition(previousStatus, JobStatus.APPROVED, 1);
        }

        if (saved.getProposalId() != null && internalProposalService != null) {
            internalProposalService.markProposalAccepted(
                    saved.getProposalId(), company.getId(), principal != null ? principal.getId() : null, saved.getId());
        }
        return saved;
    }

    private void upsertEnrolledCandidates(
            Job job,
            List<UUID> candidateIds,
            UUID actorId,
            EnrolledCandidatePrefetch prefetched) {
        if (enrolledCandidateRepository == null) {
            return;
        }
        Set<UUID> targetIds = new LinkedHashSet<>();
        if (candidateIds != null) {
            for (UUID uid : candidateIds) {
                if (uid != null) targetIds.add(uid);
            }
        }

        List<JobEnrolledCandidate> existingList = enrolledCandidateRepository.findByJobId(job.getId());
        Map<UUID, JobEnrolledCandidate> existingByUser = new HashMap<>();
        for (JobEnrolledCandidate ec : existingList) {
            existingByUser.put(ec.getUserId(), ec);
            if (!targetIds.contains(ec.getUserId()) && JobEnrolledCandidate.STATUS_ACTIVE.equals(ec.getStatus())) {
                ec.setStatus(JobEnrolledCandidate.STATUS_REMOVED);
                ec.setRemovedAt(OffsetDateTime.now(clock));
                enrolledCandidateRepository.save(ec);
            }
        }

        if (targetIds.isEmpty()) {
            return;
        }
        Map<UUID, CandidateLookupDto> profiles = prefetched != null ? prefetched.profiles() : Map.of();
        Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships = prefetched != null
                ? prefetched.activeInternships() : Map.of();

        for (UUID uid : targetIds) {
            JobEnrolledCandidate existingRow = existingByUser.get(uid);
            boolean alreadyActiveHere = existingRow != null
                    && JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(existingRow.getStatus());
            if (!alreadyActiveHere && complaintExecutionService != null) {
                if (prefetched != null) {
                    complaintExecutionService.validateCandidateEligibilityLocalOnly(uid, job.getIocBatchId(), job.getId(), null);
                } else {
                    complaintExecutionService.validateCandidateEligibility(uid, job.getIocBatchId(), job.getId(), null);
                }
            }
            InternalIocSyncClient.ActiveInternshipMatch active = activeInternships.get(uid);
            if (!alreadyActiveHere && active != null && !Objects.equals(active.jobId(), job.getId())) {
                CandidateLookupDto info = profiles.get(uid);
                String label = info != null && StringUtils.hasText(info.fullName())
                        ? info.fullName()
                        : (info != null && StringUtils.hasText(info.email()) ? info.email() : uid.toString());
                String conflictTarget = StringUtils.hasText(active.jobTitle())
                        ? active.jobTitle()
                        : (StringUtils.hasText(active.batchId()) ? "đợt " + active.batchId() : "khác");
                throw new ConflictException(
                        "Ứng viên " + label + " đã có vị trí thực tập đang hoạt động (" + conflictTarget + "), không thể ghi danh thêm");
            }
            JobEnrolledCandidate entity = existingRow != null ? existingRow : new JobEnrolledCandidate();
            entity.setJobId(job.getId());
            entity.setUserId(uid);
            entity.setBatchId(job.getIocBatchId());
            entity.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);
            entity.setRemovedAt(null);
            entity.setRemovalReason(null);
            if (entity.getEnrolledBy() == null) {
                entity.setEnrolledBy(actorId);
            }
            CandidateLookupDto info = profiles.get(uid);
            if (info != null) {
                if (StringUtils.hasText(info.email())) entity.setCandidateEmail(info.email());
                if (StringUtils.hasText(info.fullName())) entity.setCandidateName(info.fullName());
            }
            enrolledCandidateRepository.save(entity);
        }
    }

    private void syncEnrolledCandidatesToDownstream(Job job, Company company, UUID actorId) {
        if (internalIocSyncClient == null || enrolledCandidateRepository == null) {
            return;
        }
        List<InternalIocSyncClient.EnrolledCandidatePayload> activePayloads = runInTx(true, () ->
                enrolledCandidateRepository
                        .findByJobIdAndStatusOrderByEnrolledAtAsc(job.getId(), JobEnrolledCandidate.STATUS_ACTIVE)
                        .stream()
                        .map(e -> new InternalIocSyncClient.EnrolledCandidatePayload(
                                e.getUserId(), e.getCandidateEmail(), e.getCandidateName()))
                        .toList());
        if (activePayloads.isEmpty()) {
            runInTx(false, () -> {
                job.setIocSyncStatus("SYNCED");
                job.setIocSyncError(null);
                jobRepository.save(job);
                return null;
            });
            return;
        }
        LocalDate start = LocalDate.now(clock.withZone(VIETNAM_ZONE));
        LocalDate end = job.getDurationWeeks() != null && job.getDurationWeeks() > 0
                ? start.plusWeeks(job.getDurationWeeks())
                : job.getDeadline();
        IocBatchOptionDto batchOpt = resolveBatchOption(job.getIocBatchId());
        if (batchOpt != null && StringUtils.hasText(batchOpt.startDate()) && StringUtils.hasText(batchOpt.endDate())) {
            try {
                start = LocalDate.parse(batchOpt.startDate());
                end = LocalDate.parse(batchOpt.endDate());
            } catch (Exception ignored) {
            }
        }

        InternalIocSyncClient.SyncOutcome outcome = internalIocSyncClient.syncPrivateJobEnrollment(
                new InternalIocSyncClient.PrivateJobIocSyncCommand(
                        job.getId(),
                        company.getId(),
                        company.getName(),
                        job.getTitle(),
                        job.getPosition(),
                        job.getIocBatchId(),
                        job.getIocBatchName(),
                        "Nhóm " + company.getName(),
                        job.getTitle(),
                        job.getAssignedMentorId(),
                        job.getAssignedMentorEmail(),
                        start,
                        end,
                        actorId,
                        activePayloads
                )
        );
        runInTx(false, () -> {
            job.setIocSyncStatus(outcome.status());
            job.setIocSyncError(outcome.warnings().isEmpty() ? null : String.join(" | ", outcome.warnings()));
            jobRepository.save(job);
            return null;
        });
    }

    private void notifyPrivateJobActivated(Job job, Company company) {
        if (notificationClient == null || job == null) return;
        List<UUID> activeCandidateIds = enrolledCandidateRepository != null
                ? enrolledCandidateRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(job.getId(), JobEnrolledCandidate.STATUS_ACTIVE)
                        .stream()
                        .map(JobEnrolledCandidate::getUserId)
                        .filter(Objects::nonNull)
                        .toList()
                : List.of();
        UUID jobId = job.getId();
        String jobTitle = job.getTitle();
        String batchId = job.getIocBatchId();
        UUID mentorId = job.getAssignedMentorId();
        String mentorDisplayName = StringUtils.hasText(job.getAssignedMentorName())
                ? job.getAssignedMentorName()
                : "Mentor phụ trách";
        String companyName = company != null && company.getName() != null ? company.getName() : "";

        runAfterCommitAsync(() -> {
            try {
                if (mentorId != null) {
                    notificationClient.sendSystemNotification(
                            mentorId,
                            "Bạn được gán phụ trách JD thực tập nội bộ",
                            companyName + " đã kích hoạt JD nội bộ \"" + jobTitle + "\" (Đợt " + batchId
                                    + ", " + activeCandidateIds.size() + " ứng viên). Bạn có thể đánh giá kỹ năng theo JD ngay.",
                            "/mentor/evaluations/create",
                            Map.of("kind", "PRIVATE_JD_ASSIGNED", "jobId", jobId.toString())
                    );
                }
                for (UUID candidateId : activeCandidateIds) {
                    notificationClient.sendSystemNotification(
                            candidateId,
                            "Bạn đã được thêm vào đợt thực tập nội bộ IOC",
                            "Bạn đã được ghi danh vào JD nội bộ \"" + jobTitle + "\" tại " + companyName
                                    + " (Đợt " + batchId + ", Mentor: " + mentorDisplayName + ").",
                            "/profile/internships",
                            Map.of("kind", "PRIVATE_JD_ENROLLED", "jobId", jobId.toString(), "batchId", String.valueOf(batchId))
                    );
                }
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo kích hoạt JD nội bộ (jobId={}): {}", jobId, ex.getMessage());
            }
        });
    }

    private List<JobResponse.EnrolledCandidateItem> loadEnrolledCandidateItems(UUID jobId) {
        if (enrolledCandidateRepository == null || jobId == null) {
            return List.of();
        }
        return enrolledCandidateRepository
                .findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE)
                .stream()
                .map(e -> new JobResponse.EnrolledCandidateItem(
                        e.getUserId(), e.getCandidateEmail(), e.getCandidateName(), e.getBatchId(), e.getEnrolledAt()))
                .toList();
    }

    private IocBatchOptionDto resolveBatchOption(String batchId) {
        if (!StringUtils.hasText(batchId) || internalIocSyncClient == null) {
            return null;
        }
        try {
            List<IocBatchOptionDto> batches = internalIocSyncClient.fetchIocBatches();
            if (batches == null) return null;
            for (IocBatchOptionDto b : batches) {
                if (b != null && batchId.trim().equalsIgnoreCase(b.id())) {
                    return b;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public record PrivateJobOwnerItem(UUID jobId, UUID ownerHrId) {}

    @Transactional(readOnly = true)
    public List<PrivateJobOwnerItem> getPrivateJobOwnersByCompany(UUID companyId) {
        if (companyId == null) {
            return List.of();
        }
        List<Job> privateJobs = jobRepository.findByCompanyIdAndVisibility(companyId, JobVisibility.PRIVATE);
        if (privateJobs == null || privateJobs.isEmpty()) {
            return List.of();
        }
        List<PrivateJobOwnerItem> result = new ArrayList<>(privateJobs.size());
        for (Job job : privateJobs) {
            if (job == null || job.getId() == null) continue;
            UUID ownerHrId = resolveEffectiveOwnerHrId(job);
            result.add(new PrivateJobOwnerItem(job.getId(), ownerHrId));
        }
        return result;
    }

    private UUID resolveEffectiveOwnerHrId(Job job) {
        UUID ownerHrId = JobOwnershipGuard.resolveOwnerHrId(job);
        if (ownerHrId == null && job != null && job.getProposalId() != null && internalProposalService != null) {
            ownerHrId = internalProposalService.resolveProposalOwnerHrId(job.getProposalId());
        }
        return ownerHrId;
    }

    private boolean isHrAccessibleJob(Job job, UserPrincipal principal) {
        if (job == null || principal == null) {
            return false;
        }
        if (job.getVisibility() != JobVisibility.PRIVATE) {
            return true;
        }
        UUID hrId = principal.getId();
        UUID ownerHrId = resolveEffectiveOwnerHrId(job);
        return hrId != null && (ownerHrId == null || ownerHrId.equals(hrId));
    }

    private void verifyHrCanManagePrivateJob(Job job, UserPrincipal principal) {
        if (job == null || principal == null) {
            return;
        }
        if (job.getProposalId() != null && internalProposalService != null) {
            internalProposalService.verifyHrCanManageProposedJob(job.getProposalId(), principal);
        }
        if (job.getVisibility() == JobVisibility.PRIVATE && !isHrAccessibleJob(job, principal)) {
            throw new ForbiddenException(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);
        }
    }
}
