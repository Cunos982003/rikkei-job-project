package com.example.jobservice.candidatesearch;

import com.example.jobservice.candidatesearch.client.PublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.CandidateSearchItem;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.invitation.domain.InvitationStatus;
import com.example.jobservice.invitation.domain.JobInvitation;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.match.service.MatchCalculator;
import com.example.jobservice.security.UserPrincipal;
import com.example.jobservice.shortlist.domain.JobShortlistRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class CandidateSearchService {
    private final JobOwnershipGuard ownershipGuard;
    private final JobSkillRepository jobSkills;
    private final PublicCandidateClient candidates;
    private final JobShortlistRepository shortlists;
    private final JobInvitationRepository invitations;

    public CandidateSearchService(JobOwnershipGuard ownershipGuard, JobSkillRepository jobSkills,
                                  PublicCandidateClient candidates, JobShortlistRepository shortlists,
                                  JobInvitationRepository invitations) {
        this.ownershipGuard = ownershipGuard;
        this.jobSkills = jobSkills;
        this.candidates = candidates;
        this.shortlists = shortlists;
        this.invitations = invitations;
    }

    public PageResult<CandidateSearchItem> search(UUID jobId, UserPrincipal principal, BigDecimal minScore,
                                                   List<String> skillCodes, int page, int size) {
        ownershipGuard.approvedHrJob(jobId, principal);
        List<PublicCandidate> publicCandidates = candidates.search(skillCodes, 0, 500);
        List<CandidateSearchItem> items = new ArrayList<>();
        List<JobSkill> skills = jobSkills.findByJobId(jobId);
        for (PublicCandidate candidate : publicCandidates) {
            MatchCalculator.MatchResult match = MatchCalculator.computeMatch(skills, candidate.skills());
            if (minScore != null && match.score().compareTo(minScore) < 0) continue;
            InvitationStatus invitationStatus = invitations.findByJobIdAndCandidateUserId(jobId, candidate.userId())
                    .map(JobInvitation::getStatus).orElse(null);
            items.add(new CandidateSearchItem(candidate.userId(), candidate.fullName(), candidate.avatarUrl(),
                    candidate.title(), candidate.program(), match.score(), match.belowMinimum(), match.met(),
                    match.missing(), shortlists.existsByJobIdAndUserId(jobId, candidate.userId()), invitationStatus));
        }
        items.sort(Comparator.comparing(CandidateSearchItem::score).reversed());
        int safePage = Math.max(page, 0);
        int safeSize = Math.max(size, 1);
        int from = Math.min(safePage * safeSize, items.size());
        int to = Math.min(from + safeSize, items.size());
        return PageResult.of(new ArrayList<>(items.subList(from, to)), safePage, safeSize, items.size());
    }
}

