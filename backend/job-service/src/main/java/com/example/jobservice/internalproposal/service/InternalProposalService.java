package com.example.jobservice.internalproposal.service;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalCandidate;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalMessage;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.*;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalCandidateRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalMessageRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalRepository;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.catalog.CatalogSkill;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.InternDisciplinaryRestriction;
import com.example.jobservice.job.domain.InternDisciplinaryRestrictionRepository;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobLevel;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.job.domain.WorkMode;
import com.example.jobservice.job.dto.JobSkillItem;
import com.example.jobservice.job.service.ComplaintExecutionService;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InternalProposalService {

    private static final Logger log = LoggerFactory.getLogger(InternalProposalService.class);

    private final InternalInternshipProposalRepository proposalRepository;
    private final InternalInternshipProposalCandidateRepository candidateRepository;
    private final InternalInternshipProposalMessageRepository messageRepository;
    private final CompanyRepository companyRepository;
    private final AuthClient authClient;
    private final InternalIocSyncClient iocSyncClient;
    private final NotificationClient notificationClient;
    private JobEnrolledCandidateRepository enrolledCandidateRepository;
    private InternDisciplinaryRestrictionRepository restrictionRepository;
    private ComplaintExecutionService complaintExecutionService;
    private JobRepository jobRepository;
    private JobSkillRepository jobSkillRepository;
    private SkillCatalogClient skillCatalogClient;
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private JobService jobService;
    private PlatformTransactionManager transactionManager;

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

    private record CandidatePrefetchData(
            Map<UUID, CandidateLookupDto> profiles,
            Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships
    ) {}

    private CandidatePrefetchData prefetchCandidates(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty() || iocSyncClient == null) {
            return new CandidatePrefetchData(Map.of(), Map.of());
        }
        Map<UUID, CandidateLookupDto> profiles = iocSyncClient.getCandidatesBatch(ids);
        Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships = iocSyncClient.findActiveInternships(ids);
        return new CandidatePrefetchData(
                profiles != null ? profiles : Map.of(),
                activeInternships != null ? activeInternships : Map.of());
    }

    @Autowired(required = false)
    public void setJobRepository(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    @Autowired(required = false)
    public void setJobSkillRepository(JobSkillRepository jobSkillRepository) {
        this.jobSkillRepository = jobSkillRepository;
    }

    @Autowired(required = false)
    public void setSkillCatalogClient(SkillCatalogClient skillCatalogClient) {
        this.skillCatalogClient = skillCatalogClient;
    }

    @Autowired(required = false)
    public void setObjectMapper(ObjectMapper objectMapper) {
        if (objectMapper != null) {
            this.objectMapper = objectMapper;
        }
    }

    @Autowired(required = false)
    public void setJobService(@Lazy JobService jobService) {
        this.jobService = jobService;
    }

    @Autowired(required = false)
    public void setEnrolledCandidateRepository(JobEnrolledCandidateRepository enrolledCandidateRepository) {
        this.enrolledCandidateRepository = enrolledCandidateRepository;
    }

    @Autowired(required = false)
    public void setRestrictionRepository(InternDisciplinaryRestrictionRepository restrictionRepository) {
        this.restrictionRepository = restrictionRepository;
    }

    @Autowired(required = false)
    public void setComplaintExecutionService(ComplaintExecutionService complaintExecutionService) {
        this.complaintExecutionService = complaintExecutionService;
    }

    @Autowired
    public InternalProposalService(
            InternalInternshipProposalRepository proposalRepository,
            InternalInternshipProposalCandidateRepository candidateRepository,
            InternalInternshipProposalMessageRepository messageRepository,
            CompanyRepository companyRepository,
            AuthClient authClient,
            InternalIocSyncClient iocSyncClient,
            @Autowired(required = false) NotificationClient notificationClient) {
        this.proposalRepository = proposalRepository;
        this.candidateRepository = candidateRepository;
        this.messageRepository = messageRepository;
        this.companyRepository = companyRepository;
        this.authClient = authClient;
        this.iocSyncClient = iocSyncClient;
        this.notificationClient = notificationClient;
    }

    public ProposalResponse createProposal(UserPrincipal mentor, CreateProposalRequest request) {
        if (mentor == null || mentor.getId() == null) {
            throw new ForbiddenException("Không xác định được tài khoản Mentor");
        }
        if (request.startDate() != null && request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new BadRequestException("Ngày kết thúc không được trước ngày bắt đầu");
        }

        String normalizedBatchId = request.iocBatchId().trim();
        IocBatchOptionDto matchedBatch = null;
        for (IocBatchOptionDto b : listIocBatches()) {
            if (b != null && normalizedBatchId.equalsIgnoreCase(b.id())) {
                matchedBatch = b;
                break;
            }
        }
        LocalDate resolvedStart = request.startDate();
        LocalDate resolvedEnd = request.endDate();
        Integer resolvedWeeks = request.durationWeeks();
        String resolvedBatchName = StringUtils.hasText(request.iocBatchName()) ? request.iocBatchName().trim() : normalizedBatchId;
        if (matchedBatch != null) {
            if (StringUtils.hasText(matchedBatch.name())) {
                resolvedBatchName = matchedBatch.name();
            }
            if (StringUtils.hasText(matchedBatch.startDate()) && StringUtils.hasText(matchedBatch.endDate())) {
                try {
                    resolvedStart = LocalDate.parse(matchedBatch.startDate());
                    resolvedEnd = LocalDate.parse(matchedBatch.endDate());
                } catch (Exception ignored) {
                }
            }
            if (matchedBatch.durationWeeks() != null) {
                resolvedWeeks = matchedBatch.durationWeeks();
            } else if (resolvedStart != null && resolvedEnd != null) {
                resolvedWeeks = IocBatchOptionDto.computeDurationWeeks(resolvedStart.toString(), resolvedEnd.toString());
            }
        } else if (resolvedStart != null && resolvedEnd != null) {
            resolvedWeeks = IocBatchOptionDto.computeDurationWeeks(resolvedStart.toString(), resolvedEnd.toString());
        }

        Set<UUID> uniqueCandidateIds = new LinkedHashSet<>();
        Map<UUID, ProposalCandidateInput> inputByUserId = new LinkedHashMap<>();
        for (ProposalCandidateInput c : request.candidates()) {
            if (c != null && c.userId() != null && uniqueCandidateIds.add(c.userId())) {
                inputByUserId.put(c.userId(), c);
            }
        }
        if (uniqueCandidateIds.isEmpty()) {
            throw new BadRequestException("Vui lòng chọn ít nhất 1 ứng viên tham gia");
        }

        Map<UUID, CandidateLookupDto> profileById = iocSyncClient.getCandidatesBatch(uniqueCandidateIds);
        LocalDate finalResolvedStart = resolvedStart;
        LocalDate finalResolvedEnd = resolvedEnd;
        Integer finalResolvedWeeks = resolvedWeeks;
        String finalResolvedBatchName = resolvedBatchName;

        record CreateProposalTxResult(
                Company company,
                InternalInternshipProposal saved,
                List<InternalInternshipProposalCandidate> savedCandidates,
                List<InternalInternshipProposalMessage> savedMessages
        ) {}

        CreateProposalTxResult txResult = runInTx(false, () -> {
            Company company = companyRepository.findById(request.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp tiếp nhận"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new BadRequestException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất");
            }

            InternalInternshipProposal proposal = new InternalInternshipProposal();
            proposal.setMentorId(mentor.getId());
            proposal.setMentorEmail(StringUtils.hasText(mentor.getEmail()) ? mentor.getEmail().trim() : mentor.getId().toString());
            proposal.setMentorName(StringUtils.hasText(mentor.getFullName()) ? mentor.getFullName().trim() : proposal.getMentorEmail());
            proposal.setCompanyId(company.getId());
            proposal.setTitle(request.title().trim());
            proposal.setPosition(request.position().trim());
            proposal.setIocBatchId(normalizedBatchId);
            proposal.setIocBatchName(finalResolvedBatchName);
            proposal.setGroupName(StringUtils.hasText(request.groupName()) ? request.groupName().trim() : null);
            proposal.setTopicName(StringUtils.hasText(request.topicName()) ? request.topicName().trim() : request.title().trim());
            proposal.setDurationWeeks(finalResolvedWeeks);
            proposal.setStartDate(finalResolvedStart);
            proposal.setEndDate(finalResolvedEnd);
            proposal.setMessage(StringUtils.hasText(request.message()) ? request.message().trim() : null);
            proposal.setStatus(ProposalStatus.PENDING);
            proposal.setAwaitingParty("HR");
            proposal.setLastUpdatedByRole("MENTOR");

            if (complaintExecutionService != null) {
                for (UUID uid : uniqueCandidateIds) {
                    complaintExecutionService.validateCandidateEligibility(uid, normalizedBatchId, null, null);
                }
            }

            InternalInternshipProposal saved = proposalRepository.save(proposal);

            List<InternalInternshipProposalCandidate> savedCandidates = new ArrayList<>();
            for (UUID uid : uniqueCandidateIds) {
                ProposalCandidateInput input = inputByUserId.get(uid);
                CandidateLookupDto resolved = profileById.get(uid);
                InternalInternshipProposalCandidate entity = new InternalInternshipProposalCandidate();
                entity.setProposalId(saved.getId());
                entity.setUserId(uid);
                entity.setCandidateEmail(StringUtils.hasText(input.candidateEmail())
                        ? input.candidateEmail().trim()
                        : (resolved != null ? resolved.email() : null));
                entity.setCandidateName(StringUtils.hasText(input.candidateName())
                        ? input.candidateName().trim()
                        : (resolved != null ? resolved.fullName() : null));
                entity.setNote(StringUtils.hasText(input.note()) ? input.note().trim() : null);
                savedCandidates.add(candidateRepository.save(entity));
            }

            List<InternalInternshipProposalMessage> savedMessages = new ArrayList<>();
            if (StringUtils.hasText(saved.getMessage())) {
                InternalInternshipProposalMessage initialMsg = new InternalInternshipProposalMessage();
                initialMsg.setProposalId(saved.getId());
                initialMsg.setSenderId(mentor.getId());
                initialMsg.setSenderRole("MENTOR");
                initialMsg.setSenderName(saved.getMentorName());
                initialMsg.setContent(saved.getMessage());
                savedMessages.add(messageRepository.save(initialMsg));
            }

            return new CreateProposalTxResult(company, saved, savedCandidates, savedMessages);
        });

        notifyCompanyHrs(txResult.company(), txResult.saved(), txResult.savedCandidates().size());

        return toResponse(txResult.saved(), txResult.company().getName(), txResult.savedCandidates(), txResult.savedMessages());
    }

    public List<ProposalResponse> listMentorProposals(UserPrincipal mentor, String statusFilter) {
        return listMentorProposals(mentor, statusFilter, 0, 100).items();
    }

    public PageResult<ProposalResponse> listMentorProposals(UserPrincipal mentor, String statusFilter, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        if (mentor == null || mentor.getId() == null) {
            return paginateProposals(List.of(), safePage, safeSize);
        }
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = runInTx(true, () -> parsedStatus != null
                ? proposalRepository.findByMentorIdAndStatusOrderByCreatedAtDesc(mentor.getId(), parsedStatus)
                : proposalRepository.findByMentorIdOrderByCreatedAtDesc(mentor.getId()));
        return paginateProposals(list, safePage, safeSize);
    }

    public List<ProposalResponse> listHrProposals(UserPrincipal hr, String statusFilter) {
        return listHrProposals(hr, statusFilter, 0, 100).items();
    }

    public PageResult<ProposalResponse> listHrProposals(UserPrincipal hr, String statusFilter, int page, int size) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = runInTx(true, () -> parsedStatus != null
                ? proposalRepository.findByCompanyIdAndStatusOrderByCreatedAtDesc(hr.getCompanyId(), parsedStatus)
                : proposalRepository.findByCompanyIdOrderByCreatedAtDesc(hr.getCompanyId()));
        // Nếu đề xuất có chỉ định targetHrId cụ thể, chỉ hiển thị cho đúng HR được chọn
        UUID currentHrId = hr.getId();
        List<InternalInternshipProposal> visible = list.stream()
                .filter(p -> p.getTargetHrId() == null || (currentHrId != null && currentHrId.equals(p.getTargetHrId())))
                .toList();
        return paginateProposals(visible, safePage, safeSize);
    }

    private PageResult<ProposalResponse> paginateProposals(List<InternalInternshipProposal> all, int page, int size) {
        int total = all.size();
        int fromIndex = Math.min(page * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<ProposalResponse> items = mapProposalList(all.subList(fromIndex, toIndex));
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        PageResult.PaginationMeta meta = new PageResult.PaginationMeta(
                page,
                size,
                total,
                totalPages,
                page == 0,
                totalPages == 0 || page >= totalPages - 1,
                totalPages > 0 && page < totalPages - 1,
                page > 0 && total > 0
        );
        return new PageResult<>(items, meta);
    }

    public List<ProposalResponse> listStaffProposals(String statusFilter) {
        return listStaffProposals(statusFilter, "ALL");
    }

    public List<ProposalResponse> listStaffProposals(String statusFilter, String sourceFilter) {
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = runInTx(true, () -> parsedStatus != null
                ? proposalRepository.findByStatusOrderByCreatedAtDesc(parsedStatus)
                : proposalRepository.findAllByOrderByCreatedAtDesc());
        String normalizedSource = StringUtils.hasText(sourceFilter)
                ? sourceFilter.trim().toUpperCase(Locale.ROOT)
                : "ALL";
        List<InternalInternshipProposal> filtered = switch (normalizedSource) {
            case "STAFF" -> list.stream()
                    .filter(p -> "STAFF".equalsIgnoreCase(p.getCreatedByRole()))
                    .toList();
            case "HR" -> list.stream()
                    .filter(this::isHrOriginatedProposal)
                    .toList();
            case "MENTOR" -> list.stream()
                    .filter(p -> !"STAFF".equalsIgnoreCase(p.getCreatedByRole()) && !isHrOriginatedProposal(p))
                    .toList();
            case "INBOUND" -> list.stream()
                    .filter(p -> !"STAFF".equalsIgnoreCase(p.getCreatedByRole()))
                    .toList();
            default -> list;
        };
        return sortByLatestActivity(mapProposalList(filtered));
    }

    public List<ProposalResponse> listMyDiscussions(UserPrincipal principal, String statusFilter) {
        String role = normalizeRole(principal);
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> raw = runInTx(true, () -> {
            if ("STAFF".equals(role) || "ADMIN".equals(role)) {
                return parsedStatus != null
                        ? proposalRepository.findByStatusOrderByCreatedAtDesc(parsedStatus)
                        : proposalRepository.findAllByOrderByCreatedAtDesc();
            } else if ("HR".equals(role)) {
                if (principal == null || principal.getCompanyId() == null) {
                    throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
                }
                List<InternalInternshipProposal> companyProposals = parsedStatus != null
                        ? proposalRepository.findByCompanyIdAndStatusOrderByCreatedAtDesc(principal.getCompanyId(), parsedStatus)
                        : proposalRepository.findByCompanyIdOrderByCreatedAtDesc(principal.getCompanyId());
                UUID currentHrId = principal.getId();
                return companyProposals.stream()
                        .filter(p -> p.getTargetHrId() == null || (currentHrId != null && currentHrId.equals(p.getTargetHrId())))
                        .toList();
            } else if ("MENTOR".equals(role)) {
                if (principal == null || principal.getId() == null) {
                    return List.of();
                } else {
                    return parsedStatus != null
                            ? proposalRepository.findByMentorIdAndStatusOrderByCreatedAtDesc(principal.getId(), parsedStatus)
                            : proposalRepository.findByMentorIdOrderByCreatedAtDesc(principal.getId());
                }
            } else {
                throw new ForbiddenException("Bạn không có quyền truy cập kênh trao đổi JD Nội bộ");
            }
        });
        return sortByLatestActivity(mapProposalList(raw));
    }

    private boolean isHrOriginatedProposal(InternalInternshipProposal proposal) {
        if (proposal == null) {
            return false;
        }
        if ("HR".equalsIgnoreCase(proposal.getCreatedByRole())) {
            return true;
        }
        return !StringUtils.hasText(proposal.getCreatedByRole())
                && proposal.getCreatedJobId() != null
                && StringUtils.hasText(proposal.getMessage())
                && (proposal.getMessage().startsWith("HR đã khởi tạo JD Nội bộ")
                        || DIRECT_PENDING_MESSAGE.equals(proposal.getMessage())
                        || DIRECT_APPROVED_MESSAGE.equals(proposal.getMessage()));
    }

    private List<ProposalResponse> sortByLatestActivity(List<ProposalResponse> items) {
        if (items == null || items.size() <= 1) {
            return items != null ? items : List.of();
        }
        return items.stream()
                .sorted(Comparator.comparing(this::resolveLatestActivityTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private OffsetDateTime resolveLatestActivityTime(ProposalResponse response) {
        if (response == null) {
            return null;
        }
        OffsetDateTime latest = response.updatedAt() != null ? response.updatedAt() : response.createdAt();
        if (response.messages() != null && !response.messages().isEmpty()) {
            for (ProposalMessageDto msg : response.messages()) {
                if (msg != null && msg.createdAt() != null && (latest == null || msg.createdAt().isAfter(latest))) {
                    latest = msg.createdAt();
                }
            }
        }
        return latest;
    }

    public List<CompanyHrOptionDto> listCompanyHrAccounts(UUID companyId) {
        if (companyId == null) {
            throw new BadRequestException("Thiếu mã doanh nghiệp");
        }
        runInTx(true, () -> {
            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa");
            }
            return null;
        });
        List<AuthHrAccount> accounts = authClient.listHrAccounts(companyId);
        if (accounts == null || accounts.isEmpty()) {
            return List.of();
        }
        return accounts.stream()
                .filter(a -> a != null && a.id() != null)
                .map(a -> {
                    boolean isLocked = a.lockedAt() != null
                            || (StringUtils.hasText(a.status()) && !"ACTIVE".equalsIgnoreCase(a.status()));
                    return new CompanyHrOptionDto(
                            a.id(),
                            a.email(),
                            StringUtils.hasText(a.fullName()) ? a.fullName() : a.email(),
                            StringUtils.hasText(a.status()) ? a.status() : "ACTIVE",
                            isLocked);
                })
                .sorted(Comparator
                        .comparing(CompanyHrOptionDto::locked)
                        .thenComparing(a -> a.fullName() != null ? a.fullName() : "", String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public ProposalResponse createHrPrivateJdProposal(UserPrincipal hr, CreateHrPrivateJdProposalRequest request) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }

        ProposalJdDraftDto draft = buildAndValidateJdDraft(
                request.title(),
                request.position(),
                request.level(),
                request.quantity(),
                request.city(),
                request.address(),
                request.workMode(),
                request.salaryMin(),
                request.salaryMax(),
                request.description(),
                request.requirements(),
                request.benefits(),
                request.deadline(),
                request.skills());

        String hrDisplayName = StringUtils.hasText(hr.getFullName())
                ? hr.getFullName().trim()
                : (StringUtils.hasText(hr.getEmail()) ? hr.getEmail().trim() : "HR doanh nghiệp");

        record HrProposalTxResult(Company company, InternalInternshipProposal saved) {}
        HrProposalTxResult txResult = runInTx(false, () -> {
            Company company = companyRepository.findById(hr.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất JD nội bộ");
            }

            InternalInternshipProposal proposal = new InternalInternshipProposal();
            proposal.setCreatedByRole("HR");
            proposal.setCreatedByUserId(hr.getId());
            proposal.setCreatedByName(hrDisplayName);
            proposal.setCompanyId(company.getId());
            proposal.setTargetHrId(hr.getId());
            proposal.setTargetHrEmail(hr.getEmail());
            proposal.setTargetHrName(hrDisplayName);
            proposal.setTitle(draft.title());
            proposal.setPosition(draft.position());
            proposal.setTopicName(draft.title());
            proposal.setJdDraftJson(serializeJdDraft(draft));
            proposal.setStatus(ProposalStatus.PENDING);
            proposal.setAwaitingParty("STAFF");
            proposal.setLastUpdatedByRole("HR");
            proposal.setRevisionCount(0);
            String msgText = StringUtils.hasText(request.message())
                    ? request.message().trim()
                    : hrDisplayName + " đã gửi đề xuất JD Nội bộ \"" + draft.title()
                            + "\" để Cán bộ vận hành (Staff) kiểm tra và chọn Đợt thực tập IOC, Giảng viên & Danh sách ứng viên.";
            proposal.setMessage(msgText);

            InternalInternshipProposal saved = proposalRepository.save(proposal);

            InternalInternshipProposalMessage initMsg = new InternalInternshipProposalMessage();
            initMsg.setProposalId(saved.getId());
            initMsg.setSenderId(hr.getId() != null ? hr.getId() : company.getId());
            initMsg.setSenderRole("HR");
            initMsg.setSenderName(hrDisplayName);
            initMsg.setContent(msgText);
            messageRepository.save(initMsg);
            return new HrProposalTxResult(company, saved);
        });

        notifyStaffProposalEvent(
                txResult.company(),
                txResult.saved(),
                null,
                "HR gửi đề xuất JD Nội bộ mới",
                hrDisplayName + " (" + txResult.company().getName() + ") đã gửi đề xuất JD Nội bộ \""
                        + txResult.saved().getTitle()
                        + "\". Vui lòng kiểm tra và chọn Đợt IOC, Giảng viên & Danh sách ứng viên rồi gửi lại HR xác nhận.",
                "HR_PRIVATE_JD_PROPOSED");

        return getProposalDetail(txResult.saved().getId(), hr);
    }

    public ProposalResponse createStaffPrivateJdProposal(UserPrincipal staff, CreateStaffPrivateJdProposalRequest request) {
        Company companyPrecheck = runInTx(true, () -> {
            Company company = companyRepository.findById(request.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp tiếp nhận"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất JD nội bộ");
            }
            return company;
        });

        List<AuthHrAccount> companyHrs = authClient.listHrAccounts(companyPrecheck.getId());
        AuthHrAccount targetHr = companyHrs == null ? null : companyHrs.stream()
                .filter(h -> h != null && request.targetHrId().equals(h.id()))
                .findFirst()
                .orElse(null);
        if (targetHr == null) {
            throw new BadRequestException("Tài khoản HR được chọn không thuộc doanh nghiệp này");
        }
        boolean targetLocked = targetHr.lockedAt() != null
                || (StringUtils.hasText(targetHr.status()) && !"ACTIVE".equalsIgnoreCase(targetHr.status()));
        if (targetLocked) {
            throw new ConflictException("Tài khoản HR được chọn hiện đang bị khóa hoặc ngừng hoạt động");
        }

        AuthClient.AuthUserSummary mentor = resolveAndValidateMentor(request.assignedMentorId());
        String resolvedBatchId = request.iocBatchId().trim();
        IocBatchOptionDto batchOpt = resolveBatchOption(resolvedBatchId);
        String resolvedBatchName = StringUtils.hasText(request.iocBatchName())
                ? request.iocBatchName().trim()
                : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId);
        Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                ? batchOpt.durationWeeks()
                : request.durationWeeks();

        ProposalJdDraftDto optionalDraft = buildOptionalStaffJdDraft(request);
        String staffDisplayName = staff != null && StringUtils.hasText(staff.getFullName())
                ? staff.getFullName().trim()
                : (staff != null && StringUtils.hasText(staff.getEmail()) ? staff.getEmail().trim() : "Cán bộ vận hành");

        Set<UUID> uniqueCandidateIds = new LinkedHashSet<>();
        if (request.enrolledCandidateIds() != null) {
            for (UUID uid : request.enrolledCandidateIds()) {
                if (uid != null) uniqueCandidateIds.add(uid);
            }
        }
        CandidatePrefetchData candidatePrefetch = prefetchCandidates(uniqueCandidateIds);

        record StaffProposalTxResult(
                InternalInternshipProposal saved,
                List<InternalInternshipProposalCandidate> savedCandidates
        ) {}

        StaffProposalTxResult txResult = runInTx(false, () -> {
            Company company = companyRepository.findById(request.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp tiếp nhận"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất JD nội bộ");
            }

            InternalInternshipProposal proposal = new InternalInternshipProposal();
            proposal.setCreatedByRole("STAFF");
            proposal.setCreatedByUserId(staff != null ? staff.getId() : null);
            proposal.setCreatedByName(staffDisplayName);
            proposal.setCompanyId(company.getId());
            proposal.setTargetHrId(targetHr.id());
            proposal.setTargetHrEmail(targetHr.email());
            proposal.setTargetHrName(StringUtils.hasText(targetHr.fullName()) ? targetHr.fullName() : targetHr.email());
            proposal.setMentorId(mentor.id());
            proposal.setMentorEmail(StringUtils.hasText(mentor.email()) ? mentor.email().trim() : mentor.id().toString());
            proposal.setMentorName(StringUtils.hasText(mentor.fullName()) ? mentor.fullName().trim() : proposal.getMentorEmail());
            proposal.setIocBatchId(resolvedBatchId);
            proposal.setIocBatchName(resolvedBatchName);
            proposal.setDurationWeeks(resolvedWeeks);
            proposal.setEvaluationTemplateId(request.evaluationTemplateId());
            proposal.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                    ? request.evaluationTemplateName().trim() : null);
            proposal.setTitle(optionalDraft != null && StringUtils.hasText(optionalDraft.title())
                    ? optionalDraft.title()
                    : "Đề xuất thực tập nội bộ — " + resolvedBatchName);
            proposal.setPosition(optionalDraft != null && StringUtils.hasText(optionalDraft.position())
                    ? optionalDraft.position()
                    : "Thực tập sinh IOC");
            proposal.setTopicName(proposal.getTitle());
            if (optionalDraft != null) {
                proposal.setJdDraftJson(serializeJdDraft(optionalDraft));
            }
            proposal.setCreatedJobId(null);
            proposal.setStatus(ProposalStatus.PENDING);
            proposal.setAwaitingParty("HR");
            proposal.setLastUpdatedByRole("STAFF");
            proposal.setRevisionCount(0);
            String msgText = StringUtils.hasText(request.message())
                    ? request.message().trim()
                    : (optionalDraft != null && isJdDraftComplete(optionalDraft)
                            ? "Cán bộ vận hành (Staff) đã gửi đề xuất Đợt thực tập, Giảng viên, Danh sách ứng viên và gợi ý JD Nội bộ để HR kiểm tra và xác nhận."
                            : "Cán bộ vận hành (Staff) đã gửi Đợt thực tập IOC, Giảng viên và Danh sách ứng viên để HR kiểm tra và tạo nội dung JD.");
            proposal.setMessage(msgText);

            InternalInternshipProposal saved = proposalRepository.save(proposal);
            List<InternalInternshipProposalCandidate> savedCandidates = replaceProposalCandidates(
                    saved.getId(), request.enrolledCandidateIds(), resolvedBatchId, candidatePrefetch);

            InternalInternshipProposalMessage initMsg = new InternalInternshipProposalMessage();
            initMsg.setProposalId(saved.getId());
            initMsg.setSenderId(staff != null && staff.getId() != null ? staff.getId() : company.getId());
            initMsg.setSenderRole("STAFF");
            initMsg.setSenderName(staffDisplayName);
            initMsg.setContent(msgText);
            messageRepository.save(initMsg);
            return new StaffProposalTxResult(saved, savedCandidates);
        });

        if (notificationClient != null) {
            try {
                notificationClient.sendSystemNotification(
                        targetHr.id(),
                        "Staff đề xuất thực tập nội bộ mới dành cho bạn",
                        staffDisplayName + " đã gửi Đợt " + txResult.saved().getIocBatchId()
                                + " (Giảng viên: " + txResult.saved().getMentorName() + ", " + txResult.savedCandidates().size()
                                + " ứng viên) tới bạn. Vui lòng kiểm tra và tạo/xác nhận JD.",
                        "/hr/internal-proposals",
                        Map.of("kind", "STAFF_PRIVATE_JD_PROPOSED", "proposalId", txResult.saved().getId().toString())
                );
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo đề xuất JD Staff tới HR {}: {}", targetHr.id(), ex.getMessage());
            }
        }

        return getProposalDetail(txResult.saved().getId(), staff);
    }

    public ProposalResponse reviewProposalByStaff(UUID proposalId, UserPrincipal staff, StaffProposalReviewRequest request) {
        InternalInternshipProposal precheckProposal = runInTx(true, () -> {
            InternalInternshipProposal p = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (p.getStatus() == ProposalStatus.ACCEPTED
                    || p.getStatus() == ProposalStatus.REJECTED
                    || p.getStatus() == ProposalStatus.CANCELLED
                    || p.getCreatedJobId() != null) {
                throw new ConflictException("Đề xuất đã được chốt hoặc đóng, không thể chỉnh sửa thêm");
            }
            if (StringUtils.hasText(p.getAwaitingParty()) && !"STAFF".equalsIgnoreCase(p.getAwaitingParty())) {
                throw new ConflictException("Hiện đang là lượt xác nhận của phía HR, Staff chưa thể chỉnh sửa tiếp");
            }
            Company company = companyRepository.findById(p.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa");
            }
            return p;
        });

        AuthClient.AuthUserSummary mentor = resolveAndValidateMentor(request.assignedMentorId());
        String resolvedBatchId = request.iocBatchId().trim();
        IocBatchOptionDto batchOpt = resolveBatchOption(resolvedBatchId);
        String resolvedBatchName = StringUtils.hasText(request.iocBatchName())
                ? request.iocBatchName().trim()
                : (batchOpt != null && StringUtils.hasText(batchOpt.name()) ? batchOpt.name() : resolvedBatchId);
        Integer resolvedWeeks = (batchOpt != null && batchOpt.durationWeeks() != null)
                ? batchOpt.durationWeeks()
                : request.durationWeeks();

        ProposalJdDraftDto requestNextDraft = request.jdDraft() != null
                ? buildAndValidateJdDraft(
                        request.jdDraft().title(),
                        request.jdDraft().position(),
                        request.jdDraft().level(),
                        request.jdDraft().quantity(),
                        request.jdDraft().city(),
                        request.jdDraft().address(),
                        request.jdDraft().workMode(),
                        request.jdDraft().salaryMin(),
                        request.jdDraft().salaryMax(),
                        request.jdDraft().description(),
                        request.jdDraft().requirements(),
                        request.jdDraft().benefits(),
                        request.jdDraft().deadline(),
                        request.jdDraft().skills())
                : null;

        Set<UUID> requestedCandidateIds = new LinkedHashSet<>();
        if (request.enrolledCandidateIds() != null) {
            for (UUID uid : request.enrolledCandidateIds()) {
                if (uid != null) requestedCandidateIds.add(uid);
            }
        }
        CandidatePrefetchData candidatePrefetch = prefetchCandidates(requestedCandidateIds);

        record StaffReviewTxResult(Company company, InternalInternshipProposal proposal, List<String> changeLines, String staffName) {}
        StaffReviewTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (proposal.getStatus() == ProposalStatus.ACCEPTED
                    || proposal.getStatus() == ProposalStatus.REJECTED
                    || proposal.getStatus() == ProposalStatus.CANCELLED
                    || proposal.getCreatedJobId() != null) {
                throw new ConflictException("Đề xuất đã được chốt hoặc đóng, không thể chỉnh sửa thêm");
            }
            if (StringUtils.hasText(proposal.getAwaitingParty()) && !"STAFF".equalsIgnoreCase(proposal.getAwaitingParty())) {
                throw new ConflictException("Hiện đang là lượt xác nhận của phía HR, Staff chưa thể chỉnh sửa tiếp");
            }
            Company company = companyRepository.findById(proposal.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa");
            }

            ProposalJdDraftDto currentDraft = deserializeJdDraft(proposal.getJdDraftJson());
            ProposalJdDraftDto nextDraft = requestNextDraft != null ? requestNextDraft : currentDraft;

            List<InternalInternshipProposalCandidate> oldCandidates = candidateRepository.findByProposalId(proposal.getId());
            List<UUID> currentCandidateIds = oldCandidates.stream()
                    .map(InternalInternshipProposalCandidate::getUserId)
                    .filter(Objects::nonNull)
                    .toList();
            Set<UUID> requestedCandidateSet = request.enrolledCandidateIds().stream()
                    .filter(Objects::nonNull)
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            boolean changed = !Objects.equals(proposal.getMentorId(), mentor.id())
                    || !Objects.equals(normalizeStr(proposal.getIocBatchId()), resolvedBatchId)
                    || !Objects.equals(proposal.getEvaluationTemplateId(), request.evaluationTemplateId())
                    || !new HashSet<>(currentCandidateIds).equals(requestedCandidateSet)
                    || !jdDraftsEqual(currentDraft, nextDraft);
            if (!changed && proposal.getRevisionCount() > 0) {
                throw new BadRequestException("Không có thông tin nào thay đổi. Nếu đã thống nhất hoàn toàn, vui lòng bấm Xác nhận & Tạo JD.");
            }

            UUID oldMentorId = proposal.getMentorId();
            String oldMentorLabel = formatMentorLabel(proposal.getMentorName(), proposal.getMentorEmail());
            String oldBatchId = proposal.getIocBatchId();
            String oldBatchName = proposal.getIocBatchName();
            UUID oldTemplateId = proposal.getEvaluationTemplateId();
            String oldTemplateName = proposal.getEvaluationTemplateName();

            proposal.setMentorId(mentor.id());
            proposal.setMentorEmail(StringUtils.hasText(mentor.email()) ? mentor.email().trim() : mentor.id().toString());
            proposal.setMentorName(StringUtils.hasText(mentor.fullName()) ? mentor.fullName().trim() : proposal.getMentorEmail());
            proposal.setIocBatchId(resolvedBatchId);
            proposal.setIocBatchName(resolvedBatchName);
            proposal.setDurationWeeks(resolvedWeeks);
            proposal.setEvaluationTemplateId(request.evaluationTemplateId());
            proposal.setEvaluationTemplateName(StringUtils.hasText(request.evaluationTemplateName())
                    ? request.evaluationTemplateName().trim() : null);
            if (nextDraft != null) {
                proposal.setTitle(nextDraft.title());
                proposal.setPosition(nextDraft.position());
                proposal.setTopicName(nextDraft.title());
                proposal.setJdDraftJson(serializeJdDraft(nextDraft));
            }
            proposal.setStatus(ProposalStatus.IN_DISCUSSION);
            proposal.setAwaitingParty("HR");
            proposal.setLastUpdatedByRole("STAFF");
            proposal.setRevisionCount(proposal.getRevisionCount() + 1);
            proposalRepository.save(proposal);

            List<InternalInternshipProposalCandidate> savedCandidates = replaceProposalCandidates(
                    proposal.getId(), request.enrolledCandidateIds(), resolvedBatchId, candidatePrefetch);

            List<String> changeLines = collectStaffReviewChangeLines(
                    oldBatchId,
                    oldBatchName,
                    resolvedBatchId,
                    resolvedBatchName,
                    oldMentorId,
                    oldMentorLabel,
                    mentor.id(),
                    formatMentorLabel(proposal.getMentorName(), proposal.getMentorEmail()),
                    oldTemplateId,
                    oldTemplateName,
                    proposal.getEvaluationTemplateId(),
                    proposal.getEvaluationTemplateName(),
                    oldCandidates,
                    savedCandidates,
                    currentDraft,
                    nextDraft);

            String staffName = staff != null && StringUtils.hasText(staff.getFullName())
                    ? staff.getFullName().trim()
                    : (staff != null && StringUtils.hasText(staff.getEmail()) ? staff.getEmail().trim() : "Cán bộ vận hành");
            InternalInternshipProposalMessage msg = new InternalInternshipProposalMessage();
            msg.setProposalId(proposal.getId());
            msg.setSenderId(staff != null && staff.getId() != null ? staff.getId() : company.getId());
            msg.setSenderRole("STAFF");
            msg.setSenderName(staffName);
            StringBuilder msgContent = new StringBuilder();
            msgContent.append(staffName).append(" đã cập nhật đề xuất và gửi lại HR kiểm tra, xác nhận:");
            for (String line : changeLines) {
                msgContent.append("\n").append(line);
            }
            if (StringUtils.hasText(request.comment())) {
                msgContent.append("\n• Ghi chú: ").append(request.comment().trim());
            }
            msg.setContent(msgContent.toString());
            messageRepository.save(msg);
            return new StaffReviewTxResult(company, proposal, changeLines, staffName);
        });

        String compactSummary = String.join("; ", txResult.changeLines());
        if (compactSummary.length() > 260) {
            compactSummary = compactSummary.substring(0, 257) + "...";
        }
        notifyTargetOrCompanyHrs(
                txResult.company(),
                txResult.proposal(),
                "Staff đã cập nhật thông tin đề xuất — Chờ HR xác nhận",
                txResult.staffName() + " đã cập nhật đề xuất \"" + txResult.proposal().getTitle() + "\": " + compactSummary,
                "/hr/internal-proposals",
                "STAFF_REVIEW_AWAITING_HR");

        return getProposalDetail(proposalId, staff);
    }

    public ProposalResponse reviewProposalByHr(UUID proposalId, UserPrincipal hr, HrProposalReviewRequest request) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        ProposalJdDraftDto nextDraft = buildAndValidateJdDraft(
                request.title(),
                request.position(),
                request.level(),
                request.quantity(),
                request.city(),
                request.address(),
                request.workMode(),
                request.salaryMin(),
                request.salaryMax(),
                request.description(),
                request.requirements(),
                request.benefits(),
                request.deadline(),
                request.skills());

        record HrReviewTxResult(Company company, InternalInternshipProposal proposal, List<String> changeLines, String hrName) {}
        HrReviewTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (!proposal.getCompanyId().equals(hr.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
            }
            if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(hr.getId())) {
                throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
            }
            if (proposal.getStatus() == ProposalStatus.ACCEPTED
                    || proposal.getStatus() == ProposalStatus.REJECTED
                    || proposal.getStatus() == ProposalStatus.CANCELLED
                    || proposal.getCreatedJobId() != null) {
                throw new ConflictException("Đề xuất đã được chốt hoặc đóng, không thể chỉnh sửa thêm");
            }
            if (StringUtils.hasText(proposal.getAwaitingParty()) && !"HR".equalsIgnoreCase(proposal.getAwaitingParty())) {
                throw new ConflictException("Hiện đang là lượt kiểm tra của phía Staff, HR chưa thể chỉnh sửa tiếp");
            }

            Company company = companyRepository.findById(hr.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
            if (company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp đang bị khóa");
            }

            ProposalJdDraftDto currentDraft = deserializeJdDraft(proposal.getJdDraftJson());

            if (currentDraft != null && jdDraftsEqual(currentDraft, nextDraft)) {
                throw new BadRequestException("Bạn chưa thay đổi nội dung JD nào. Nếu đã đồng ý hoàn toàn, vui lòng bấm Xác nhận & Tạo JD.");
            }

            proposal.setTitle(nextDraft.title());
            proposal.setPosition(nextDraft.position());
            proposal.setTopicName(nextDraft.title());
            proposal.setJdDraftJson(serializeJdDraft(nextDraft));
            if (proposal.getTargetHrId() == null && hr.getId() != null) {
                proposal.setTargetHrId(hr.getId());
                proposal.setTargetHrEmail(hr.getEmail());
                proposal.setTargetHrName(StringUtils.hasText(hr.getFullName()) ? hr.getFullName().trim() : hr.getEmail());
            }
            proposal.setHrModified(true);
            proposal.setStatus(ProposalStatus.IN_DISCUSSION);
            proposal.setAwaitingParty("STAFF");
            proposal.setLastUpdatedByRole("HR");
            proposal.setRevisionCount(proposal.getRevisionCount() + 1);
            proposalRepository.save(proposal);

            List<String> changeLines = collectJdDraftChangeLines(currentDraft, nextDraft);
            String hrName = StringUtils.hasText(hr.getFullName()) ? hr.getFullName().trim()
                    : (StringUtils.hasText(hr.getEmail()) ? hr.getEmail().trim() : "HR doanh nghiệp");
            InternalInternshipProposalMessage msg = new InternalInternshipProposalMessage();
            msg.setProposalId(proposal.getId());
            msg.setSenderId(hr.getId() != null ? hr.getId() : company.getId());
            msg.setSenderRole("HR");
            msg.setSenderName(hrName);
            StringBuilder msgContent = new StringBuilder();
            msgContent.append(hrName).append(" đã cập nhật nội dung JD \"").append(nextDraft.title())
                    .append("\" và gửi lại Cán bộ vận hành (Staff) kiểm tra, xác nhận:");
            for (String line : changeLines) {
                msgContent.append("\n").append(line);
            }
            if (StringUtils.hasText(request.comment())) {
                msgContent.append("\n• Ghi chú: ").append(request.comment().trim());
            }
            msg.setContent(msgContent.toString());
            messageRepository.save(msg);
            return new HrReviewTxResult(company, proposal, changeLines, hrName);
        });

        String compactSummary = String.join("; ", txResult.changeLines());
        if (compactSummary.length() > 260) {
            compactSummary = compactSummary.substring(0, 257) + "...";
        }
        notifyStaffProposalEvent(
                txResult.company(),
                txResult.proposal(),
                "STAFF".equalsIgnoreCase(txResult.proposal().getCreatedByRole()) ? txResult.proposal().getCreatedByUserId() : null,
                "HR đã gửi/cập nhật nội dung JD — Chờ Staff xác nhận",
                txResult.hrName() + " (" + txResult.company().getName() + ") đã cập nhật \"" + txResult.proposal().getTitle() + "\": " + compactSummary,
                "HR_REVIEW_AWAITING_STAFF");

        return getProposalDetail(proposalId, hr);
    }

    public ProposalResponse confirmProposal(UUID proposalId, UserPrincipal principal) {
        if (principal == null) {
            throw new ForbiddenException("Yêu cầu đăng nhập");
        }
        String role = normalizeRole(principal);
        boolean isStaffOrAdmin = "STAFF".equals(role) || "ADMIN".equals(role);
        boolean isHr = "HR".equals(role);
        if (!isStaffOrAdmin && !isHr) {
            throw new ForbiddenException("Chỉ HR hoặc Cán bộ vận hành (Staff) mới có quyền xác nhận chốt đề xuất");
        }
        String actorTurn = isStaffOrAdmin ? "STAFF" : "HR";

        record ConfirmSnapshot(
                InternalInternshipProposal proposal,
                List<UUID> candidateIds,
                ProposalJdDraftDto jdDraft,
                boolean legacyCreatedJob
        ) {}
        ConfirmSnapshot snap = runInTx(true, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (isHr) {
                if (principal.getCompanyId() == null || !proposal.getCompanyId().equals(principal.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
                }
                if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(principal.getId())) {
                    throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
                }
            }
            if (proposal.getCreatedJobId() != null) {
                if (isHr) {
                    return new ConfirmSnapshot(proposal, List.of(), null, true);
                }
                throw new ConflictException("Đề xuất này đã gắn với JD #" + proposal.getCreatedJobId());
            }
            if (proposal.getStatus() != ProposalStatus.PENDING && proposal.getStatus() != ProposalStatus.IN_DISCUSSION) {
                throw new ConflictException("Đề xuất đã được xử lý trước đó");
            }
            if (StringUtils.hasText(proposal.getAwaitingParty())
                    && !actorTurn.equalsIgnoreCase(proposal.getAwaitingParty())) {
                throw new ConflictException("Hiện đang là lượt xác nhận của phía "
                        + ("STAFF".equalsIgnoreCase(proposal.getAwaitingParty()) ? "Staff" : "HR")
                        + ", bạn chưa thể chốt đề xuất lúc này.");
            }
            if (proposal.getMentorId() == null || !StringUtils.hasText(proposal.getIocBatchId())) {
                throw new BadRequestException("Chưa có Đợt thực tập IOC hoặc Giảng viên phụ trách — Staff cần chọn trước khi chốt");
            }
            List<InternalInternshipProposalCandidate> candidates = candidateRepository.findByProposalId(proposal.getId());
            List<UUID> candidateIds = candidates.stream()
                    .map(InternalInternshipProposalCandidate::getUserId)
                    .filter(Objects::nonNull)
                    .toList();
            if (candidateIds.isEmpty()) {
                throw new BadRequestException("Chưa có Danh sách ứng viên tham gia — Staff cần chọn ít nhất 1 ứng viên trước khi chốt");
            }
            ProposalJdDraftDto jdDraft = deserializeJdDraft(proposal.getJdDraftJson());
            if (!isJdDraftComplete(jdDraft)) {
                throw new BadRequestException("Thông tin JD và kỹ năng bắt buộc chưa đầy đủ — HR cần nhập hoàn chỉnh trước khi chốt");
            }
            if (jobService == null) {
                throw new BadRequestException("Dịch vụ tạo JD chưa sẵn sàng");
            }
            return new ConfirmSnapshot(proposal, candidateIds, jdDraft, false);
        });

        if (snap.legacyCreatedJob()) {
            return acceptStaffProposal(proposalId, principal);
        }

        JobService.ProposalJobPrefetch jobPrefetch = jobService.prefetchForProposalJobCreation(
                snap.proposal(), snap.jdDraft(), snap.candidateIds());

        String actorName = StringUtils.hasText(principal.getFullName()) ? principal.getFullName().trim()
                : (StringUtils.hasText(principal.getEmail()) ? principal.getEmail().trim() : actorTurn);

        record ConfirmTxResult(InternalInternshipProposal proposal, Job activatedJob, Company company) {}
        ConfirmTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (isHr) {
                if (principal.getCompanyId() == null || !proposal.getCompanyId().equals(principal.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
                }
                if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(principal.getId())) {
                    throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
                }
            }
            if (proposal.getCreatedJobId() != null) {
                throw new ConflictException("Đề xuất này đã gắn với JD #" + proposal.getCreatedJobId());
            }
            if (proposal.getStatus() != ProposalStatus.PENDING && proposal.getStatus() != ProposalStatus.IN_DISCUSSION) {
                throw new ConflictException("Đề xuất đã được xử lý trước đó");
            }
            if (StringUtils.hasText(proposal.getAwaitingParty())
                    && !actorTurn.equalsIgnoreCase(proposal.getAwaitingParty())) {
                throw new ConflictException("Hiện đang là lượt xác nhận của phía "
                        + ("STAFF".equalsIgnoreCase(proposal.getAwaitingParty()) ? "Staff" : "HR")
                        + ", bạn chưa thể chốt đề xuất lúc này.");
            }
            if (proposal.getMentorId() == null || !StringUtils.hasText(proposal.getIocBatchId())) {
                throw new BadRequestException("Chưa có Đợt thực tập IOC hoặc Giảng viên phụ trách — Staff cần chọn trước khi chốt");
            }
            List<UUID> candidateIds = candidateRepository.findByProposalId(proposal.getId()).stream()
                    .map(InternalInternshipProposalCandidate::getUserId)
                    .filter(Objects::nonNull)
                    .toList();
            if (candidateIds.isEmpty()) {
                throw new BadRequestException("Chưa có Danh sách ứng viên tham gia — Staff cần chọn ít nhất 1 ứng viên trước khi chốt");
            }
            ProposalJdDraftDto jdDraft = deserializeJdDraft(proposal.getJdDraftJson());
            if (!isJdDraftComplete(jdDraft)) {
                throw new BadRequestException("Thông tin JD và kỹ năng bắt buộc chưa đầy đủ — HR cần nhập hoàn chỉnh trước khi chốt");
            }

            JobService.ActivatedPrivateJobResult jobResult = jobService.createActivatedPrivateJobFromProposalInTx(
                    proposal, jdDraft, candidateIds, principal, jobPrefetch);
            Job activatedJob = jobResult != null ? jobResult.job() : null;
            if (activatedJob == null) {
                throw new IllegalStateException("Không thể tạo và kích hoạt JD nội bộ từ đề xuất");
            }

            proposal.setCreatedJobId(activatedJob.getId());
            proposal.setStatus(ProposalStatus.ACCEPTED);
            proposal.setAwaitingParty(null);
            proposal.setReviewedBy(principal.getId());
            proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
            proposalRepository.save(proposal);

            InternalInternshipProposalMessage confirmMsg = new InternalInternshipProposalMessage();
            confirmMsg.setProposalId(proposal.getId());
            confirmMsg.setSenderId(principal.getId() != null ? principal.getId() : proposal.getCompanyId());
            confirmMsg.setSenderRole(isHr ? "HR" : role);
            confirmMsg.setSenderName(actorName);
            confirmMsg.setContent("Hai bên đã thống nhất hoàn toàn (" + actorName + " xác nhận chốt cuối). JD Nội bộ \""
                    + activatedJob.getTitle() + "\" đã được tạo và kích hoạt chính thức vào đợt IOC.");
            messageRepository.save(confirmMsg);

            Company company = jobResult.company() != null
                    ? jobResult.company()
                    : companyRepository.findById(proposal.getCompanyId()).orElse(null);
            return new ConfirmTxResult(proposal, activatedJob, company);
        });

        Job activatedJob = txResult.activatedJob();
        Company company = txResult.company();
        jobService.notifyAndSyncActivatedPrivateJob(activatedJob, company, principal.getId());

        String companyName = company != null ? company.getName() : "Doanh nghiệp";
        if (isHr) {
            UUID targetStaffId = "STAFF".equalsIgnoreCase(txResult.proposal().getCreatedByRole())
                    ? txResult.proposal().getCreatedByUserId()
                    : null;
            notifyStaffProposalEvent(
                    company,
                    txResult.proposal(),
                    targetStaffId,
                    "HR đã xác nhận chốt & kích hoạt JD Nội bộ",
                    actorName + " (" + companyName + ") đã xác nhận chốt đề xuất \"" + activatedJob.getTitle()
                            + "\". JD Nội bộ đã được kích hoạt và đồng bộ học viên vào đợt IOC.",
                    "PROPOSAL_CONFIRMED_JOB_CREATED");
        } else if (company != null) {
            notifyTargetOrCompanyHrs(
                    company,
                    txResult.proposal(),
                    "Staff đã xác nhận chốt & tạo JD Nội bộ",
                    actorName + " đã xác nhận chốt đề xuất \"" + txResult.proposal().getTitle()
                            + "\". JD Nội bộ đã được kích hoạt và đồng bộ học viên vào đợt IOC.",
                    "/hr/jobs/" + activatedJob.getId(),
                    "PROPOSAL_CONFIRMED_JOB_CREATED");
        }

        return getProposalDetail(proposalId, principal);
    }

    public ProposalResponse rejectProposalByStaff(UUID proposalId, UserPrincipal staff, RejectProposalRequest request) {
        String staffName = staff != null && StringUtils.hasText(staff.getFullName()) ? staff.getFullName().trim()
                : (staff != null && StringUtils.hasText(staff.getEmail()) ? staff.getEmail().trim() : "Cán bộ vận hành");
        String reason = request.reason().trim();

        record StaffRejectTxResult(InternalInternshipProposal proposal, Company company) {}
        StaffRejectTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (proposal.getStatus() == ProposalStatus.ACCEPTED) {
                throw new ConflictException("Đề xuất đã được chốt tạo JD, không thể từ chối");
            }
            if (proposal.getStatus() == ProposalStatus.REJECTED || proposal.getStatus() == ProposalStatus.CANCELLED) {
                throw new ConflictException("Đề xuất đã được đóng trước đó");
            }

            proposal.setStatus(ProposalStatus.REJECTED);
            proposal.setHrNote(reason);
            proposal.setAwaitingParty(null);
            proposal.setReviewedBy(staff != null ? staff.getId() : null);
            proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
            proposalRepository.save(proposal);

            InternalInternshipProposalMessage msg = new InternalInternshipProposalMessage();
            msg.setProposalId(proposal.getId());
            msg.setSenderId(staff != null && staff.getId() != null ? staff.getId() : proposal.getCompanyId());
            msg.setSenderRole("STAFF");
            msg.setSenderName(staffName);
            msg.setContent(staffName + " đã từ chối đề xuất. Lý do: " + reason);
            messageRepository.save(msg);

            Company company = companyRepository.findById(proposal.getCompanyId()).orElse(null);
            return new StaffRejectTxResult(proposal, company);
        });

        if (txResult.company() != null) {
            notifyTargetOrCompanyHrs(
                    txResult.company(),
                    txResult.proposal(),
                    "Cán bộ vận hành (Staff) đã từ chối đề xuất JD Nội bộ",
                    staffName + " đã từ chối đề xuất \"" + txResult.proposal().getTitle() + "\". Lý do: " + reason,
                    "/hr/internal-proposals",
                    "STAFF_REJECTED_PROPOSAL");
        }
        if (txResult.proposal().getMentorId() != null && notificationClient != null) {
            try {
                notificationClient.sendSystemNotification(
                        txResult.proposal().getMentorId(),
                        "Đề xuất thực tập nội bộ đã bị từ chối",
                        staffName + " đã từ chối đề xuất \"" + txResult.proposal().getTitle() + "\". Lý do: " + reason,
                        "/mentor/internal-proposals",
                        Map.of("kind", "STAFF_REJECTED_PROPOSAL", "proposalId", txResult.proposal().getId().toString())
                );
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo từ chối tới Mentor {}: {}", txResult.proposal().getMentorId(), ex.getMessage());
            }
        }

        return getProposalDetail(proposalId, staff);
    }

    public ProposalResponse acceptStaffProposal(UUID proposalId, UserPrincipal hr) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        if (jobService == null) {
            throw new BadRequestException("Dịch vụ kích hoạt JD chưa sẵn sàng");
        }
        record AcceptTxResult(InternalInternshipProposal proposal, Job activatedJob, Company company, boolean delegateToConfirm) {}
        AcceptTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (!proposal.getCompanyId().equals(hr.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
            }
            if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(hr.getId())) {
                throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
            }
            if (!"STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) {
                throw new BadRequestException("Đề xuất này không phải đề xuất JD Nội bộ do Staff khởi tạo");
            }
            if (proposal.getCreatedJobId() == null) {
                return new AcceptTxResult(proposal, null, null, true);
            }
            if (proposal.getStatus() != ProposalStatus.PENDING && proposal.getStatus() != ProposalStatus.IN_DISCUSSION) {
                throw new ConflictException("Đề xuất đã được xử lý trước đó");
            }
            if (proposal.isHrModified()) {
                throw new ConflictException(
                        "JD Nội bộ đã được HR chỉnh sửa so với bản đề xuất ban đầu của Staff. Vui lòng gửi lại Staff phê duyệt trước khi kích hoạt.");
            }
            JobService.ActivatedPrivateJobResult jobResult =
                    jobService.activateStaffProposedPrivateJobInTx(proposal.getCreatedJobId(), hr, true);
            proposal.setStatus(ProposalStatus.ACCEPTED);
            proposal.setAwaitingParty(null);
            proposal.setReviewedBy(hr.getId());
            proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
            proposalRepository.save(proposal);

            Job activatedJob = jobResult != null ? jobResult.job() : null;
            Company company = (jobResult != null && jobResult.company() != null)
                    ? jobResult.company()
                    : companyRepository.findById(proposal.getCompanyId()).orElse(null);
            return new AcceptTxResult(proposal, activatedJob, company, false);
        });
        if (txResult.delegateToConfirm()) {
            return confirmProposal(proposalId, hr);
        }

        jobService.notifyAndSyncActivatedPrivateJob(txResult.activatedJob(), txResult.company(), hr.getId());
        notifyStaffProposalAccepted(
                txResult.proposal().getId(),
                txResult.company() != null ? txResult.company().getName() : "Doanh nghiệp",
                hr);
        return getProposalDetail(proposalId, hr);
    }

    @Transactional(readOnly = true)
    public boolean isStaffOriginatedProposal(UUID proposalId) {
        if (proposalId == null) return false;
        return proposalRepository.findById(proposalId)
                .map(p -> "STAFF".equalsIgnoreCase(p.getCreatedByRole()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean isProposalHrModified(UUID proposalId) {
        if (proposalId == null) return false;
        return proposalRepository.findById(proposalId)
                .map(InternalInternshipProposal::isHrModified)
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public UUID getProposalCreatorId(UUID proposalId) {
        if (proposalId == null) return null;
        return proposalRepository.findById(proposalId)
                .map(InternalInternshipProposal::getCreatedByUserId)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public UUID getProposalTargetHrId(UUID proposalId) {
        if (proposalId == null) return null;
        return proposalRepository.findById(proposalId)
                .map(InternalInternshipProposal::getTargetHrId)
                .orElse(null);
    }

    @Transactional
    public void markProposalHrModified(UUID proposalId, Job updatedJob) {
        if (proposalId == null) return;
        proposalRepository.findById(proposalId).ifPresent(proposal -> {
            if (!"STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) return;
            if (proposal.getStatus() == ProposalStatus.ACCEPTED
                    || proposal.getStatus() == ProposalStatus.REJECTED
                    || proposal.getStatus() == ProposalStatus.CANCELLED) {
                return;
            }
            proposal.setHrModified(true);
            syncProposalMetadataFromJob(proposal, updatedJob);
            proposalRepository.save(proposal);
        });
    }

    @Transactional
    public void markStaffProposalPendingReapproval(UUID proposalId, Job submittedJob, String companyName, UserPrincipal hr) {
        if (proposalId == null) return;
        proposalRepository.findById(proposalId).ifPresent(proposal -> {
            if (!"STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) return;
            proposal.setHrModified(true);
            if (proposal.getStatus() == ProposalStatus.PENDING) {
                proposal.setStatus(ProposalStatus.IN_DISCUSSION);
            }
            syncProposalMetadataFromJob(proposal, submittedJob);
            proposalRepository.save(proposal);

            String hrName = hr != null && StringUtils.hasText(hr.getFullName())
                    ? hr.getFullName().trim()
                    : (hr != null && StringUtils.hasText(hr.getEmail()) ? hr.getEmail().trim() : "HR doanh nghiệp");
            InternalInternshipProposalMessage msg = new InternalInternshipProposalMessage();
            msg.setProposalId(proposal.getId());
            msg.setSenderId(hr != null && hr.getId() != null ? hr.getId() : proposal.getCompanyId());
            msg.setSenderRole("HR");
            msg.setSenderName(hrName);
            msg.setContent("HR đã chỉnh sửa nội dung JD Nội bộ \"" + proposal.getTitle()
                    + "\" và gửi lại Cán bộ vận hành (Staff) phê duyệt.");
            messageRepository.save(msg);

            if (notificationClient != null && proposal.getCreatedByUserId() != null) {
                UUID targetStaffId = proposal.getCreatedByUserId();
                String proposalTitle = proposal.getTitle();
                UUID propId = proposal.getId();
                UUID jobId = submittedJob != null ? submittedJob.getId() : null;
                String link = jobId != null ? "/staff/jobs/" + jobId : "/staff/internal-proposals";
                runAfterCommitAsync(() -> {
                    try {
                        notificationClient.sendSystemNotification(
                                targetStaffId,
                                "HR đã chỉnh sửa JD Nội bộ và gửi lại bạn phê duyệt",
                                hrName + " (" + (StringUtils.hasText(companyName) ? companyName : "Doanh nghiệp")
                                        + ") đã điều chỉnh nội dung JD \"" + proposalTitle
                                        + "\" và gửi lại Cán bộ vận hành duyệt trước khi kích hoạt IOC.",
                                link,
                                Map.of(
                                        "kind", "STAFF_PRIVATE_JD_MODIFIED_PENDING_APPROVAL",
                                        "proposalId", propId.toString(),
                                        "jobId", jobId != null ? jobId.toString() : ""
                                )
                        );
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo HR sửa JD tới Staff {}: {}", targetStaffId, ex.getMessage());
                    }
                });
            }
        });
    }

    private void syncProposalMetadataFromJob(InternalInternshipProposal proposal, Job job) {
        if (proposal == null || job == null) return;
        if (StringUtils.hasText(job.getTitle())) {
            proposal.setTitle(job.getTitle().trim());
            proposal.setTopicName(job.getTitle().trim());
        }
        if (StringUtils.hasText(job.getPosition())) {
            proposal.setPosition(job.getPosition().trim());
        }
        if (StringUtils.hasText(job.getIocBatchId())) {
            proposal.setIocBatchId(job.getIocBatchId().trim());
            proposal.setIocBatchName(StringUtils.hasText(job.getIocBatchName())
                    ? job.getIocBatchName().trim() : job.getIocBatchId().trim());
        }
        if (job.getDurationWeeks() != null) {
            proposal.setDurationWeeks(job.getDurationWeeks());
        }
        if (job.getAssignedMentorId() != null) {
            proposal.setMentorId(job.getAssignedMentorId());
            if (StringUtils.hasText(job.getAssignedMentorEmail())) {
                proposal.setMentorEmail(job.getAssignedMentorEmail().trim());
            }
            if (StringUtils.hasText(job.getAssignedMentorName())) {
                proposal.setMentorName(job.getAssignedMentorName().trim());
            }
        }
    }

    @Transactional(readOnly = true)
    public void verifyHrCanManageProposedJob(UUID proposalId, UserPrincipal hr) {
        if (proposalId == null || hr == null || hr.getId() == null) return;
        proposalRepository.findById(proposalId).ifPresent(proposal -> {
            UUID ownerHrId = resolveProposalOwnerHrId(proposal);
            if (ownerHrId != null && !ownerHrId.equals(hr.getId())) {
                throw new ForbiddenException(
                        "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp");
            }
        });
    }

    @Transactional(readOnly = true)
    public UUID resolveProposalOwnerHrId(UUID proposalId) {
        if (proposalId == null) return null;
        return proposalRepository.findById(proposalId)
                .map(this::resolveProposalOwnerHrId)
                .orElse(null);
    }

    private UUID resolveProposalOwnerHrId(InternalInternshipProposal proposal) {
        if (proposal == null) return null;
        if (proposal.getTargetHrId() != null) {
            return proposal.getTargetHrId();
        }
        if ("HR".equalsIgnoreCase(proposal.getCreatedByRole())) {
            return proposal.getCreatedByUserId();
        }
        return null;
    }

    public void notifyStaffProposalAccepted(UUID proposalId, String companyName, UserPrincipal hr) {
        if (notificationClient == null || proposalId == null) return;
        proposalRepository.findById(proposalId).ifPresent(proposal -> {
            if (!"STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) return;
            String hrName = hr != null && StringUtils.hasText(hr.getFullName())
                    ? hr.getFullName()
                    : (hr != null && StringUtils.hasText(hr.getEmail()) ? hr.getEmail() : "HR doanh nghiệp");
            Set<UUID> recipients = new LinkedHashSet<>();
            if (proposal.getCreatedByUserId() != null) {
                recipients.add(proposal.getCreatedByUserId());
            } else {
                List<UUID> reviewers = authClient.listReviewerUserIds();
                if (reviewers != null) recipients.addAll(reviewers);
            }
            for (UUID uid : recipients) {
                if (uid == null) continue;
                try {
                    notificationClient.sendSystemNotification(
                            uid,
                            "HR đã chấp nhận & kích hoạt JD Nội bộ bạn đề xuất",
                            hrName + " (" + (StringUtils.hasText(companyName) ? companyName : "Doanh nghiệp")
                                    + ") đã chấp nhận đề xuất JD Nội bộ \"" + proposal.getTitle()
                                    + "\". Hệ thống đã kích hoạt và ghi danh học viên vào đợt IOC.",
                            "/staff/internal-proposals",
                            Map.of("kind", "STAFF_PRIVATE_JD_ACCEPTED", "proposalId", proposal.getId().toString())
                    );
                } catch (Exception ex) {
                    log.warn("Không gửi được thông báo HR chấp nhận đề xuất tới Staff {}: {}", uid, ex.getMessage());
                }
            }
        });
    }

    private static final String DIRECT_PENDING_MESSAGE =
            "HR đã khởi tạo JD Nội bộ trực tiếp và gửi Cán bộ vận hành (Staff) chờ phê duyệt.";
    private static final String DIRECT_APPROVED_MESSAGE =
            "JD Nội bộ đã được Cán bộ vận hành (Staff) phê duyệt và kích hoạt ghi danh học viên vào đợt IOC.";

    public ProposalResponse getProposalDetail(UUID proposalId, UserPrincipal principal) {
        record DetailSnapshot(
                InternalInternshipProposal proposal,
                String companyName,
                List<InternalInternshipProposalCandidate> candidates,
                List<InternalInternshipProposalMessage> messages,
                Job linkedJob,
                List<JobEnrolledCandidate> liveEnrolled
        ) {}
        DetailSnapshot snap = runInTx(true, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            verifyProposalReadAccess(proposal, principal);
            String companyName = companyRepository.findById(proposal.getCompanyId())
                    .map(Company::getName)
                    .orElse("Doanh nghiệp");
            List<InternalInternshipProposalCandidate> candidates = candidateRepository.findByProposalId(proposal.getId());
            List<InternalInternshipProposalMessage> messages = messageRepository.findByProposalIdOrderByCreatedAtAsc(proposal.getId());
            Job linkedJob = (proposal.getCreatedJobId() != null && jobRepository != null)
                    ? jobRepository.findById(proposal.getCreatedJobId()).orElse(null)
                    : null;
            List<JobEnrolledCandidate> liveEnrolled = (proposal.getCreatedJobId() != null && enrolledCandidateRepository != null)
                    ? enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(proposal.getCreatedJobId())
                    : List.of();
            return new DetailSnapshot(proposal, companyName, candidates, messages, linkedJob, liveEnrolled);
        });
        List<ProposalParticipantDto> participants = resolveParticipantsByProposal(
                List.of(snap.proposal()),
                Map.of(snap.proposal().getId(), snap.messages())).getOrDefault(snap.proposal().getId(), List.of());
        return toResponse(
                snap.proposal(),
                snap.companyName(),
                snap.candidates(),
                snap.messages(),
                snap.linkedJob(),
                snap.liveEnrolled(),
                participants);
    }

    public ProposalResponse getOrCreateProposalByJobId(UUID jobId, UserPrincipal principal) {
        if (jobRepository == null) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng nội bộ");
        }
        record JobProposalSnapshot(
                InternalInternshipProposal proposal,
                String companyName,
                List<InternalInternshipProposalCandidate> candidates,
                List<InternalInternshipProposalMessage> messages,
                Job job,
                List<JobEnrolledCandidate> liveEnrolled
        ) {}
        JobProposalSnapshot snap = runInTx(false, () -> {
            Job job = jobRepository.findById(jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
            if (job.getVisibility() != JobVisibility.PRIVATE) {
                throw new BadRequestException("Khung trao đổi nội bộ chỉ áp dụng cho JD Nội bộ (Private)");
            }
            verifyJobDiscussionAccess(job, principal);

            InternalInternshipProposal proposal = null;
            if (job.getProposalId() != null) {
                proposal = proposalRepository.findById(job.getProposalId()).orElse(null);
            }
            if (proposal == null) {
                proposal = proposalRepository.findFirstByCreatedJobIdOrderByCreatedAtDesc(jobId).orElse(null);
            }
            if (proposal == null) {
                List<JobEnrolledCandidate> activeEnrolled = enrolledCandidateRepository != null
                        ? enrolledCandidateRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(job.getId(), JobEnrolledCandidate.STATUS_ACTIVE)
                        : List.of();
                UUID actorId = principal != null ? principal.getId() : null;
                String actorName = principal != null && StringUtils.hasText(principal.getFullName())
                        ? principal.getFullName()
                        : (principal != null ? principal.getEmail() : "Hệ thống");
                UUID createdId = ensureProposalForDirectPrivateJob(
                        job,
                        activeEnrolled,
                        actorId,
                        actorName,
                        job.getStatus() == JobStatus.APPROVED);
                if (createdId == null) {
                    throw new ResourceNotFoundException("Không thể khởi tạo luồng trao đổi cho JD nội bộ này");
                }
                job.setProposalId(createdId);
                jobRepository.save(job);
                proposal = proposalRepository.findById(createdId)
                        .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy luồng trao đổi JD nội bộ"));
            }

            if ("HR".equals(normalizeRole(principal))
                    && proposal.getTargetHrId() != null
                    && !proposal.getTargetHrId().equals(principal.getId())) {
                throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
            }

            String companyName = companyRepository.findById(proposal.getCompanyId())
                    .map(Company::getName)
                    .orElse("Doanh nghiệp");
            List<InternalInternshipProposalCandidate> candidates = candidateRepository.findByProposalId(proposal.getId());
            List<InternalInternshipProposalMessage> messages = messageRepository.findByProposalIdOrderByCreatedAtAsc(proposal.getId());
            List<JobEnrolledCandidate> liveEnrolled = enrolledCandidateRepository != null
                    ? enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(job.getId())
                    : List.of();
            return new JobProposalSnapshot(proposal, companyName, candidates, messages, job, liveEnrolled);
        });
        List<ProposalParticipantDto> participants = resolveParticipantsByProposal(
                List.of(snap.proposal()),
                Map.of(snap.proposal().getId(), snap.messages())).getOrDefault(snap.proposal().getId(), List.of());
        return toResponse(
                snap.proposal(),
                snap.companyName(),
                snap.candidates(),
                snap.messages(),
                snap.job(),
                snap.liveEnrolled(),
                participants);
    }

    public ProposalResponse postMessageByJobId(UUID jobId, UserPrincipal principal, ProposalMessageRequest request) {
        ProposalResponse proposal = getOrCreateProposalByJobId(jobId, principal);
        return postMessage(proposal.id(), principal, request);
    }

    public ProposalResponse postMessage(UUID proposalId, UserPrincipal principal, ProposalMessageRequest request) {
        String role = normalizeRole(principal);
        String senderName = StringUtils.hasText(principal.getFullName()) ? principal.getFullName() : principal.getEmail();

        record PostMessageTxResult(InternalInternshipProposal proposal, Company company) {}
        PostMessageTxResult txResult = runInTx(false, () -> {
            InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if ("MENTOR".equals(role)) {
                if (proposal.getMentorId() == null || !proposal.getMentorId().equals(principal.getId())) {
                    throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
                }
            } else if ("HR".equals(role)) {
                if (principal.getCompanyId() == null || !proposal.getCompanyId().equals(principal.getCompanyId())) {
                    throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
                }
                if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(principal.getId())) {
                    throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
                }
            } else if (!"STAFF".equals(role) && !"ADMIN".equals(role)) {
                throw new ForbiddenException("Chỉ Mentor, HR hoặc Cán bộ vận hành (Staff) mới có thể trao đổi trên đề xuất này");
            }

            if (proposal.getStatus() == ProposalStatus.REJECTED || proposal.getStatus() == ProposalStatus.CANCELLED) {
                throw new ConflictException("Đề xuất đã đóng, không thể gửi thêm trao đổi");
            }
            if (proposal.getCreatedJobId() != null && jobRepository != null) {
                Job linkedJob = jobRepository.findById(proposal.getCreatedJobId()).orElse(null);
                if (linkedJob != null && linkedJob.getStatus() == JobStatus.CLOSED) {
                    throw new ConflictException("Tin tuyển dụng đã đóng, chỉ được phép xem thông tin");
                }
            }

            InternalInternshipProposalMessage msg = new InternalInternshipProposalMessage();
            msg.setProposalId(proposal.getId());
            msg.setSenderId(principal.getId());
            msg.setSenderRole(role);
            msg.setSenderName(senderName);
            msg.setContent(request.content().trim());
            messageRepository.save(msg);

            if (proposal.getStatus() == ProposalStatus.PENDING) {
                proposal.setStatus(ProposalStatus.IN_DISCUSSION);
                proposalRepository.save(proposal);
            }

            Company company = companyRepository.findById(proposal.getCompanyId()).orElse(null);
            return new PostMessageTxResult(proposal, company);
        });

        InternalInternshipProposal proposal = txResult.proposal();
        Company company = txResult.company();
        if (notificationClient != null) {
            if ("HR".equals(role)) {
                if (proposal.getMentorId() != null) {
                    notificationClient.sendSystemNotification(
                            proposal.getMentorId(),
                            "HR đã phản hồi đề xuất thực tập nội bộ",
                            "HR công ty " + (company != null ? company.getName() : "") + " đã phản hồi đề xuất \"" + proposal.getTitle() + "\"",
                            "/mentor/internal-proposals",
                            Map.of("kind", "INTERNAL_PROPOSAL_MESSAGE", "proposalId", proposal.getId().toString())
                    );
                }
                if (proposal.getCreatedJobId() != null
                        || "HR".equalsIgnoreCase(proposal.getCreatedByRole())
                        || "STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) {
                    notifyReviewersHrMessage(company, proposal, senderName);
                }
            } else if ("STAFF".equals(role) || "ADMIN".equals(role)) {
                if (company != null) {
                    notifyCompanyHrsStaffMessage(company, proposal, senderName);
                }
                if (proposal.getMentorId() != null) {
                    notificationClient.sendSystemNotification(
                            proposal.getMentorId(),
                            "Cán bộ vận hành (Staff) đã gửi trao đổi về JD nội bộ",
                            (StringUtils.hasText(senderName) ? senderName : "Staff")
                                    + " đã nhắn tin trong luồng JD nội bộ \"" + proposal.getTitle() + "\".",
                            "/mentor/internal-proposals",
                            Map.of("kind", "INTERNAL_PROPOSAL_MESSAGE", "proposalId", proposal.getId().toString())
                    );
                }
            } else {
                if (company != null) {
                    notifyCompanyHrsMessage(company, proposal);
                }
                if (proposal.getCreatedJobId() != null || "STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) {
                    notifyReviewersMentorMessage(company, proposal);
                }
            }
        }

        return getProposalDetail(proposalId, principal);
    }

    public ProposalResponse rejectProposal(UUID proposalId, UserPrincipal hr, RejectProposalRequest request) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        InternalInternshipProposal proposal = runInTx(false, () -> {
            InternalInternshipProposal p = proposalRepository.findById(proposalId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
            if (!p.getCompanyId().equals(hr.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
            }
            if (p.getTargetHrId() != null && !p.getTargetHrId().equals(hr.getId())) {
                throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
            }
            if (p.getStatus() == ProposalStatus.ACCEPTED) {
                throw new ConflictException("Đề xuất đã được chấp nhận tạo JD, không thể từ chối");
            }

            p.setStatus(ProposalStatus.REJECTED);
            p.setHrNote(request.reason().trim());
            p.setReviewedBy(hr.getId());
            p.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
            proposalRepository.save(p);
            return p;
        });

        if ("STAFF".equalsIgnoreCase(proposal.getCreatedByRole())) {
            if (jobService != null && proposal.getCreatedJobId() != null) {
                jobService.closeRejectedStaffProposalJob(proposal.getCreatedJobId(), proposal.getHrNote());
            }
            if (notificationClient != null) {
                String hrName = StringUtils.hasText(hr.getFullName()) ? hr.getFullName() : hr.getEmail();
                Set<UUID> recipients = new LinkedHashSet<>();
                if (proposal.getCreatedByUserId() != null) {
                    recipients.add(proposal.getCreatedByUserId());
                } else {
                    List<UUID> reviewers = authClient.listReviewerUserIds();
                    if (reviewers != null) recipients.addAll(reviewers);
                }
                for (UUID uid : recipients) {
                    if (uid == null) continue;
                    try {
                        notificationClient.sendSystemNotification(
                                uid,
                                "HR đã từ chối đề xuất JD Nội bộ của Staff",
                                (StringUtils.hasText(hrName) ? hrName : "HR") + " đã từ chối đề xuất \""
                                        + proposal.getTitle() + "\" với lý do: " + proposal.getHrNote(),
                                "/staff/internal-proposals",
                                Map.of("kind", "STAFF_PRIVATE_JD_REJECTED", "proposalId", proposal.getId().toString())
                        );
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo từ chối đề xuất Staff tới {}: {}", uid, ex.getMessage());
                    }
                }
            }
        } else if (notificationClient != null && proposal.getMentorId() != null) {
            notificationClient.sendSystemNotification(
                    proposal.getMentorId(),
                    "Đề xuất thực tập nội bộ chưa được chấp nhận",
                    "Đề xuất \"" + proposal.getTitle() + "\" bị từ chối với lý do: " + proposal.getHrNote(),
                    "/mentor/internal-proposals",
                    Map.of("kind", "INTERNAL_PROPOSAL_REJECTED", "proposalId", proposal.getId().toString())
            );
        }

        return getProposalDetail(proposalId, hr);
    }

    @Transactional
    public void markProposalAccepted(UUID proposalId, UUID companyId, UUID hrUserId, UUID createdJobId) {
        if (proposalId == null) return;
        InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
        if (companyId != null && !companyId.equals(proposal.getCompanyId())) {
            throw new ForbiddenException("Đề xuất này không thuộc doanh nghiệp của bạn");
        }
        if (proposal.getStatus() == ProposalStatus.REJECTED || proposal.getStatus() == ProposalStatus.CANCELLED) {
            throw new ConflictException("Đề xuất đã bị từ chối hoặc hủy");
        }
        if (jobRepository != null && createdJobId != null) {
            jobRepository.findById(createdJobId).ifPresent(job -> syncProposalMetadataFromJob(proposal, job));
        }
        proposal.setStatus(ProposalStatus.ACCEPTED);
        proposal.setCreatedJobId(createdJobId);
        proposal.setReviewedBy(hrUserId);
        proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
        if (DIRECT_PENDING_MESSAGE.equals(proposal.getMessage())) {
            proposal.setMessage(DIRECT_APPROVED_MESSAGE);
        }
        proposalRepository.save(proposal);
    }

    @Transactional
    public void linkProposalToPendingJob(UUID proposalId, UUID companyId, UUID jobId) {
        if (proposalId == null || jobId == null) return;
        proposalRepository.findById(proposalId).ifPresent(proposal -> {
            if (companyId != null && !companyId.equals(proposal.getCompanyId())) {
                return;
            }
            if (proposal.getStatus() == ProposalStatus.REJECTED || proposal.getStatus() == ProposalStatus.CANCELLED) {
                return;
            }
            proposal.setCreatedJobId(jobId);
            if (proposal.getStatus() == ProposalStatus.PENDING) {
                proposal.setStatus(ProposalStatus.IN_DISCUSSION);
            }
            proposalRepository.save(proposal);
        });
    }

    @Transactional
    public UUID ensureProposalForDirectPrivateJob(
            com.example.jobservice.job.domain.Job job,
            List<JobEnrolledCandidate> activeEnrolled,
            UUID hrUserId,
            String hrDisplayName,
            boolean alreadyApproved) {
        if (job == null || job.getCompanyId() == null || job.getAssignedMentorId() == null) {
            return null;
        }
        if (job.getProposalId() != null) {
            return job.getProposalId();
        }

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        UUID resolvedTargetHrId = job.getOwnerHrId() != null ? job.getOwnerHrId() : hrUserId;
        proposal.setTargetHrId(resolvedTargetHrId);
        proposal.setCreatedByRole("HR");
        proposal.setCreatedByUserId(hrUserId);
        proposal.setCreatedByName(StringUtils.hasText(hrDisplayName) ? hrDisplayName.trim() : "HR doanh nghiệp");
        proposal.setMentorId(job.getAssignedMentorId());
        proposal.setMentorEmail(StringUtils.hasText(job.getAssignedMentorEmail())
                ? job.getAssignedMentorEmail().trim()
                : job.getAssignedMentorId().toString());
        proposal.setMentorName(StringUtils.hasText(job.getAssignedMentorName())
                ? job.getAssignedMentorName().trim()
                : proposal.getMentorEmail());
        proposal.setCompanyId(job.getCompanyId());
        proposal.setTitle(job.getTitle());
        proposal.setPosition(job.getPosition());
        proposal.setIocBatchId(StringUtils.hasText(job.getIocBatchId())
                ? job.getIocBatchId().trim()
                : (StringUtils.hasText(job.getPreferredBatch()) ? job.getPreferredBatch().trim() : ""));
        proposal.setIocBatchName(StringUtils.hasText(job.getIocBatchName())
                ? job.getIocBatchName().trim()
                : proposal.getIocBatchId());
        proposal.setTopicName(job.getTitle());
        proposal.setDurationWeeks(job.getDurationWeeks());
        proposal.setCreatedJobId(job.getId());
        proposal.setStatus(alreadyApproved ? ProposalStatus.ACCEPTED : ProposalStatus.IN_DISCUSSION);
        proposal.setMessage("HR đã khởi tạo JD Nội bộ trực tiếp và gửi Cán bộ vận hành (Staff) chờ phê duyệt.");
        if (alreadyApproved) {
            proposal.setReviewedBy(hrUserId);
            proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }

        InternalInternshipProposal saved = proposalRepository.save(proposal);
        if (activeEnrolled != null) {
            for (JobEnrolledCandidate ec : activeEnrolled) {
                if (ec == null || ec.getUserId() == null) continue;
                InternalInternshipProposalCandidate pc = new InternalInternshipProposalCandidate();
                pc.setProposalId(saved.getId());
                pc.setUserId(ec.getUserId());
                pc.setCandidateEmail(ec.getCandidateEmail());
                pc.setCandidateName(ec.getCandidateName());
                candidateRepository.save(pc);
            }
        }

        InternalInternshipProposalMessage initMsg = new InternalInternshipProposalMessage();
        initMsg.setProposalId(saved.getId());
        initMsg.setSenderId(hrUserId != null ? hrUserId : job.getCompanyId());
        initMsg.setSenderRole("HR");
        initMsg.setSenderName(StringUtils.hasText(hrDisplayName) ? hrDisplayName : "HR doanh nghiệp");
        initMsg.setContent("HR đã tạo JD Nội bộ \"" + job.getTitle() + "\" (đợt " + proposal.getIocBatchId()
                + ") và gửi Staff phê duyệt. Mentor có thể trao đổi trực tiếp tại đây.");
        messageRepository.save(initMsg);

        return saved.getId();
    }

    public List<MentorLookupDto> listMentors(String query) {
        return authClient.listMentors(query).stream()
                .map(m -> new MentorLookupDto(m.id(), m.email(), m.fullName()))
                .toList();
    }

    private static boolean isHrOnlyCaller(UserPrincipal principal) {
        if (principal == null || !StringUtils.hasText(principal.getRole())) {
            return false;
        }
        String normalized = principal.getRole().trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring("ROLE_".length());
        }
        return "HR".equals(normalized);
    }

    public List<CandidateLookupDto> searchCandidates(String keyword) {
        return searchCandidates(null, keyword);
    }

    public List<CandidateLookupDto> searchCandidates(UserPrincipal principal, String keyword) {
        boolean hrOnly = isHrOnlyCaller(principal);
        List<CandidateLookupDto> raw = searchCandidatesRaw(keyword, hrOnly);
        if (!hrOnly) {
            return raw;
        }
        return raw.stream()
                .map(c -> new CandidateLookupDto(c.userId(), c.fullName(), null, c.classCode()))
                .toList();
    }

    private List<CandidateLookupDto> searchCandidatesRaw(String keyword, boolean hrOnly) {
        List<CandidateLookupDto> raw = iocSyncClient.searchCandidates(keyword);
        String trimmedKeyword = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        Map<String, CandidateLookupDto> deduped = new LinkedHashMap<>();
        for (CandidateLookupDto c : raw) {
            if (c == null || c.userId() == null) continue;
            if (hrOnly && trimmedKeyword != null) {
                boolean matchesName = c.fullName() != null
                        && c.fullName().toLowerCase(Locale.ROOT).contains(trimmedKeyword);
                boolean matchesClass = c.classCode() != null
                        && c.classCode().toLowerCase(Locale.ROOT).contains(trimmedKeyword);
                if (!matchesName && !matchesClass) {
                    continue;
                }
            }
            String key = StringUtils.hasText(c.email())
                    ? "email:" + c.email().trim().toLowerCase(Locale.ROOT)
                    : "id:" + c.userId();
            deduped.putIfAbsent(key, c);
        }
        return new ArrayList<>(deduped.values());
    }

    public List<CandidateEligibilityDto> listCandidatesWithEligibility(String batchId, UUID excludeJobId, String keyword) {
        return listCandidatesWithEligibility(null, batchId, excludeJobId, keyword);
    }

    public List<CandidateEligibilityDto> listCandidatesWithEligibility(
            UserPrincipal principal, String batchId, UUID excludeJobId, String keyword) {
        boolean hrOnly = isHrOnlyCaller(principal);
        List<CandidateLookupDto> candidates = searchCandidatesRaw(keyword, hrOnly);
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = candidates.stream().map(CandidateLookupDto::userId).toList();

        record EligibilityDbSnapshot(
                Map<UUID, String> activeEnrolledBatchByUser,
                Map<UUID, List<InternDisciplinaryRestriction>> restrictionsByUser
        ) {}
        EligibilityDbSnapshot dbSnap = runInTx(true, () -> {
            Map<UUID, String> activeEnrolledBatchByUser = new HashMap<>();
            if (enrolledCandidateRepository != null) {
                List<JobEnrolledCandidate> activeRows = enrolledCandidateRepository.findByUserIdInAndStatus(
                        userIds, JobEnrolledCandidate.STATUS_ACTIVE);
                Set<UUID> otherJobIds = activeRows.stream()
                        .map(JobEnrolledCandidate::getJobId)
                        .filter(jid -> jid != null && (excludeJobId == null || !excludeJobId.equals(jid)))
                        .collect(Collectors.toSet());
                Set<UUID> liveJobIds = otherJobIds.isEmpty() || jobRepository == null
                        ? otherJobIds
                        : jobRepository.findAllById(otherJobIds).stream()
                                .filter(j -> j.getStatus() != JobStatus.CLOSED && j.getStatus() != JobStatus.REJECTED)
                                .map(Job::getId)
                                .collect(Collectors.toSet());
                for (JobEnrolledCandidate row : activeRows) {
                    if (excludeJobId != null && excludeJobId.equals(row.getJobId())) {
                        continue;
                    }
                    if (row.getJobId() != null && !liveJobIds.contains(row.getJobId())) {
                        continue;
                    }
                    activeEnrolledBatchByUser.putIfAbsent(
                            row.getUserId(),
                            StringUtils.hasText(row.getBatchId())
                                    ? row.getBatchId().trim()
                                    : (StringUtils.hasText(batchId) ? batchId.trim() : "IOC"));
                }
            }

            Map<UUID, List<InternDisciplinaryRestriction>> restrictionsByUser = new HashMap<>();
            if (restrictionRepository != null) {
                for (InternDisciplinaryRestriction r : restrictionRepository.findByUserIdInAndActiveTrue(userIds)) {
                    restrictionsByUser.computeIfAbsent(r.getUserId(), k -> new ArrayList<>()).add(r);
                }
            }
            return new EligibilityDbSnapshot(activeEnrolledBatchByUser, restrictionsByUser);
        });

        Map<UUID, String> activeEnrolledBatchByUser = dbSnap.activeEnrolledBatchByUser();
        Map<UUID, List<InternDisciplinaryRestriction>> restrictionsByUser = dbSnap.restrictionsByUser();

        Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships = iocSyncClient != null
                ? iocSyncClient.findActiveInternships(userIds)
                : Map.of();

        List<CandidateEligibilityDto> result = new ArrayList<>(candidates.size());
        for (CandidateLookupDto c : candidates) {
            InternalIocSyncClient.ActiveInternshipMatch activeMatch = activeInternships.get(c.userId());
            boolean activeElsewhere = activeMatch != null
                    && (excludeJobId == null || !excludeJobId.equals(activeMatch.jobId()));
            String enrolledBatch = activeEnrolledBatchByUser.get(c.userId());
            boolean alreadyActive = enrolledBatch != null || activeElsewhere;
            boolean hasActiveInternship = activeElsewhere || enrolledBatch != null;
            String activeLabel = activeElsewhere
                    ? (StringUtils.hasText(activeMatch.jobTitle())
                            ? activeMatch.jobTitle()
                            : (StringUtils.hasText(activeMatch.batchId()) ? "đợt " + activeMatch.batchId() : "hiện tại"))
                    : (enrolledBatch != null ? "đợt " + enrolledBatch : null);
            boolean batchSuspended = false;
            boolean globalRevoked = false;
            for (InternDisciplinaryRestriction r : restrictionsByUser.getOrDefault(c.userId(), List.of())) {
                if (InternDisciplinaryRestriction.TYPE_GLOBAL_INTERNAL_REVOKED.equals(r.getRestrictionType())) {
                    globalRevoked = true;
                } else if (InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED.equals(r.getRestrictionType())
                        && StringUtils.hasText(batchId)
                        && batchId.trim().equalsIgnoreCase(r.getScopeBatchId())) {
                    batchSuspended = true;
                }
            }
            String reason = null;
            if (globalRevoked) {
                reason = "Đã bị thu hồi quyền tham gia thực tập nội bộ (vi phạm đạo đức nghề nghiệp)";
            } else if (batchSuspended) {
                reason = "Đang bị đình chỉ thực tập nội bộ trong đợt " + batchId;
            } else if (activeElsewhere) {
                reason = "Đang có vị trí thực tập (" + activeLabel + ")";
            } else if (enrolledBatch != null) {
                reason = "Đang tham gia 1 JD thực tập nội bộ trong đợt " + enrolledBatch;
            }
            boolean eligible = (reason == null);
            if (hrOnly) {
                result.add(new CandidateEligibilityDto(
                        c.userId(),
                        c.fullName(),
                        null,
                        c.classCode(),
                        eligible,
                        false,
                        false,
                        false,
                        null,
                        false,
                        null
                ));
            } else {
                result.add(new CandidateEligibilityDto(
                        c.userId(),
                        c.fullName(),
                        c.email(),
                        c.classCode(),
                        eligible,
                        alreadyActive,
                        batchSuspended,
                        globalRevoked,
                        reason,
                        hasActiveInternship,
                        activeLabel
                ));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<ActiveCompanyOptionDto> listActiveCompanies() {
        return companyRepository.findAll().stream()
                .filter(c -> c.getStatus() != CompanyStatus.LOCKED)
                .sorted(Comparator.comparing(Company::getName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .map(c -> new ActiveCompanyOptionDto(c.getId(), c.getName(), c.getAddress(), c.getLogoUrl()))
                .toList();
    }

    public List<IocBatchOptionDto> listIocBatches() {
        return iocSyncClient.fetchIocBatches();
    }

    private List<ProposalResponse> mapProposalList(List<InternalInternshipProposal> list) {
        if (list.isEmpty()) return List.of();
        record ProposalDbData(
                Map<UUID, String> companyNames,
                Map<UUID, List<InternalInternshipProposalCandidate>> candidatesByProposal,
                Map<UUID, Job> jobsById,
                Map<UUID, List<JobEnrolledCandidate>> liveEnrolledByJob,
                Map<UUID, List<InternalInternshipProposalMessage>> messagesByProposal
        ) {}
        ProposalDbData db = runInTx(true, () -> {
            Set<UUID> companyIds = list.stream().map(InternalInternshipProposal::getCompanyId).collect(Collectors.toSet());
            Map<UUID, String> companyNames = companyRepository.findAllById(companyIds).stream()
                    .collect(Collectors.toMap(Company::getId, Company::getName, (a, b) -> a));

            List<UUID> proposalIds = list.stream().map(InternalInternshipProposal::getId).toList();
            Map<UUID, List<InternalInternshipProposalCandidate>> candidatesByProposal = candidateRepository
                    .findByProposalIdIn(proposalIds).stream()
                    .collect(Collectors.groupingBy(InternalInternshipProposalCandidate::getProposalId));

            Set<UUID> linkedJobIds = list.stream()
                    .map(InternalInternshipProposal::getCreatedJobId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<UUID, Job> jobsById = (!linkedJobIds.isEmpty() && jobRepository != null)
                    ? jobRepository.findAllById(linkedJobIds).stream()
                            .collect(Collectors.toMap(Job::getId, j -> j, (a, b) -> a))
                    : Map.of();
            Map<UUID, List<JobEnrolledCandidate>> liveEnrolledByJob = (!linkedJobIds.isEmpty() && enrolledCandidateRepository != null)
                    ? enrolledCandidateRepository.findByJobIdInOrderByEnrolledAtAsc(linkedJobIds).stream()
                            .collect(Collectors.groupingBy(JobEnrolledCandidate::getJobId))
                    : Map.of();
            Map<UUID, List<InternalInternshipProposalMessage>> messagesByProposal = messageRepository
                    .findByProposalIdInOrderByCreatedAtAsc(proposalIds).stream()
                    .collect(Collectors.groupingBy(InternalInternshipProposalMessage::getProposalId));
            return new ProposalDbData(companyNames, candidatesByProposal, jobsById, liveEnrolledByJob, messagesByProposal);
        });
        Map<UUID, List<ProposalParticipantDto>> participantsByProposal = resolveParticipantsByProposal(list, db.messagesByProposal());

        return list.stream()
                .map(p -> toResponse(
                        p,
                        db.companyNames().getOrDefault(p.getCompanyId(), "Doanh nghiệp"),
                        db.candidatesByProposal().getOrDefault(p.getId(), List.of()),
                        db.messagesByProposal().getOrDefault(p.getId(), List.of()),
                        p.getCreatedJobId() != null ? db.jobsById().get(p.getCreatedJobId()) : null,
                        p.getCreatedJobId() != null ? db.liveEnrolledByJob().getOrDefault(p.getCreatedJobId(), List.of()) : List.of(),
                        participantsByProposal.getOrDefault(p.getId(), List.of())
                ))
                .toList();
    }

    private Map<UUID, List<ProposalParticipantDto>> resolveParticipantsByProposal(
            List<InternalInternshipProposal> proposals,
            Map<UUID, List<InternalInternshipProposalMessage>> messagesByProposal) {
        if (proposals == null || proposals.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<AuthHrAccount>> companyHrsCache = new HashMap<>();
        List<UUID> reviewerIds = List.of();
        if (authClient != null) {
            for (InternalInternshipProposal p : proposals) {
                if (p.getTargetHrId() == null && p.getCompanyId() != null && !companyHrsCache.containsKey(p.getCompanyId())) {
                    try {
                        List<AuthHrAccount> accounts = authClient.listHrAccounts(p.getCompanyId());
                        companyHrsCache.put(p.getCompanyId(), accounts != null ? accounts : List.of());
                    } catch (Exception ex) {
                        companyHrsCache.put(p.getCompanyId(), List.of());
                    }
                }
            }
            try {
                List<UUID> rawReviewers = authClient.listReviewerUserIds();
                if (rawReviewers != null) {
                    reviewerIds = rawReviewers;
                }
            } catch (Exception ignored) {
            }
        }

        // Collect all draft participant maps (keyed by proposalId -> userId -> draft tuple)
        Map<UUID, Map<UUID, ParticipantSeed>> seedsByProposal = new LinkedHashMap<>();
        Set<UUID> allCandidateUserIds = new LinkedHashSet<>();

        for (InternalInternshipProposal p : proposals) {
            Map<UUID, ParticipantSeed> seeds = new LinkedHashMap<>();
            if (p.getMentorId() != null) {
                seeds.putIfAbsent(p.getMentorId(), new ParticipantSeed(
                        p.getMentorId(),
                        StringUtils.hasText(p.getMentorName()) ? p.getMentorName().trim() : p.getMentorEmail(),
                        p.getMentorEmail(),
                        "MENTOR"));
                allCandidateUserIds.add(p.getMentorId());
            }

            if (p.getTargetHrId() != null) {
                seeds.putIfAbsent(p.getTargetHrId(), new ParticipantSeed(
                        p.getTargetHrId(),
                        StringUtils.hasText(p.getTargetHrName()) ? p.getTargetHrName().trim() : p.getTargetHrEmail(),
                        p.getTargetHrEmail(),
                        "HR"));
                allCandidateUserIds.add(p.getTargetHrId());
            } else if (p.getCompanyId() != null) {
                for (AuthHrAccount hr : companyHrsCache.getOrDefault(p.getCompanyId(), List.of())) {
                    if (hr == null || hr.id() == null) continue;
                    boolean locked = hr.lockedAt() != null
                            || (StringUtils.hasText(hr.status()) && !"ACTIVE".equalsIgnoreCase(hr.status()));
                    if (locked) continue;
                    seeds.putIfAbsent(hr.id(), new ParticipantSeed(
                            hr.id(),
                            StringUtils.hasText(hr.fullName()) ? hr.fullName().trim() : hr.email(),
                            hr.email(),
                            "HR"));
                    allCandidateUserIds.add(hr.id());
                }
            }

            if (p.getCreatedByUserId() != null) {
                String creatorRole = StringUtils.hasText(p.getCreatedByRole())
                        ? p.getCreatedByRole().trim().toUpperCase(Locale.ROOT)
                        : (isHrOriginatedProposal(p) ? "HR" : "MENTOR");
                seeds.putIfAbsent(p.getCreatedByUserId(), new ParticipantSeed(
                        p.getCreatedByUserId(),
                        StringUtils.hasText(p.getCreatedByName()) ? p.getCreatedByName().trim() : creatorRole,
                        null,
                        creatorRole));
                allCandidateUserIds.add(p.getCreatedByUserId());
            }

            for (InternalInternshipProposalMessage msg : messagesByProposal.getOrDefault(p.getId(), List.of())) {
                if (msg == null || msg.getSenderId() == null) continue;
                String role = StringUtils.hasText(msg.getSenderRole())
                        ? msg.getSenderRole().trim().toUpperCase(Locale.ROOT)
                        : "STAFF";
                String name = StringUtils.hasText(msg.getSenderName()) ? msg.getSenderName().trim() : role;
                // Preserve stronger name if previously missing
                seeds.merge(msg.getSenderId(),
                        new ParticipantSeed(msg.getSenderId(), name, null, role),
                        (existing, incoming) -> !StringUtils.hasText(existing.name()) && StringUtils.hasText(incoming.name())
                                ? incoming : existing);
                allCandidateUserIds.add(msg.getSenderId());
            }

            seedsByProposal.put(p.getId(), seeds);
        }

        for (UUID reviewerId : reviewerIds) {
            if (reviewerId != null) {
                allCandidateUserIds.add(reviewerId);
            }
        }

        Set<UUID> onlineUserIds = Set.of();
        if (notificationClient != null && !allCandidateUserIds.isEmpty()) {
            try {
                Set<UUID> fetched = notificationClient.getOnlineUserIds(allCandidateUserIds);
                if (fetched != null) {
                    onlineUserIds = fetched;
                }
            } catch (Exception ignored) {
                onlineUserIds = Set.of();
            }
        }

        // Resolve profile names/roles ONLY for online reviewers not yet listed in proposals
        List<ParticipantSeed> onlineReviewers = new ArrayList<>();
        if (authClient != null && !reviewerIds.isEmpty() && !onlineUserIds.isEmpty()) {
            for (UUID reviewerId : reviewerIds) {
                if (reviewerId == null || !onlineUserIds.contains(reviewerId)) continue;
                try {
                    AuthClient.AuthUserSummary summary = authClient.getUserById(reviewerId);
                    if (summary != null) {
                        String role = StringUtils.hasText(summary.role())
                                ? summary.role().trim().toUpperCase(Locale.ROOT).replace("ROLE_", "")
                                : "STAFF";
                        String name = StringUtils.hasText(summary.fullName())
                                ? summary.fullName().trim()
                                : (StringUtils.hasText(summary.email()) ? summary.email().trim() : role);
                        onlineReviewers.add(new ParticipantSeed(reviewerId, name, summary.email(), role));
                    }
                } catch (Exception ignored) {
                }
            }
        }

        Map<UUID, List<ProposalParticipantDto>> result = new HashMap<>();
        final Set<UUID> finalOnlineUserIds = onlineUserIds;
        for (Map.Entry<UUID, Map<UUID, ParticipantSeed>> entry : seedsByProposal.entrySet()) {
            Map<UUID, ParticipantSeed> merged = new LinkedHashMap<>(entry.getValue());
            for (ParticipantSeed onlineRev : onlineReviewers) {
                merged.putIfAbsent(onlineRev.userId(), onlineRev);
            }
            List<ProposalParticipantDto> list = merged.values().stream()
                    .map(s -> new ProposalParticipantDto(
                            s.userId(),
                            StringUtils.hasText(s.name()) ? s.name() : (StringUtils.hasText(s.email()) ? s.email() : s.role()),
                            s.email(),
                            s.role(),
                            finalOnlineUserIds.contains(s.userId())
                    ))
                    .sorted(Comparator
                            .comparing(ProposalParticipantDto::online).reversed()
                            .thenComparing(ProposalParticipantDto::name, Comparator.nullsLast(String::compareToIgnoreCase)))
                    .toList();
            result.put(entry.getKey(), list);
        }
        return result;
    }

    private record ParticipantSeed(UUID userId, String name, String email, String role) {}

    private ProposalResponse toResponse(
            InternalInternshipProposal p,
            String companyName,
            List<InternalInternshipProposalCandidate> candidates,
            List<InternalInternshipProposalMessage> messages) {
        return toResponse(p, companyName, candidates, messages, null, List.of(), List.of());
    }

    private ProposalResponse toResponse(
            InternalInternshipProposal p,
            String companyName,
            List<InternalInternshipProposalCandidate> candidates,
            List<InternalInternshipProposalMessage> messages,
            Job linkedJob,
            List<JobEnrolledCandidate> liveEnrolledRows,
            List<ProposalParticipantDto> participants) {
        // Nếu đã có JD nội bộ và bảng job_enrolled_candidates có dữ liệu, luôn hiển thị danh sách học viên ACTIVE thực tế mới nhất
        List<ProposalCandidateDto> effectiveCandidates;
        if (p.getCreatedJobId() != null && liveEnrolledRows != null && !liveEnrolledRows.isEmpty()) {
            Map<UUID, InternalInternshipProposalCandidate> snapshotByUser = candidates.stream()
                    .collect(Collectors.toMap(InternalInternshipProposalCandidate::getUserId, c -> c, (a, b) -> a));
            effectiveCandidates = liveEnrolledRows.stream()
                    .filter(row -> JobEnrolledCandidate.STATUS_ACTIVE.equalsIgnoreCase(row.getStatus()))
                    .map(row -> {
                        InternalInternshipProposalCandidate snap = snapshotByUser.get(row.getUserId());
                        String email = StringUtils.hasText(row.getCandidateEmail())
                                ? row.getCandidateEmail()
                                : (snap != null ? snap.getCandidateEmail() : null);
                        String name = StringUtils.hasText(row.getCandidateName())
                                ? row.getCandidateName()
                                : (snap != null ? snap.getCandidateName() : null);
                        return new ProposalCandidateDto(
                                row.getUserId(),
                                email,
                                name,
                                snap != null ? snap.getNote() : null);
                    })
                    .toList();
        } else {
            effectiveCandidates = candidates.stream()
                    .map(c -> new ProposalCandidateDto(c.getUserId(), c.getCandidateEmail(), c.getCandidateName(), c.getNote()))
                    .toList();
        }

        String effectiveMessage = p.getMessage();
        String jobStatus = linkedJob != null && linkedJob.getStatus() != null ? linkedJob.getStatus().name() : null;
        if (linkedJob != null && linkedJob.getStatus() != null && DIRECT_PENDING_MESSAGE.equals(effectiveMessage)) {
            effectiveMessage = switch (linkedJob.getStatus()) {
                case APPROVED -> DIRECT_APPROVED_MESSAGE;
                case REJECTED -> "JD Nội bộ đã bị Cán bộ vận hành (Staff) trả lại để chỉnh sửa.";
                case CLOSED -> "JD Nội bộ đã được đóng.";
                default -> effectiveMessage;
            };
        }

        String effectiveTitle = linkedJob != null && StringUtils.hasText(linkedJob.getTitle())
                ? linkedJob.getTitle() : p.getTitle();
        String effectivePosition = linkedJob != null && StringUtils.hasText(linkedJob.getPosition())
                ? linkedJob.getPosition() : p.getPosition();
        String effectiveBatchId = linkedJob != null && StringUtils.hasText(linkedJob.getIocBatchId())
                ? linkedJob.getIocBatchId() : p.getIocBatchId();
        String effectiveBatchName = linkedJob != null && StringUtils.hasText(linkedJob.getIocBatchName())
                ? linkedJob.getIocBatchName() : p.getIocBatchName();
        Integer effectiveWeeks = linkedJob != null && linkedJob.getDurationWeeks() != null
                ? linkedJob.getDurationWeeks() : p.getDurationWeeks();
        ProposalJdDraftDto parsedDraft = deserializeJdDraft(p.getJdDraftJson());
        if (parsedDraft == null && linkedJob != null) {
            parsedDraft = synthesizeDraftFromJob(linkedJob);
        }
        BigDecimal effectiveSalaryMin = linkedJob != null ? linkedJob.getSalaryMin()
                : (parsedDraft != null ? parsedDraft.salaryMin() : null);
        BigDecimal effectiveSalaryMax = linkedJob != null ? linkedJob.getSalaryMax()
                : (parsedDraft != null ? parsedDraft.salaryMax() : null);

        return new ProposalResponse(
                p.getId(),
                p.getMentorId(),
                p.getMentorEmail(),
                p.getMentorName(),
                p.getCompanyId(),
                companyName,
                effectiveTitle,
                effectivePosition,
                effectiveBatchId,
                effectiveBatchName,
                p.getGroupName(),
                p.getTopicName(),
                effectiveWeeks,
                p.getStartDate(),
                p.getEndDate(),
                effectiveMessage,
                p.getHrNote(),
                p.getStatus(),
                p.getCreatedJobId(),
                p.getCreatedAt(),
                p.getUpdatedAt(),
                effectiveCandidates,
                messages.stream()
                        .map(m -> new ProposalMessageDto(m.getId(), m.getSenderId(), m.getSenderRole(), m.getSenderName(), m.getContent(), m.getCreatedAt()))
                        .toList(),
                jobStatus,
                linkedJob != null ? linkedJob.getRejectedReason() : null,
                linkedJob != null ? linkedJob.getReviewedBy() : null,
                linkedJob != null ? linkedJob.getReviewedAt() : null,
                StringUtils.hasText(p.getCreatedByRole())
                        ? p.getCreatedByRole()
                        : (isHrOriginatedProposal(p) ? "HR" : "MENTOR"),
                p.getCreatedByUserId(),
                p.getCreatedByName(),
                p.getTargetHrId(),
                p.getTargetHrEmail(),
                p.getTargetHrName(),
                p.isHrModified(),
                effectiveSalaryMin,
                effectiveSalaryMax,
                participants != null ? participants : List.of(),
                p.getAwaitingParty(),
                p.getLastUpdatedByRole(),
                p.getRevisionCount(),
                p.getEvaluationTemplateId(),
                p.getEvaluationTemplateName(),
                parsedDraft
        );
    }

    private void verifyProposalReadAccess(InternalInternshipProposal proposal, UserPrincipal principal) {
        String role = normalizeRole(principal);
        if ("STAFF".equals(role) || "ADMIN".equals(role)) return;
        if ("MENTOR".equals(role) && proposal.getMentorId() != null && proposal.getMentorId().equals(principal.getId())) return;
        if ("HR".equals(role) && principal.getCompanyId() != null && proposal.getCompanyId().equals(principal.getCompanyId())) {
            if (proposal.getTargetHrId() == null || proposal.getTargetHrId().equals(principal.getId())) {
                return;
            }
        }
        throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
    }

    private AuthClient.AuthUserSummary resolveAndValidateMentor(UUID mentorId) {
        if (mentorId == null) {
            throw new BadRequestException("Vui lòng chọn Giảng viên / Mentor phụ trách");
        }
        AuthClient.AuthUserSummary resolved = authClient != null ? authClient.getUserById(mentorId) : null;
        if (resolved == null) {
            throw new BadRequestException("Không tìm thấy hoặc không thể xác thực tài khoản Giảng viên / Mentor");
        }
        String role = resolved.role() != null ? resolved.role().trim() : "";
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }
        if (!"MENTOR".equalsIgnoreCase(role)) {
            throw new BadRequestException("Tài khoản được gán phụ trách phải có vai trò MENTOR");
        }
        return resolved;
    }

    private IocBatchOptionDto resolveBatchOption(String batchId) {
        if (!StringUtils.hasText(batchId)) return null;
        try {
            List<IocBatchOptionDto> batches = listIocBatches();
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

    private List<InternalInternshipProposalCandidate> replaceProposalCandidates(
            UUID proposalId,
            List<UUID> candidateIds,
            String batchId,
            CandidatePrefetchData prefetched) {
        Set<UUID> uniqueIds = new LinkedHashSet<>();
        if (candidateIds != null) {
            for (UUID uid : candidateIds) {
                if (uid != null) uniqueIds.add(uid);
            }
        }
        if (uniqueIds.isEmpty()) {
            throw new BadRequestException("Vui lòng chọn ít nhất 1 ứng viên tham gia");
        }

        List<InternalInternshipProposalCandidate> existingRows = candidateRepository.findByProposalId(proposalId);
        Map<UUID, InternalInternshipProposalCandidate> existingByUser = new LinkedHashMap<>();
        List<InternalInternshipProposalCandidate> toRemove = new ArrayList<>();
        for (InternalInternshipProposalCandidate row : existingRows) {
            if (row.getUserId() == null || !uniqueIds.contains(row.getUserId())) {
                toRemove.add(row);
            } else {
                existingByUser.put(row.getUserId(), row);
            }
        }
        if (!toRemove.isEmpty()) {
            candidateRepository.deleteAll(toRemove);
            candidateRepository.flush();
        }

        Map<UUID, CandidateLookupDto> profiles = prefetched != null ? prefetched.profiles() : Map.of();
        Map<UUID, InternalIocSyncClient.ActiveInternshipMatch> activeInternships = prefetched != null
                ? prefetched.activeInternships() : Map.of();

        List<InternalInternshipProposalCandidate> result = new ArrayList<>(uniqueIds.size());
        for (UUID uid : uniqueIds) {
            boolean alreadyInProposal = existingByUser.containsKey(uid);
            if (!alreadyInProposal) {
                if (complaintExecutionService != null) {
                    complaintExecutionService.validateCandidateEligibility(uid, batchId, null, null);
                }
                InternalIocSyncClient.ActiveInternshipMatch active = activeInternships.get(uid);
                if (active != null) {
                    CandidateLookupDto info = profiles.get(uid);
                    String label = info != null && StringUtils.hasText(info.fullName())
                            ? info.fullName()
                            : (info != null && StringUtils.hasText(info.email()) ? info.email() : uid.toString());
                    throw new ConflictException("Ứng viên " + label + " đã có vị trí thực tập đang hoạt động, không thể chọn thêm");
                }
            }
            InternalInternshipProposalCandidate entity = existingByUser.getOrDefault(uid, new InternalInternshipProposalCandidate());
            entity.setProposalId(proposalId);
            entity.setUserId(uid);
            CandidateLookupDto info = profiles.get(uid);
            if (info != null) {
                if (StringUtils.hasText(info.email())) entity.setCandidateEmail(info.email());
                if (StringUtils.hasText(info.fullName())) entity.setCandidateName(info.fullName());
            }
            result.add(candidateRepository.save(entity));
        }
        return result;
    }

    private ProposalJdDraftDto buildOptionalStaffJdDraft(CreateStaffPrivateJdProposalRequest request) {
        boolean hasAnyJdInput = StringUtils.hasText(request.title())
                || StringUtils.hasText(request.position())
                || request.level() != null
                || request.workMode() != null
                || request.deadline() != null
                || (request.skills() != null && !request.skills().isEmpty())
                || request.salaryMin() != null
                || request.salaryMax() != null
                || StringUtils.hasText(request.description())
                || StringUtils.hasText(request.requirements())
                || StringUtils.hasText(request.benefits());
        if (!hasAnyJdInput) {
            return null;
        }
        validateDraftSalaryAndDeadline(request.salaryMin(), request.salaryMax(), request.deadline());
        List<ProposalSkillDraftDto> skills = resolveSkillDrafts(request.skills());
        return new ProposalJdDraftDto(
                StringUtils.hasText(request.title()) ? request.title().trim() : null,
                StringUtils.hasText(request.position()) ? request.position().trim() : null,
                request.level() != null ? request.level() : JobLevel.INTERN,
                request.quantity() != null ? request.quantity() : Math.max(1, request.enrolledCandidateIds().size()),
                StringUtils.hasText(request.city()) ? request.city().trim() : null,
                StringUtils.hasText(request.address()) ? request.address().trim() : null,
                request.workMode() != null ? request.workMode() : WorkMode.ONSITE,
                request.salaryMin(),
                request.salaryMax(),
                StringUtils.hasText(request.description()) ? request.description().trim() : null,
                StringUtils.hasText(request.requirements()) ? request.requirements().trim() : null,
                StringUtils.hasText(request.benefits()) ? request.benefits().trim() : null,
                request.deadline(),
                skills);
    }

    private ProposalJdDraftDto buildAndValidateJdDraft(
            String title,
            String position,
            JobLevel level,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline,
            List<JobSkillItem> skills) {
        if (!StringUtils.hasText(title)) {
            throw new BadRequestException("Tiêu đề không được để trống");
        }
        if (!StringUtils.hasText(position)) {
            throw new BadRequestException("Vị trí không được để trống");
        }
        if (level == null || workMode == null) {
            throw new BadRequestException("Cấp bậc và chế độ làm việc không được để trống");
        }
        if (quantity == null || quantity < 1) {
            throw new BadRequestException("Số lượng tuyển phải lớn hơn hoặc bằng 1");
        }
        if (deadline == null) {
            throw new BadRequestException("Hạn nộp hồ sơ không được để trống");
        }
        validateDraftSalaryAndDeadline(salaryMin, salaryMax, deadline);

        List<ProposalSkillDraftDto> resolvedSkills = resolveSkillDrafts(skills);
        if (resolvedSkills.stream().noneMatch(ProposalSkillDraftDto::required)) {
            throw new BadRequestException("Cần ít nhất 1 kỹ năng bắt buộc cho JD nội bộ");
        }

        return new ProposalJdDraftDto(
                title.trim(),
                position.trim(),
                level,
                quantity,
                StringUtils.hasText(city) ? city.trim() : null,
                StringUtils.hasText(address) ? address.trim() : null,
                workMode,
                salaryMin,
                salaryMax,
                StringUtils.hasText(description) ? description.trim() : null,
                StringUtils.hasText(requirements) ? requirements.trim() : null,
                StringUtils.hasText(benefits) ? benefits.trim() : null,
                deadline,
                resolvedSkills);
    }

    private void validateDraftSalaryAndDeadline(BigDecimal min, BigDecimal max, LocalDate deadline) {
        if (min != null && min.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Lương tối thiểu không được âm");
        }
        if (max != null && max.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Lương tối đa không được âm");
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BadRequestException("Lương tối thiểu không được lớn hơn lương tối đa");
        }
        if (deadline != null) {
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
            if (deadline.isBefore(today)) {
                throw new BadRequestException("Hạn nộp hồ sơ phải từ hôm nay trở đi");
            }
        }
    }

    private List<ProposalSkillDraftDto> resolveSkillDrafts(List<JobSkillItem> skills) {
        if (skills == null || skills.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        List<ProposalSkillDraftDto> resolved = new ArrayList<>(skills.size());
        for (JobSkillItem item : skills) {
            if (item == null || !StringUtils.hasText(item.skillId())) {
                throw new BadRequestException("Mã kỹ năng không được để trống");
            }
            String key = item.skillId().trim().toUpperCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new BadRequestException("Kỹ năng bị trùng lặp: " + item.skillId());
            }
            CatalogSkill cat = skillCatalogClient != null
                    ? skillCatalogClient.findByIdOrCode(item.skillId().trim()).orElse(null)
                    : null;
            String id = cat != null ? cat.id() : item.skillId().trim();
            String code = cat != null ? cat.code() : item.skillId().trim();
            String name = cat != null ? cat.name() : item.skillId().trim();
            int minScore = item.minScore() != null ? item.minScore() : 0;
            resolved.add(new ProposalSkillDraftDto(id, code, name, Boolean.TRUE.equals(item.required()), minScore));
        }
        return resolved;
    }

    private boolean isJdDraftComplete(ProposalJdDraftDto draft) {
        return draft != null
                && StringUtils.hasText(draft.title())
                && StringUtils.hasText(draft.position())
                && draft.level() != null
                && draft.workMode() != null
                && draft.quantity() != null && draft.quantity() >= 1
                && draft.deadline() != null
                && draft.skills() != null
                && draft.skills().stream().anyMatch(ProposalSkillDraftDto::required);
    }

    private List<String> collectStaffReviewChangeLines(
            String oldBatchId,
            String oldBatchName,
            String newBatchId,
            String newBatchName,
            UUID oldMentorId,
            String oldMentorLabel,
            UUID newMentorId,
            String newMentorLabel,
            UUID oldTemplateId,
            String oldTemplateName,
            UUID newTemplateId,
            String newTemplateName,
            List<InternalInternshipProposalCandidate> oldCandidates,
            List<InternalInternshipProposalCandidate> newCandidates,
            ProposalJdDraftDto currentDraft,
            ProposalJdDraftDto nextDraft) {
        List<String> lines = new ArrayList<>();
        if (!Objects.equals(normalizeStr(oldBatchId), normalizeStr(newBatchId))) {
            lines.add("• Đợt thực tập IOC: "
                    + formatBatchLabel(oldBatchId, oldBatchName)
                    + " → "
                    + formatBatchLabel(newBatchId, newBatchName));
        }
        if (!Objects.equals(oldMentorId, newMentorId)) {
            lines.add("• Giảng viên / Mentor: "
                    + (StringUtils.hasText(oldMentorLabel) ? oldMentorLabel : "Chưa chọn")
                    + " → "
                    + newMentorLabel);
        }
        if (!Objects.equals(oldTemplateId, newTemplateId)) {
            lines.add("• Mẫu đánh giá: "
                    + (StringUtils.hasText(oldTemplateName) ? oldTemplateName : "Không chọn")
                    + " → "
                    + (StringUtils.hasText(newTemplateName) ? newTemplateName : "Không chọn"));
        }

        Map<UUID, String> oldById = new LinkedHashMap<>();
        if (oldCandidates != null) {
            for (InternalInternshipProposalCandidate c : oldCandidates) {
                if (c != null && c.getUserId() != null) {
                    oldById.put(c.getUserId(), formatCandidateLabel(c));
                }
            }
        }
        Map<UUID, String> newById = new LinkedHashMap<>();
        if (newCandidates != null) {
            for (InternalInternshipProposalCandidate c : newCandidates) {
                if (c != null && c.getUserId() != null) {
                    newById.put(c.getUserId(), formatCandidateLabel(c));
                }
            }
        }
        if (!oldById.keySet().equals(newById.keySet())) {
            List<String> added = newById.entrySet().stream()
                    .filter(e -> !oldById.containsKey(e.getKey()))
                    .map(Map.Entry::getValue)
                    .toList();
            List<String> removed = oldById.entrySet().stream()
                    .filter(e -> !newById.containsKey(e.getKey()))
                    .map(Map.Entry::getValue)
                    .toList();
            List<String> candParts = new ArrayList<>();
            if (!added.isEmpty()) {
                candParts.add("Thêm " + added.size() + " (" + joinMaxItems(added, 5) + ")");
            }
            if (!removed.isEmpty()) {
                candParts.add("Gỡ " + removed.size() + " (" + joinMaxItems(removed, 5) + ")");
            }
            lines.add("• Danh sách ứng viên (" + newById.size() + " người): " + String.join("; ", candParts));
        }

        if (nextDraft != null && !jdDraftsEqual(currentDraft, nextDraft)) {
            lines.addAll(collectJdDraftChangeLines(currentDraft, nextDraft));
        }
        if (lines.isEmpty()) {
            lines.add("• Xác nhận thiết lập đợt thực tập ("
                    + formatBatchLabel(newBatchId, newBatchName)
                    + ", Mentor " + newMentorLabel
                    + ", " + newById.size() + " ứng viên)");
        }
        return lines;
    }

    private List<String> collectJdDraftChangeLines(ProposalJdDraftDto prev, ProposalJdDraftDto next) {
        List<String> lines = new ArrayList<>();
        if (next == null) {
            return lines;
        }
        if (prev == null) {
            int skillCount = next.skills() != null ? next.skills().size() : 0;
            lines.add("• Khởi tạo nội dung JD: \"" + normalizeStr(next.title())
                    + "\" (" + normalizeStr(next.position())
                    + ", " + (next.quantity() != null ? next.quantity() : 1) + " vị trí"
                    + ", lương " + formatSalaryRange(next.salaryMin(), next.salaryMax())
                    + ", hạn nộp " + (next.deadline() != null ? next.deadline() : "—")
                    + ", " + skillCount + " kỹ năng)");
            return lines;
        }
        if (!Objects.equals(normalizeStr(prev.title()), normalizeStr(next.title()))) {
            lines.add("• Tiêu đề JD: \"" + orDash(prev.title()) + "\" → \"" + orDash(next.title()) + "\"");
        }
        if (!Objects.equals(normalizeStr(prev.position()), normalizeStr(next.position()))) {
            lines.add("• Vị trí tuyển dụng: " + orDash(prev.position()) + " → " + orDash(next.position()));
        }
        if (prev.level() != next.level()) {
            lines.add("• Cấp bậc: " + (prev.level() != null ? prev.level() : "—")
                    + " → " + (next.level() != null ? next.level() : "—"));
        }
        if (!Objects.equals(prev.quantity(), next.quantity())) {
            lines.add("• Số lượng tuyển: " + (prev.quantity() != null ? prev.quantity() : "—")
                    + " → " + (next.quantity() != null ? next.quantity() : "—"));
        }
        if (!Objects.equals(normalizeStr(prev.city()), normalizeStr(next.city()))) {
            lines.add("• Tỉnh / Thành phố: " + orDash(prev.city()) + " → " + orDash(next.city()));
        }
        if (!Objects.equals(normalizeStr(prev.address()), normalizeStr(next.address()))) {
            lines.add("• Địa chỉ làm việc: " + orDash(prev.address()) + " → " + orDash(next.address()));
        }
        if (prev.workMode() != next.workMode()) {
            lines.add("• Chế độ làm việc: " + (prev.workMode() != null ? prev.workMode() : "—")
                    + " → " + (next.workMode() != null ? next.workMode() : "—"));
        }
        if (!decimalsEqual(prev.salaryMin(), next.salaryMin()) || !decimalsEqual(prev.salaryMax(), next.salaryMax())) {
            lines.add("• Mức lương / Trợ cấp: "
                    + formatSalaryRange(prev.salaryMin(), prev.salaryMax())
                    + " → "
                    + formatSalaryRange(next.salaryMin(), next.salaryMax()));
        }
        if (!Objects.equals(prev.deadline(), next.deadline())) {
            lines.add("• Hạn nộp hồ sơ: " + (prev.deadline() != null ? prev.deadline() : "—")
                    + " → " + (next.deadline() != null ? next.deadline() : "—"));
        }
        if (!Objects.equals(normalizeStr(prev.description()), normalizeStr(next.description()))) {
            lines.add("• Mô tả công việc: Đã cập nhật");
        }
        if (!Objects.equals(normalizeStr(prev.requirements()), normalizeStr(next.requirements()))) {
            lines.add("• Yêu cầu ứng viên: Đã cập nhật");
        }
        if (!Objects.equals(normalizeStr(prev.benefits()), normalizeStr(next.benefits()))) {
            lines.add("• Phúc lợi & Quyền lợi: Đã cập nhật");
        }
        if (!skillSig(prev.skills()).equals(skillSig(next.skills()))) {
            lines.add("• Kỹ năng yêu cầu: " + summarizeSkillDiff(prev.skills(), next.skills()));
        }
        return lines;
    }

    private String summarizeSkillDiff(List<ProposalSkillDraftDto> prevSkills, List<ProposalSkillDraftDto> nextSkills) {
        Map<String, ProposalSkillDraftDto> prevMap = indexSkillsByCode(prevSkills);
        Map<String, ProposalSkillDraftDto> nextMap = indexSkillsByCode(nextSkills);
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        for (Map.Entry<String, ProposalSkillDraftDto> entry : nextMap.entrySet()) {
            ProposalSkillDraftDto oldSkill = prevMap.get(entry.getKey());
            ProposalSkillDraftDto newSkill = entry.getValue();
            if (oldSkill == null) {
                added.add(formatSkillItem(newSkill));
            } else if (oldSkill.required() != newSkill.required() || oldSkill.minScore() != newSkill.minScore()) {
                modified.add(skillDisplayName(newSkill) + " (" + oldSkill.minScore() + "đ → " + newSkill.minScore() + "đ"
                        + (oldSkill.required() != newSkill.required()
                                ? (newSkill.required() ? ", chuyển Bắt buộc" : ", chuyển Ưu tiên")
                                : "")
                        + ")");
            }
        }
        for (Map.Entry<String, ProposalSkillDraftDto> entry : prevMap.entrySet()) {
            if (!nextMap.containsKey(entry.getKey())) {
                removed.add(skillDisplayName(entry.getValue()));
            }
        }
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) parts.add("Thêm " + joinMaxItems(added, 5));
        if (!removed.isEmpty()) parts.add("Gỡ " + joinMaxItems(removed, 5));
        if (!modified.isEmpty()) parts.add("Điều chỉnh " + joinMaxItems(modified, 5));
        return parts.isEmpty() ? "Đã cập nhật" : String.join("; ", parts);
    }

    private Map<String, ProposalSkillDraftDto> indexSkillsByCode(List<ProposalSkillDraftDto> skills) {
        Map<String, ProposalSkillDraftDto> map = new LinkedHashMap<>();
        if (skills == null) return map;
        for (ProposalSkillDraftDto s : skills) {
            if (s == null || !StringUtils.hasText(s.skillId())) continue;
            map.put(s.skillId().trim().toUpperCase(Locale.ROOT), s);
        }
        return map;
    }

    private String skillDisplayName(ProposalSkillDraftDto s) {
        if (StringUtils.hasText(s.skillName())) return s.skillName().trim();
        if (StringUtils.hasText(s.skillCode())) return s.skillCode().trim();
        return s.skillId();
    }

    private String formatSkillItem(ProposalSkillDraftDto s) {
        return skillDisplayName(s) + " (" + s.minScore() + "đ, " + (s.required() ? "Bắt buộc" : "Ưu tiên") + ")";
    }

    private String formatBatchLabel(String batchId, String batchName) {
        if (!StringUtils.hasText(batchId)) return "Chưa chọn";
        String id = batchId.trim();
        if (StringUtils.hasText(batchName) && !batchName.trim().equalsIgnoreCase(id)) {
            return batchName.trim() + " (" + id + ")";
        }
        return id;
    }

    private String formatMentorLabel(String name, String email) {
        if (StringUtils.hasText(name)) return name.trim();
        if (StringUtils.hasText(email)) return email.trim();
        return "Chưa chọn";
    }

    private String formatCandidateLabel(InternalInternshipProposalCandidate c) {
        if (StringUtils.hasText(c.getCandidateName())) return c.getCandidateName().trim();
        if (StringUtils.hasText(c.getCandidateEmail())) return c.getCandidateEmail().trim();
        return c.getUserId() != null ? c.getUserId().toString().substring(0, 8) : "Ứng viên";
    }

    private String formatSalaryRange(BigDecimal min, BigDecimal max) {
        if (min == null && max == null) return "Thỏa thuận";
        if (min != null && max != null) return formatVnd(min) + " – " + formatVnd(max);
        if (min != null) return "Từ " + formatVnd(min);
        return "Lên đến " + formatVnd(max);
    }

    private String formatVnd(BigDecimal amount) {
        return String.format(Locale.US, "%,d đ", amount.longValue()).replace(',', '.');
    }

    private String joinMaxItems(List<String> items, int max) {
        if (items.size() <= max) return String.join(", ", items);
        return String.join(", ", items.subList(0, max)) + " và " + (items.size() - max) + " mục khác";
    }

    private String orDash(String s) {
        return StringUtils.hasText(s) ? s.trim() : "—";
    }

    private boolean jdDraftsEqual(ProposalJdDraftDto a, ProposalJdDraftDto b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return Objects.equals(normalizeStr(a.title()), normalizeStr(b.title()))
                && Objects.equals(normalizeStr(a.position()), normalizeStr(b.position()))
                && a.level() == b.level()
                && Objects.equals(a.quantity(), b.quantity())
                && Objects.equals(normalizeStr(a.city()), normalizeStr(b.city()))
                && Objects.equals(normalizeStr(a.address()), normalizeStr(b.address()))
                && a.workMode() == b.workMode()
                && decimalsEqual(a.salaryMin(), b.salaryMin())
                && decimalsEqual(a.salaryMax(), b.salaryMax())
                && Objects.equals(normalizeStr(a.description()), normalizeStr(b.description()))
                && Objects.equals(normalizeStr(a.requirements()), normalizeStr(b.requirements()))
                && Objects.equals(normalizeStr(a.benefits()), normalizeStr(b.benefits()))
                && Objects.equals(a.deadline(), b.deadline())
                && skillSig(a.skills()).equals(skillSig(b.skills()));
    }

    private Set<String> skillSig(List<ProposalSkillDraftDto> skills) {
        if (skills == null || skills.isEmpty()) return Set.of();
        Set<String> set = new HashSet<>();
        for (ProposalSkillDraftDto s : skills) {
            if (s == null) continue;
            set.add((s.skillId() != null ? s.skillId().trim().toUpperCase(Locale.ROOT) : "")
                    + "|" + s.required()
                    + "|" + s.minScore());
        }
        return set;
    }

    private boolean decimalsEqual(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.compareTo(b) == 0;
    }

    private String normalizeStr(String s) {
        return s == null ? "" : s.trim();
    }

    private String serializeJdDraft(ProposalJdDraftDto draft) {
        if (draft == null) return null;
        try {
            return objectMapper.writeValueAsString(draft);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể lưu nháp nội dung JD", ex);
        }
    }

    private ProposalJdDraftDto deserializeJdDraft(String json) {
        if (!StringUtils.hasText(json)) return null;
        try {
            return objectMapper.readValue(json, ProposalJdDraftDto.class);
        } catch (Exception ex) {
            log.warn("Không đọc được jd_draft_json: {}", ex.getMessage());
            return null;
        }
    }

    private ProposalJdDraftDto synthesizeDraftFromJob(Job job) {
        List<ProposalSkillDraftDto> skillDrafts = List.of();
        if (jobSkillRepository != null && job.getId() != null) {
            skillDrafts = jobSkillRepository.findByJobId(job.getId()).stream()
                    .map(s -> new ProposalSkillDraftDto(
                            s.getSkillId(),
                            s.getSkillCode(),
                            s.getSkillName(),
                            s.isRequired(),
                            s.getMinScore()))
                    .toList();
        }
        return new ProposalJdDraftDto(
                job.getTitle(),
                job.getPosition(),
                job.getLevel(),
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
                skillDrafts);
    }

    private void runAfterCommitAsync(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(task);
                }
            });
        } else {
            // Chạy đồng bộ khi không có transaction boundary (ví dụ unit test Mockito)
            task.run();
        }
    }

    private void notifyStaffProposalEvent(
            Company company,
            InternalInternshipProposal proposal,
            UUID specificStaffUserId,
            String title,
            String body,
            String kind) {
        if (notificationClient == null || proposal == null || proposal.getId() == null) return;
        UUID proposalId = proposal.getId();
        runAfterCommitAsync(() -> {
            try {
                Set<UUID> recipients = new LinkedHashSet<>();
                if (specificStaffUserId != null) {
                    recipients.add(specificStaffUserId);
                } else if (authClient != null) {
                    List<UUID> reviewerIds = authClient.listReviewerUserIds();
                    if (reviewerIds != null) recipients.addAll(reviewerIds);
                }
                for (UUID uid : recipients) {
                    if (uid == null) continue;
                    notificationClient.sendSystemNotification(
                            uid,
                            title,
                            body,
                            "/staff/internal-proposals",
                            Map.of("kind", kind, "proposalId", proposalId.toString())
                    );
                }
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo proposalId={} tới Staff: {}", proposalId, ex.getMessage());
            }
        });
    }

    private void notifyTargetOrCompanyHrs(
            Company company,
            InternalInternshipProposal proposal,
            String title,
            String body,
            String link,
            String kind) {
        if (notificationClient == null || proposal == null || proposal.getId() == null) return;
        UUID proposalId = proposal.getId();
        UUID targetHrId = proposal.getTargetHrId();
        UUID companyId = company != null ? company.getId() : null;
        runAfterCommitAsync(() -> {
            try {
                if (targetHrId != null) {
                    notificationClient.sendSystemNotification(
                            targetHrId,
                            title,
                            body,
                            link,
                            Map.of("kind", kind, "proposalId", proposalId.toString())
                    );
                    return;
                }
                if (companyId != null && authClient != null) {
                    List<AuthHrAccount> hrs = authClient.listHrAccounts(companyId);
                    if (hrs != null) {
                        for (AuthHrAccount hr : hrs) {
                            if (isActiveHr(hr)) {
                                notificationClient.sendSystemNotification(
                                        hr.id(),
                                        title,
                                        body,
                                        link,
                                        Map.of("kind", kind, "proposalId", proposalId.toString())
                                );
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo proposalId={} tới HR: {}", proposalId, ex.getMessage());
            }
        });
    }

    private void verifyJobDiscussionAccess(Job job, UserPrincipal principal) {
        String role = normalizeRole(principal);
        if ("STAFF".equals(role) || "ADMIN".equals(role)) return;
        if ("HR".equals(role) && principal.getCompanyId() != null && job.getCompanyId().equals(principal.getCompanyId())) {
            UUID ownerHrId = com.example.jobservice.job.JobOwnershipGuard.resolveOwnerHrId(job);
            if (ownerHrId == null && job.getProposalId() != null) {
                ownerHrId = resolveProposalOwnerHrId(job.getProposalId());
            }
            if (ownerHrId != null && !ownerHrId.equals(principal.getId())) {
                throw new ForbiddenException("JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp");
            }
            return;
        }
        if ("MENTOR".equals(role) && principal != null) {
            boolean assigned = (principal.getId() != null && principal.getId().equals(job.getAssignedMentorId()))
                    || (StringUtils.hasText(principal.getEmail()) && StringUtils.hasText(job.getAssignedMentorEmail())
                            && principal.getEmail().trim().equalsIgnoreCase(job.getAssignedMentorEmail().trim()));
            if (assigned) return;
        }
        throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng nội bộ");
    }

    private ProposalStatus parseOptionalStatus(String statusFilter) {
        if (!StringUtils.hasText(statusFilter) || "ALL".equalsIgnoreCase(statusFilter.trim())) {
            return null;
        }
        try {
            return ProposalStatus.valueOf(statusFilter.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Trạng thái đề xuất không hợp lệ: " + statusFilter);
        }
    }

    private String normalizeRole(UserPrincipal principal) {
        if (principal == null || principal.getRole() == null) return "";
        String r = principal.getRole().trim().toUpperCase(Locale.ROOT);
        return r.startsWith("ROLE_") ? r.substring(5) : r;
    }

    private boolean isActiveHr(AuthHrAccount hr) {
        if (hr == null || hr.id() == null) return false;
        if (hr.lockedAt() != null) return false;
        if (!StringUtils.hasText(hr.status())) return true;
        String st = hr.status().trim();
        return !"LOCKED".equalsIgnoreCase(st)
                && !"INACTIVE".equalsIgnoreCase(st)
                && !"DELETED".equalsIgnoreCase(st)
                && !"DISABLED".equalsIgnoreCase(st);
    }

    private void notifyCompanyHrs(Company company, InternalInternshipProposal proposal, int candidateCount) {
        if (notificationClient == null) return;
        try {
            List<AuthHrAccount> hrs = authClient.listHrAccounts(company.getId());
            if (hrs == null) return;
            for (AuthHrAccount hr : hrs) {
                if (isActiveHr(hr)) {
                    notificationClient.sendSystemNotification(
                            hr.id(),
                            "Đề xuất thực tập nội bộ mới từ Mentor",
                            "Mentor " + proposal.getMentorName() + " đã đề xuất mở JD nội bộ \"" + proposal.getTitle()
                                    + "\" (Đợt " + proposal.getIocBatchId() + ", " + candidateCount + " ứng viên).",
                            "/hr/internal-proposals",
                            Map.of("kind", "INTERNAL_PROPOSAL_CREATED", "proposalId", proposal.getId().toString())
                    );
                }
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo đề xuất mới tới HR công ty {}: {}", company.getId(), ex.getMessage());
        }
    }

    private void notifyCompanyHrsMessage(Company company, InternalInternshipProposal proposal) {
        try {
            String link = proposal.getCreatedJobId() != null
                    ? "/hr/jobs/" + proposal.getCreatedJobId()
                    : "/hr/internal-proposals";
            if (proposal.getTargetHrId() != null) {
                notificationClient.sendSystemNotification(
                        proposal.getTargetHrId(),
                        "Tin nhắn mới từ Mentor về đề xuất thực tập nội bộ",
                        "Mentor " + proposal.getMentorName() + " vừa gửi trao đổi trong đề xuất \"" + proposal.getTitle() + "\".",
                        link,
                        Map.of("kind", "INTERNAL_PROPOSAL_MESSAGE", "proposalId", proposal.getId().toString())
                );
                return;
            }
            List<AuthHrAccount> hrs = authClient.listHrAccounts(company.getId());
            if (hrs == null) return;
            for (AuthHrAccount hr : hrs) {
                if (isActiveHr(hr)) {
                    notificationClient.sendSystemNotification(
                            hr.id(),
                            "Tin nhắn mới từ Mentor về đề xuất thực tập nội bộ",
                            "Mentor " + proposal.getMentorName() + " vừa gửi trao đổi trong đề xuất \"" + proposal.getTitle() + "\".",
                            link,
                            Map.of("kind", "INTERNAL_PROPOSAL_MESSAGE", "proposalId", proposal.getId().toString())
                    );
                }
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo tin nhắn tới HR công ty {}: {}", company.getId(), ex.getMessage());
        }
    }

    private void notifyReviewersMentorMessage(Company company, InternalInternshipProposal proposal) {
        try {
            Set<UUID> recipients = new LinkedHashSet<>();
            if ("STAFF".equalsIgnoreCase(proposal.getCreatedByRole()) && proposal.getCreatedByUserId() != null) {
                recipients.add(proposal.getCreatedByUserId());
            } else {
                List<UUID> reviewerIds = authClient.listReviewerUserIds();
                if (reviewerIds != null) {
                    recipients.addAll(reviewerIds);
                }
            }
            if (recipients.isEmpty()) return;
            String link = proposal.getCreatedJobId() != null
                    ? "/staff/jobs/" + proposal.getCreatedJobId()
                    : "/staff/internal-proposals";
            String mentorLabel = StringUtils.hasText(proposal.getMentorName()) ? proposal.getMentorName() : "Mentor";
            String compName = company != null && StringUtils.hasText(company.getName()) ? " (" + company.getName() + ")" : "";
            for (UUID reviewerId : recipients) {
                if (reviewerId == null) continue;
                notificationClient.sendNotification(
                        reviewerId,
                        "STAFF",
                        "INTERNAL_PROPOSAL",
                        "Mentor gửi trao đổi về JD nội bộ",
                        "Mentor " + mentorLabel + compName + " vừa nhắn tin trong luồng JD nội bộ \"" + proposal.getTitle() + "\".",
                        link,
                        Map.of("kind", "INTERNAL_PROPOSAL_MENTOR_MESSAGE", "proposalId", proposal.getId().toString()),
                        null
                );
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo Mentor nhắn tin tới Staff (proposalId={}): {}", proposal.getId(), ex.getMessage());
        }
    }

    private void notifyCompanyHrsStaffMessage(Company company, InternalInternshipProposal proposal, String staffName) {
        try {
            String link = "STAFF".equalsIgnoreCase(proposal.getCreatedByRole())
                    ? "/hr/internal-proposals"
                    : (proposal.getCreatedJobId() != null ? "/hr/jobs/" + proposal.getCreatedJobId() : "/hr/internal-proposals");
            String senderLabel = StringUtils.hasText(staffName) ? staffName : "Cán bộ vận hành (Staff)";
            if (proposal.getTargetHrId() != null) {
                notificationClient.sendSystemNotification(
                        proposal.getTargetHrId(),
                        "Cán bộ vận hành (Staff) nhắn tin về JD nội bộ",
                        senderLabel + " vừa gửi trao đổi về JD nội bộ \"" + proposal.getTitle() + "\".",
                        link,
                        Map.of("kind", "INTERNAL_PROPOSAL_STAFF_MESSAGE", "proposalId", proposal.getId().toString())
                );
                return;
            }
            List<AuthHrAccount> hrs = authClient.listHrAccounts(company.getId());
            if (hrs == null) return;
            for (AuthHrAccount hr : hrs) {
                if (isActiveHr(hr)) {
                    notificationClient.sendSystemNotification(
                            hr.id(),
                            "Cán bộ vận hành (Staff) nhắn tin về JD nội bộ",
                            senderLabel + " vừa gửi trao đổi về JD nội bộ \"" + proposal.getTitle() + "\".",
                            link,
                            Map.of("kind", "INTERNAL_PROPOSAL_STAFF_MESSAGE", "proposalId", proposal.getId().toString())
                    );
                }
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo Staff nhắn tin tới HR công ty {}: {}", company.getId(), ex.getMessage());
        }
    }

    private void notifyReviewersHrMessage(Company company, InternalInternshipProposal proposal, String hrName) {
        try {
            List<UUID> reviewerIds = authClient.listReviewerUserIds();
            if (reviewerIds == null || reviewerIds.isEmpty()) return;
            String link = proposal.getCreatedJobId() != null
                    ? "/staff/jobs/" + proposal.getCreatedJobId()
                    : "/staff/jobs";
            String senderLabel = StringUtils.hasText(hrName) ? hrName : "HR";
            String compName = company != null && StringUtils.hasText(company.getName()) ? " (" + company.getName() + ")" : "";
            for (UUID reviewerId : reviewerIds) {
                if (reviewerId == null) continue;
                notificationClient.sendSystemNotification(
                        reviewerId,
                        "HR phản hồi trao đổi JD nội bộ",
                        senderLabel + compName + " vừa phản hồi trao đổi trên JD nội bộ \"" + proposal.getTitle() + "\".",
                        link,
                        Map.of("kind", "INTERNAL_PROPOSAL_HR_MESSAGE", "proposalId", proposal.getId().toString())
                );
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo HR phản hồi tới Staff (proposalId={}): {}", proposal.getId(), ex.getMessage());
        }
    }
}
