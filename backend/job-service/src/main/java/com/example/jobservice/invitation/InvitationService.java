package com.example.jobservice.invitation;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.candidatesearch.client.PublicCandidateClient;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.invitation.client.RecruitmentSyncClient;
import com.example.jobservice.invitation.domain.InvitationStatus;
import com.example.jobservice.invitation.domain.JobInvitation;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.invitation.dto.InvitationRequest;
import com.example.jobservice.invitation.dto.InvitationResponse;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class InvitationService {
    private static final Logger log = LoggerFactory.getLogger(InvitationService.class);

    private final JobOwnershipGuard ownershipGuard;
    private final JobRepository jobs;
    private final CompanyRepository companies;
    private final JobInvitationRepository invitations;
    private final PublicCandidateClient candidates;
    private final NotificationClient notifications;
    private final RecruitmentSyncClient recruitment;
    private AuthClient authClient;

    @Autowired(required = false)
    public void setAuthClient(AuthClient authClient) {
        this.authClient = authClient;
    }

    public InvitationService(JobOwnershipGuard ownershipGuard, JobRepository jobs, CompanyRepository companies,
                             JobInvitationRepository invitations, PublicCandidateClient candidates,
                             NotificationClient notifications, RecruitmentSyncClient recruitment) {
        this.ownershipGuard = ownershipGuard;
        this.jobs = jobs;
        this.companies = companies;
        this.invitations = invitations;
        this.candidates = candidates;
        this.notifications = notifications;
        this.recruitment = recruitment;
    }

    @Transactional
    public InvitationResponse invite(UUID jobId, UUID userId, InvitationRequest request, UserPrincipal principal) {
        Job job = ownershipGuard.approvedHrJob(jobId, principal);
        if (job.getVisibility() == com.example.jobservice.job.domain.JobVisibility.PRIVATE) {
            throw new com.example.jobservice.common.exception.BadRequestException(
                    "Không thể gửi lời mời ứng tuyển công khai cho JD nội bộ (Private)");
        }
        if (job.getDeadline() != null && job.getDeadline().isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")))) {
            throw new ConflictException("Tin tuyển dụng đã quá hạn nộp hồ sơ, không thể gửi lời mời");
        }
        if (invitations.existsByJobIdAndCandidateUserId(jobId, userId)) {
            throw new ConflictException("Ứng viên đã được mời ứng tuyển cho vị trí này");
        }
        List<com.example.jobservice.candidatesearch.dto.PublicCandidate> singleCheck = candidates.getByUserIds(List.of(userId));
        boolean publicExists = singleCheck != null
                ? !singleCheck.isEmpty()
                : candidates.search(null, 0, 1500).stream().anyMatch(candidate -> candidate.userId().equals(userId));
        if (!publicExists) {
            throw new ResourceNotFoundException("Không tìm thấy ứng viên PUBLIC hoặc ứng viên không tồn tại");
        }
        Company company = companies.findById(job.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy công ty"));
        JobInvitation invitation = invitations.save(new JobInvitation(jobId, job.getCompanyId(), userId,
                request != null ? request.message() : null));
        UUID invId = invitation.getId();
        String compName = company.getName();
        String jobTitle = job.getTitle();
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            notifications.sendJobInvitation(userId, invId, jobId, compName, jobTitle);
                        }
                    });
        } else {
            notifications.sendJobInvitation(userId, invId, jobId, compName, jobTitle);
        }
        return toResponse(invitation, job, company);
    }

    public List<InvitationResponse> listInvitations(UUID jobId, UserPrincipal principal) {
        Job job = ownershipGuard.hrJob(jobId, principal);
        Company company = companies.findById(job.getCompanyId()).orElse(null);
        List<InvitationResponse> result = new ArrayList<>();
        for (JobInvitation invitation : invitations.findByJobId(jobId)) {
            result.add(toResponse(invitation, job, company));
        }
        result.sort(Comparator.comparing(InvitationResponse::createdAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    public List<InvitationResponse> myInvitations(UserPrincipal principal) {
        String authorization = null;
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            authorization = request.getHeader("Authorization");
        }
        Set<UUID> appliedJobIds = recruitment.appliedJobIds(authorization);
        List<JobInvitation> candidateInvitations = invitations.findByCandidateUserId(principal.getId());
        if (candidateInvitations.isEmpty()) {
            return List.of();
        }
        List<JobInvitation> updatedToApplied = new ArrayList<>();
        Set<UUID> jobIds = new java.util.HashSet<>();
        for (JobInvitation invitation : candidateInvitations) {
            if (invitation.getStatus() == InvitationStatus.PENDING && appliedJobIds.contains(invitation.getJobId())) {
                invitation.setStatus(InvitationStatus.APPLIED);
                updatedToApplied.add(invitation);
            }
            if (invitation.getJobId() != null) {
                jobIds.add(invitation.getJobId());
            }
        }
        if (!updatedToApplied.isEmpty()) {
            invitations.saveAll(updatedToApplied);
        }

        Map<UUID, Job> jobsById = jobIds.isEmpty()
                ? Map.of()
                : jobs.findAllById(jobIds).stream()
                        .collect(java.util.stream.Collectors.toMap(Job::getId, j -> j, (a, b) -> a));
        Set<UUID> companyIds = jobsById.values().stream()
                .map(Job::getCompanyId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        Map<UUID, Company> companiesById = companyIds.isEmpty()
                ? Map.of()
                : companies.findAllById(companyIds).stream()
                        .collect(java.util.stream.Collectors.toMap(Company::getId, c -> c, (a, b) -> a));

        List<InvitationResponse> result = new ArrayList<>(candidateInvitations.size());
        for (JobInvitation invitation : candidateInvitations) {
            Job job = jobsById.get(invitation.getJobId());
            Company company = job != null ? companiesById.get(job.getCompanyId()) : null;
            result.add(new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                    invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                    job != null ? job.getTitle() : null, company != null ? company.getName() : null,
                    job != null && job.getStatus() != null ? job.getStatus().name() : null));
        }
        result.sort(Comparator.comparing(InvitationResponse::createdAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    @Transactional
    public InvitationResponse decline(UUID invitationId, UserPrincipal principal) {
        JobInvitation invitation = invitations.findByIdAndCandidateUserId(invitationId, principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lời mời"));
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ConflictException("Lời mời không còn ở trạng thái PENDING");
        }
        Job job = jobs.findById(invitation.getJobId()).orElse(null);
        if (job != null && job.getStatus() == JobStatus.CLOSED) {
            throw new ConflictException("Tin tuyển dụng đã đóng, chỉ được phép xem thông tin");
        }
        String authorization = null;
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            authorization = attrs.getRequest().getHeader("Authorization");
        }
        if (recruitment != null && StringUtils.hasText(authorization)
                && recruitment.appliedJobIds(authorization).contains(invitation.getJobId())) {
            invitation.setStatus(InvitationStatus.APPLIED);
            invitations.save(invitation);
            throw new ConflictException("Bạn đã ứng tuyển vào vị trí này nên không thể từ chối lời mời");
        }
        invitation.setStatus(InvitationStatus.DECLINED);
        invitation = invitations.save(invitation);
        Company company = job != null ? companies.findById(job.getCompanyId()).orElse(null) : null;
        notifyCompanyHrsInvitationDeclined(invitation, job, principal);
        return new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                job != null ? job.getTitle() : null, company != null ? company.getName() : null,
                job != null && job.getStatus() != null ? job.getStatus().name() : null);
    }

    private void notifyCompanyHrsInvitationDeclined(JobInvitation invitation, Job job, UserPrincipal candidate) {
        if (notifications == null || authClient == null || job == null || job.getCompanyId() == null) {
            return;
        }
        try {
            List<AuthHrAccount> hrs = authClient.listHrAccounts(job.getCompanyId());
            if (hrs == null || hrs.isEmpty()) return;
            String candidateName = candidate != null && StringUtils.hasText(candidate.getFullName())
                    ? candidate.getFullName().trim()
                    : (candidate != null && StringUtils.hasText(candidate.getEmail()) ? candidate.getEmail().trim() : "Ứng viên");
            String jobTitle = StringUtils.hasText(job.getTitle()) ? job.getTitle() : "vị trí tuyển dụng";
            String actionUrl = "/hr/jobs/" + job.getId() + "/candidates";
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("kind", "JOB_INVITATION_DECLINED");
            meta.put("invitationId", invitation.getId().toString());
            meta.put("jobId", job.getId().toString());
            meta.put("candidateUserId", invitation.getCandidateUserId().toString());
            for (AuthHrAccount hr : hrs) {
                if (hr == null || hr.id() == null) continue;
                boolean locked = hr.lockedAt() != null
                        || (StringUtils.hasText(hr.status()) && ("LOCKED".equalsIgnoreCase(hr.status())
                                || "INACTIVE".equalsIgnoreCase(hr.status())
                                || "DELETED".equalsIgnoreCase(hr.status())
                                || "DISABLED".equalsIgnoreCase(hr.status())));
                if (locked) continue;
                notifications.sendNotification(
                        hr.id(),
                        "HR",
                        "JOB_INVITATION",
                        "Ứng viên đã từ chối lời mời ứng tuyển",
                        candidateName + " đã từ chối lời mời ứng tuyển vị trí \"" + jobTitle + "\".",
                        actionUrl,
                        meta,
                        "job-invitation-declined:" + invitation.getId() + ":" + hr.id()
                );
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo ứng viên từ chối lời mời (invitationId={}): {}", invitation.getId(), ex.getMessage());
        }
    }

    private InvitationResponse toResponse(JobInvitation invitation, Job job, Company company) {
        return new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                job.getTitle(), company != null ? company.getName() : null,
                job.getStatus() != null ? job.getStatus().name() : null);
    }
}

