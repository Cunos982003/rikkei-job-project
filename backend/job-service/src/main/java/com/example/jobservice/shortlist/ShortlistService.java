package com.example.jobservice.shortlist;

import com.example.jobservice.candidatesearch.client.PublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.match.service.MatchCalculator;
import com.example.jobservice.security.UserPrincipal;
import com.example.jobservice.shortlist.domain.JobShortlist;
import com.example.jobservice.shortlist.domain.JobShortlistRepository;
import com.example.jobservice.shortlist.dto.ShortlistItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class ShortlistService {
    private final JobOwnershipGuard ownershipGuard;
    private final JobShortlistRepository shortlists;
    private final PublicCandidateClient candidates;
    private final JobSkillRepository jobSkills;

    public ShortlistService(JobOwnershipGuard ownershipGuard, JobShortlistRepository shortlists,
                            PublicCandidateClient candidates, JobSkillRepository jobSkills) {
        this.ownershipGuard = ownershipGuard;
        this.shortlists = shortlists;
        this.candidates = candidates;
        this.jobSkills = jobSkills;
    }

    @Transactional
    public void shortlist(UUID jobId, UUID userId, UserPrincipal principal) {
        ownershipGuard.approvedHrJob(jobId, principal);
        if (!shortlists.existsByJobIdAndUserId(jobId, userId)) {
            shortlists.save(new JobShortlist(jobId, userId));
        }
    }

    @Transactional
    public void unshortlist(UUID jobId, UUID userId, UserPrincipal principal) {
        ownershipGuard.approvedHrJob(jobId, principal);
        shortlists.deleteByJobIdAndUserId(jobId, userId);
    }

    public List<ShortlistItem> listShortlist(UUID jobId, UserPrincipal principal) {
        ownershipGuard.approvedHrJob(jobId, principal);
        List<JobSkill> skills = jobSkills.findByJobId(jobId);
        List<JobShortlist> jobShortlists = shortlists.findByJobId(jobId);
        if (jobShortlists.isEmpty()) {
            return List.of();
        }

        List<UUID> userIds = jobShortlists.stream().map(JobShortlist::getUserId).toList();
        List<PublicCandidate> fetched = candidates.getByUserIds(userIds);
        if (fetched == null) {
            fetched = candidates.search(null, 0, 1500);
        }
        java.util.Map<UUID, PublicCandidate> byUserId = fetched.stream()
                .collect(java.util.stream.Collectors.toMap(PublicCandidate::userId, item -> item, (a, b) -> a));

        List<ShortlistItem> result = new ArrayList<>(jobShortlists.size());
        for (JobShortlist shortlist : jobShortlists) {
            PublicCandidate candidate = byUserId.get(shortlist.getUserId());
            if (candidate == null) continue;
            BigDecimal score = MatchCalculator.computeMatch(skills, candidate.skills()).score();
            result.add(new ShortlistItem(candidate.userId(), candidate.fullName(), candidate.avatarUrl(),
                    candidate.title(), candidate.program(), score));
        }
        result.sort(Comparator.comparing(ShortlistItem::score).reversed());
        return result;
    }
}

