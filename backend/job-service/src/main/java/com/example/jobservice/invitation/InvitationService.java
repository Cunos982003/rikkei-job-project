package com.example.jobservice.invitation;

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
import com.example.jobservice.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class InvitationService {
    private final JobOwnershipGuard ownershipGuard;
    private final JobRepository jobs;
    private final CompanyRepository companies;
    private final JobInvitationRepository invitations;
    private final PublicCandidateClient candidates;
    private final NotificationClient notifications;
    private final RecruitmentSyncClient recruitment;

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
        notifications.sendJobInvitation(userId, invitation.getId(), jobId, company.getName(), job.getTitle());
        return toResponse(invitation, job, company);
    }

    public List<InvitationResponse> listInvitations(UUID jobId, UserPrincipal principal) {
        Job job = ownershipGuard.approvedHrJob(jobId, principal);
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
        for (JobInvitation invitation : invitations.findByCandidateUserId(principal.getId())) {
            if (invitation.getStatus() == InvitationStatus.PENDING && appliedJobIds.contains(invitation.getJobId())) {
                invitation.setStatus(InvitationStatus.APPLIED);
                invitations.save(invitation);
            }
        }

        List<InvitationResponse> result = new ArrayList<>();
        for (JobInvitation invitation : invitations.findByCandidateUserId(principal.getId())) {
            Job job = jobs.findById(invitation.getJobId()).orElse(null);
            Company company = job != null ? companies.findById(job.getCompanyId()).orElse(null) : null;
            result.add(new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                    invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                    job != null ? job.getTitle() : null, company != null ? company.getName() : null));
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
        invitation.setStatus(InvitationStatus.DECLINED);
        invitation = invitations.save(invitation);
        Job job = jobs.findById(invitation.getJobId()).orElse(null);
        Company company = job != null ? companies.findById(job.getCompanyId()).orElse(null) : null;
        return new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                job != null ? job.getTitle() : null, company != null ? company.getName() : null);
    }

    private InvitationResponse toResponse(JobInvitation invitation, Job job, Company company) {
        return new InvitationResponse(invitation.getId(), invitation.getJobId(), invitation.getCandidateUserId(),
                invitation.getStatus(), invitation.getMessage(), invitation.getCreatedAt(), invitation.getUpdatedAt(),
                job.getTitle(), company != null ? company.getName() : null);
    }
}

