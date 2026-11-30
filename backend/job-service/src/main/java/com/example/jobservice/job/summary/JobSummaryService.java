package com.example.jobservice.job.summary;

import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class JobSummaryService {
    private final JobOwnershipGuard ownershipGuard;
    private final JobRepository jobs;
    private final com.example.jobservice.shortlist.domain.JobShortlistRepository shortlists;
    private final JobInvitationRepository invitations;

    public JobSummaryService(JobOwnershipGuard ownershipGuard, JobRepository jobs,
                             com.example.jobservice.shortlist.domain.JobShortlistRepository shortlists,
                             JobInvitationRepository invitations) {
        this.ownershipGuard = ownershipGuard;
        this.jobs = jobs;
        this.shortlists = shortlists;
        this.invitations = invitations;
    }

    public List<JobSummaryResponse> summaries(UserPrincipal principal) {
        ownershipGuard.ensureHrCompany(principal);
        List<JobSummaryResponse> result = new ArrayList<>();
        for (Job job : jobs.findAllByCompanyId(principal.getCompanyId(), org.springframework.data.domain.Pageable.unpaged()).getContent()) {
            result.add(new JobSummaryResponse(job.getId(), job.getTitle(), job.getStatus().name(),
                    shortlists.countByJobId(job.getId()), invitations.countByJobId(job.getId())));
        }
        return result;
    }
}

