package com.example.jobservice.job.summary;

import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        List<Job> companyJobs = jobs.findAllByCompanyId(
                principal.getCompanyId(), org.springframework.data.domain.Pageable.unpaged()).getContent();
        if (companyJobs.isEmpty()) {
            return List.of();
        }
        List<Job> accessibleJobs = companyJobs.stream()
                .filter(job -> ownershipGuard.isAccessibleToHr(job, principal.getId()))
                .toList();
        if (accessibleJobs.isEmpty()) {
            return List.of();
        }
        List<UUID> jobIds = accessibleJobs.stream().map(Job::getId).toList();
        Map<UUID, Long> shortlistCounts = toCountMap(shortlists.countByJobIdIn(jobIds));
        Map<UUID, Long> invitationCounts = toCountMap(invitations.countByJobIdIn(jobIds));

        List<JobSummaryResponse> result = new ArrayList<>(accessibleJobs.size());
        for (Job job : accessibleJobs) {
            result.add(new JobSummaryResponse(
                    job.getId(),
                    job.getTitle(),
                    job.getStatus().name(),
                    shortlistCounts.getOrDefault(job.getId(), 0L),
                    invitationCounts.getOrDefault(job.getId(), 0L)));
        }
        return result;
    }

    private static Map<UUID, Long> toCountMap(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Long> counts = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number count) {
                counts.put(id, count.longValue());
            }
        }
        return counts;
    }
}
