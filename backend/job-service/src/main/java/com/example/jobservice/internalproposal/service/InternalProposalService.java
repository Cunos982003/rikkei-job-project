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
import com.example.jobservice.job.domain.InternDisciplinaryRestriction;
import com.example.jobservice.job.domain.InternDisciplinaryRestrictionRepository;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.job.service.ComplaintExecutionService;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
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
    private JobService jobService;

    @Autowired(required = false)
    public void setJobRepository(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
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
        Company company = companyRepository.findById(request.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp tiếp nhận"));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new BadRequestException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất");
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

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setMentorId(mentor.getId());
        proposal.setMentorEmail(StringUtils.hasText(mentor.getEmail()) ? mentor.getEmail().trim() : mentor.getId().toString());
        proposal.setMentorName(StringUtils.hasText(mentor.getFullName()) ? mentor.getFullName().trim() : proposal.getMentorEmail());
        proposal.setCompanyId(company.getId());
        proposal.setTitle(request.title().trim());
        proposal.setPosition(request.position().trim());
        proposal.setIocBatchId(normalizedBatchId);
        proposal.setIocBatchName(resolvedBatchName);
        proposal.setGroupName(StringUtils.hasText(request.groupName()) ? request.groupName().trim() : null);
        proposal.setTopicName(StringUtils.hasText(request.topicName()) ? request.topicName().trim() : request.title().trim());
        proposal.setDurationWeeks(resolvedWeeks);
        proposal.setStartDate(resolvedStart);
        proposal.setEndDate(resolvedEnd);
        proposal.setMessage(StringUtils.hasText(request.message()) ? request.message().trim() : null);
        proposal.setStatus(ProposalStatus.PENDING);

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

        if (complaintExecutionService != null) {
            for (UUID uid : uniqueCandidateIds) {
                complaintExecutionService.validateCandidateEligibility(uid, normalizedBatchId, null, null);
            }
        }

        InternalInternshipProposal saved = proposalRepository.save(proposal);

        Map<UUID, CandidateLookupDto> profileById = iocSyncClient.getCandidatesBatch(uniqueCandidateIds);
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

        notifyCompanyHrs(company, saved, savedCandidates.size());

        return toResponse(saved, company.getName(), savedCandidates, savedMessages);
    }

    @Transactional(readOnly = true)
    public List<ProposalResponse> listMentorProposals(UserPrincipal mentor, String statusFilter) {
        return listMentorProposals(mentor, statusFilter, 0, 100).items();
    }

    @Transactional(readOnly = true)
    public PageResult<ProposalResponse> listMentorProposals(UserPrincipal mentor, String statusFilter, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        if (mentor == null || mentor.getId() == null) {
            return paginateProposals(List.of(), safePage, safeSize);
        }
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = parsedStatus != null
                ? proposalRepository.findByMentorIdAndStatusOrderByCreatedAtDesc(mentor.getId(), parsedStatus)
                : proposalRepository.findByMentorIdOrderByCreatedAtDesc(mentor.getId());
        return paginateProposals(list, safePage, safeSize);
    }

    @Transactional(readOnly = true)
    public List<ProposalResponse> listHrProposals(UserPrincipal hr, String statusFilter) {
        return listHrProposals(hr, statusFilter, 0, 100).items();
    }

    @Transactional(readOnly = true)
    public PageResult<ProposalResponse> listHrProposals(UserPrincipal hr, String statusFilter, int page, int size) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = parsedStatus != null
                ? proposalRepository.findByCompanyIdAndStatusOrderByCreatedAtDesc(hr.getCompanyId(), parsedStatus)
                : proposalRepository.findByCompanyIdOrderByCreatedAtDesc(hr.getCompanyId());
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

    @Transactional(readOnly = true)
    public List<ProposalResponse> listStaffProposals(String statusFilter) {
        return listStaffProposals(statusFilter, "ALL");
    }

    @Transactional(readOnly = true)
    public List<ProposalResponse> listStaffProposals(String statusFilter, String sourceFilter) {
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> list = parsedStatus != null
                ? proposalRepository.findByStatusOrderByCreatedAtDesc(parsedStatus)
                : proposalRepository.findAllByOrderByCreatedAtDesc();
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

    @Transactional(readOnly = true)
    public List<ProposalResponse> listMyDiscussions(UserPrincipal principal, String statusFilter) {
        String role = normalizeRole(principal);
        ProposalStatus parsedStatus = parseOptionalStatus(statusFilter);
        List<InternalInternshipProposal> raw;
        if ("STAFF".equals(role) || "ADMIN".equals(role)) {
            raw = parsedStatus != null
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
            raw = companyProposals.stream()
                    .filter(p -> p.getTargetHrId() == null || (currentHrId != null && currentHrId.equals(p.getTargetHrId())))
                    .toList();
        } else if ("MENTOR".equals(role)) {
            if (principal == null || principal.getId() == null) {
                raw = List.of();
            } else {
                raw = parsedStatus != null
                        ? proposalRepository.findByMentorIdAndStatusOrderByCreatedAtDesc(principal.getId(), parsedStatus)
                        : proposalRepository.findByMentorIdOrderByCreatedAtDesc(principal.getId());
            }
        } else {
            throw new ForbiddenException("Bạn không có quyền truy cập kênh trao đổi JD Nội bộ");
        }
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

    @Transactional(readOnly = true)
    public List<CompanyHrOptionDto> listCompanyHrAccounts(UUID companyId) {
        if (companyId == null) {
            throw new BadRequestException("Thiếu mã doanh nghiệp");
        }
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp"));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ConflictException("Doanh nghiệp đang bị khóa");
        }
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

    public ProposalResponse createStaffPrivateJdProposal(UserPrincipal staff, CreateStaffPrivateJdProposalRequest request) {
        if (jobService == null || jobRepository == null) {
            throw new BadRequestException("Dịch vụ tạo JD chưa sẵn sàng");
        }
        Company company = companyRepository.findById(request.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy doanh nghiệp tiếp nhận"));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ConflictException("Doanh nghiệp đang bị khóa, không thể gửi đề xuất JD nội bộ");
        }

        List<AuthHrAccount> companyHrs = authClient.listHrAccounts(company.getId());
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

        Job draftJob = jobService.createStaffProposedPrivateJob(staff, request);

        String staffDisplayName = staff != null && StringUtils.hasText(staff.getFullName())
                ? staff.getFullName().trim()
                : (staff != null && StringUtils.hasText(staff.getEmail()) ? staff.getEmail().trim() : "Cán bộ vận hành");

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setCreatedByRole("STAFF");
        proposal.setCreatedByUserId(staff != null ? staff.getId() : null);
        proposal.setCreatedByName(staffDisplayName);
        proposal.setCompanyId(company.getId());
        proposal.setTargetHrId(targetHr.id());
        proposal.setTargetHrEmail(targetHr.email());
        proposal.setTargetHrName(StringUtils.hasText(targetHr.fullName()) ? targetHr.fullName() : targetHr.email());
        proposal.setMentorId(draftJob.getAssignedMentorId());
        proposal.setMentorEmail(StringUtils.hasText(draftJob.getAssignedMentorEmail())
                ? draftJob.getAssignedMentorEmail()
                : draftJob.getAssignedMentorId().toString());
        proposal.setMentorName(StringUtils.hasText(draftJob.getAssignedMentorName())
                ? draftJob.getAssignedMentorName()
                : proposal.getMentorEmail());
        proposal.setTitle(draftJob.getTitle());
        proposal.setPosition(draftJob.getPosition());
        proposal.setIocBatchId(draftJob.getIocBatchId());
        proposal.setIocBatchName(draftJob.getIocBatchName());
        proposal.setTopicName(draftJob.getTitle());
        proposal.setDurationWeeks(draftJob.getDurationWeeks());
        proposal.setCreatedJobId(draftJob.getId());
        proposal.setStatus(ProposalStatus.PENDING);
        String msgText = StringUtils.hasText(request.message())
                ? request.message().trim()
                : "Cán bộ vận hành (Staff) đã soạn đề xuất JD Nội bộ gửi HR xem xét, bổ sung (nếu cần) và xác nhận tiếp nhận.";
        proposal.setMessage(msgText);

        InternalInternshipProposal saved = proposalRepository.save(proposal);
        draftJob.setProposalId(saved.getId());
        jobRepository.save(draftJob);

        List<JobEnrolledCandidate> enrolledRows = enrolledCandidateRepository != null
                ? enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(draftJob.getId())
                : List.of();
        for (JobEnrolledCandidate ec : enrolledRows) {
            InternalInternshipProposalCandidate pc = new InternalInternshipProposalCandidate();
            pc.setProposalId(saved.getId());
            pc.setUserId(ec.getUserId());
            pc.setCandidateEmail(ec.getCandidateEmail());
            pc.setCandidateName(ec.getCandidateName());
            candidateRepository.save(pc);
        }

        InternalInternshipProposalMessage initMsg = new InternalInternshipProposalMessage();
        initMsg.setProposalId(saved.getId());
        initMsg.setSenderId(staff != null && staff.getId() != null ? staff.getId() : company.getId());
        initMsg.setSenderRole("STAFF");
        initMsg.setSenderName(staffDisplayName);
        initMsg.setContent(msgText);
        messageRepository.save(initMsg);

        if (notificationClient != null) {
            try {
                notificationClient.sendSystemNotification(
                        targetHr.id(),
                        "Staff đề xuất JD Nội bộ mới dành cho bạn",
                        staffDisplayName + " đã gửi đề xuất JD Nội bộ \"" + saved.getTitle()
                                + "\" (Đợt " + saved.getIocBatchId() + ", " + enrolledRows.size()
                                + " ứng viên) tới bạn. Vui lòng xem xét và xác nhận tiếp nhận.",
                        "/hr/internal-proposals",
                        Map.of("kind", "STAFF_PRIVATE_JD_PROPOSED", "proposalId", saved.getId().toString(), "jobId", draftJob.getId().toString())
                );
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo đề xuất JD Staff tới HR {}: {}", targetHr.id(), ex.getMessage());
            }
        }

        return getProposalDetail(saved.getId(), staff);
    }

    public ProposalResponse acceptStaffProposal(UUID proposalId, UserPrincipal hr) {
        if (hr == null || hr.getCompanyId() == null) {
            throw new BadRequestException("Tài khoản HR chưa được liên kết với doanh nghiệp");
        }
        if (jobService == null) {
            throw new BadRequestException("Dịch vụ kích hoạt JD chưa sẵn sàng");
        }
        InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
        if (!proposal.getCompanyId().equals(hr.getCompanyId())) {
            throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
        }
        if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(hr.getId())) {
            throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
        }
        if (!"STAFF".equalsIgnoreCase(proposal.getCreatedByRole()) || proposal.getCreatedJobId() == null) {
            throw new BadRequestException("Đề xuất này không phải đề xuất JD Nội bộ do Staff khởi tạo");
        }
        if (proposal.getStatus() != ProposalStatus.PENDING && proposal.getStatus() != ProposalStatus.IN_DISCUSSION) {
            throw new ConflictException("Đề xuất đã được xử lý trước đó");
        }
        if (proposal.isHrModified()) {
            throw new ConflictException(
                    "JD Nội bộ đã được HR chỉnh sửa so với bản đề xuất ban đầu của Staff. Vui lòng gửi lại Staff phê duyệt trước khi kích hoạt.");
        }
        if (jobRepository != null) {
            Job linkedJob = jobRepository.findById(proposal.getCreatedJobId()).orElse(null);
            if (linkedJob != null && linkedJob.getStatus() != JobStatus.DRAFT) {
                throw new ConflictException(
                        "JD Nội bộ không còn ở trạng thái chờ HR duyệt trực tiếp (trạng thái hiện tại: "
                                + linkedJob.getStatus() + ").");
            }
        }

        Company company = companyRepository.findById(proposal.getCompanyId()).orElse(null);
        jobService.activateStaffProposedPrivateJob(proposal.getCreatedJobId(), hr);
        notifyStaffProposalAccepted(proposal.getId(), company != null ? company.getName() : "Doanh nghiệp", hr);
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
                String link = submittedJob != null && submittedJob.getId() != null
                        ? "/staff/jobs/" + submittedJob.getId()
                        : "/staff/internal-proposals";
                try {
                    notificationClient.sendSystemNotification(
                            proposal.getCreatedByUserId(),
                            "HR đã chỉnh sửa JD Nội bộ và gửi lại bạn phê duyệt",
                            hrName + " (" + (StringUtils.hasText(companyName) ? companyName : "Doanh nghiệp")
                                    + ") đã điều chỉnh nội dung JD \"" + proposal.getTitle()
                                    + "\" và gửi lại Cán bộ vận hành duyệt trước khi kích hoạt IOC.",
                            link,
                            Map.of(
                                    "kind", "STAFF_PRIVATE_JD_MODIFIED_PENDING_APPROVAL",
                                    "proposalId", proposal.getId().toString(),
                                    "jobId", submittedJob != null && submittedJob.getId() != null ? submittedJob.getId().toString() : ""
                            )
                    );
                } catch (Exception ex) {
                    log.warn("Không gửi được thông báo HR sửa JD tới Staff {}: {}", proposal.getCreatedByUserId(), ex.getMessage());
                }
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
            if ("STAFF".equalsIgnoreCase(proposal.getCreatedByRole())
                    && proposal.getTargetHrId() != null
                    && !proposal.getTargetHrId().equals(hr.getId())) {
                throw new ForbiddenException(
                        "Đề xuất JD Nội bộ này được Cán bộ vận hành gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
            }
        });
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

    @Transactional(readOnly = true)
    public ProposalResponse getProposalDetail(UUID proposalId, UserPrincipal principal) {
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
        List<ProposalParticipantDto> participants = resolveParticipantsByProposal(
                List.of(proposal),
                Map.of(proposal.getId(), messages)).getOrDefault(proposal.getId(), List.of());
        return toResponse(proposal, companyName, candidates, messages, linkedJob, liveEnrolled, participants);
    }

    public ProposalResponse getOrCreateProposalByJobId(UUID jobId, UserPrincipal principal) {
        if (jobRepository == null) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng nội bộ");
        }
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
        List<ProposalParticipantDto> participants = resolveParticipantsByProposal(
                List.of(proposal),
                Map.of(proposal.getId(), messages)).getOrDefault(proposal.getId(), List.of());
        return toResponse(proposal, companyName, candidates, messages, job, liveEnrolled, participants);
    }

    public ProposalResponse postMessageByJobId(UUID jobId, UserPrincipal principal, ProposalMessageRequest request) {
        ProposalResponse proposal = getOrCreateProposalByJobId(jobId, principal);
        return postMessage(proposal.id(), principal, request);
    }

    public ProposalResponse postMessage(UUID proposalId, UserPrincipal principal, ProposalMessageRequest request) {
        InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
        String role = normalizeRole(principal);
        if ("MENTOR".equals(role)) {
            if (!proposal.getMentorId().equals(principal.getId())) {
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

        String senderName = StringUtils.hasText(principal.getFullName()) ? principal.getFullName() : principal.getEmail();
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
                if (proposal.getCreatedJobId() != null) {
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
        InternalInternshipProposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ"));
        if (!proposal.getCompanyId().equals(hr.getCompanyId())) {
            throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
        }
        if (proposal.getTargetHrId() != null && !proposal.getTargetHrId().equals(hr.getId())) {
            throw new ForbiddenException("Đề xuất này được gửi đích danh cho tài khoản HR khác trong doanh nghiệp");
        }
        if (proposal.getStatus() == ProposalStatus.ACCEPTED) {
            throw new ConflictException("Đề xuất đã được chấp nhận tạo JD, không thể từ chối");
        }

        proposal.setStatus(ProposalStatus.REJECTED);
        proposal.setHrNote(request.reason().trim());
        proposal.setReviewedBy(hr.getId());
        proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
        proposalRepository.save(proposal);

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
        } else if (notificationClient != null) {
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
        proposal.setStatus(ProposalStatus.ACCEPTED);
        proposal.setCreatedJobId(createdJobId);
        proposal.setReviewedBy(hrUserId);
        proposal.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
        if (DIRECT_PENDING_MESSAGE.equals(proposal.getMessage())) {
            proposal.setMessage(DIRECT_APPROVED_MESSAGE);
        }
        proposalRepository.save(proposal);
    }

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

    @Transactional(readOnly = true)
    public List<MentorLookupDto> listMentors(String query) {
        return authClient.listMentors(query).stream()
                .map(m -> new MentorLookupDto(m.id(), m.email(), m.fullName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CandidateLookupDto> searchCandidates(String keyword) {
        List<CandidateLookupDto> raw = iocSyncClient.searchCandidates(keyword);
        Map<String, CandidateLookupDto> deduped = new LinkedHashMap<>();
        for (CandidateLookupDto c : raw) {
            if (c == null || c.userId() == null) continue;
            String key = StringUtils.hasText(c.email())
                    ? "email:" + c.email().trim().toLowerCase(Locale.ROOT)
                    : "id:" + c.userId();
            deduped.putIfAbsent(key, c);
        }
        return new ArrayList<>(deduped.values());
    }

    @Transactional(readOnly = true)
    public List<CandidateEligibilityDto> listCandidatesWithEligibility(String batchId, UUID excludeJobId, String keyword) {
        List<CandidateLookupDto> candidates = searchCandidates(keyword);
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = candidates.stream().map(CandidateLookupDto::userId).toList();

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
            result.add(new CandidateEligibilityDto(
                    c.userId(),
                    c.fullName(),
                    c.email(),
                    c.classCode(),
                    reason == null,
                    alreadyActive,
                    batchSuspended,
                    globalRevoked,
                    reason,
                    hasActiveInternship,
                    activeLabel
            ));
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

    @Transactional(readOnly = true)
    public List<IocBatchOptionDto> listIocBatches() {
        return iocSyncClient.fetchIocBatches();
    }

    private List<ProposalResponse> mapProposalList(List<InternalInternshipProposal> list) {
        if (list.isEmpty()) return List.of();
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
        Map<UUID, List<ProposalParticipantDto>> participantsByProposal = resolveParticipantsByProposal(list, messagesByProposal);

        return list.stream()
                .map(p -> toResponse(
                        p,
                        companyNames.getOrDefault(p.getCompanyId(), "Doanh nghiệp"),
                        candidatesByProposal.getOrDefault(p.getId(), List.of()),
                        messagesByProposal.getOrDefault(p.getId(), List.of()),
                        p.getCreatedJobId() != null ? jobsById.get(p.getCreatedJobId()) : null,
                        p.getCreatedJobId() != null ? liveEnrolledByJob.getOrDefault(p.getCreatedJobId(), List.of()) : List.of(),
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
                linkedJob != null ? linkedJob.getSalaryMin() : null,
                linkedJob != null ? linkedJob.getSalaryMax() : null,
                participants != null ? participants : List.of()
        );
    }

    private void verifyProposalReadAccess(InternalInternshipProposal proposal, UserPrincipal principal) {
        String role = normalizeRole(principal);
        if ("STAFF".equals(role) || "ADMIN".equals(role)) return;
        if ("MENTOR".equals(role) && proposal.getMentorId().equals(principal.getId())) return;
        if ("HR".equals(role) && principal.getCompanyId() != null && proposal.getCompanyId().equals(principal.getCompanyId())) {
            if (proposal.getTargetHrId() == null || proposal.getTargetHrId().equals(principal.getId())) {
                return;
            }
        }
        throw new ResourceNotFoundException("Không tìm thấy đề xuất thực tập nội bộ");
    }

    private void verifyJobDiscussionAccess(Job job, UserPrincipal principal) {
        String role = normalizeRole(principal);
        if ("STAFF".equals(role) || "ADMIN".equals(role)) return;
        if ("HR".equals(role) && principal.getCompanyId() != null && job.getCompanyId().equals(principal.getCompanyId())) return;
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
