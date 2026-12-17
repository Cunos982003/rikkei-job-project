package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class CandidateInternshipEligibilityService {

    private static final Logger log = LoggerFactory.getLogger(CandidateInternshipEligibilityService.class);

    public record ActiveInternshipInfo(
            UUID userId,
            boolean hasActiveInternship,
            String source,
            UUID jobId,
            String jobTitle,
            UUID applicationId,
            String batchId,
            String status
    ) {
        public static ActiveInternshipInfo none(UUID userId) {
            return new ActiveInternshipInfo(userId, false, null, null, null, null, null, null);
        }
    }

    private final InternshipPlacementRepository placementRepository;
    private final RecruitmentRepository recruitmentRepository;
    private JobServiceClient jobServiceClient;

    public CandidateInternshipEligibilityService(
            InternshipPlacementRepository placementRepository,
            RecruitmentRepository recruitmentRepository) {
        this.placementRepository = placementRepository;
        this.recruitmentRepository = recruitmentRepository;
    }

    @Autowired(required = false)
    public void setJobServiceClient(JobServiceClient jobServiceClient) {
        this.jobServiceClient = jobServiceClient;
    }

    @Transactional(readOnly = true)
    public Optional<ActiveInternshipInfo> getActiveInternship(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }

        Optional<InternshipPlacement> placed = placementRepository
                .findFirstByUserIdAndStatusOrderByPlacedAtDesc(userId, InternshipPlacement.Status.PLACED);
        if (placed.isPresent()) {
            InternshipPlacement p = placed.get();
            JobDetails details = fetchJobSafely(p.getJobId(), userId, new HashMap<>());
            return Optional.of(new ActiveInternshipInfo(
                    userId,
                    true,
                    "PLACEMENT",
                    p.getJobId(),
                    details != null ? details.title() : null,
                    p.getApplicationId(),
                    p.getBatchId(),
                    p.getStatus().name()));
        }

        List<Recruitment> hired = recruitmentRepository.findForUserAndStatus(userId, RecruitmentStatus.HIRED);
        if (hired.isEmpty()) {
            return Optional.empty();
        }

        List<InternshipPlacement> allPlacements = placementRepository.findByUserIdOrderByPlacedAtDesc(userId);
        Map<UUID, JobDetails> jobCache = new HashMap<>();
        for (Recruitment r : hired) {
            if (isClosedByPlacement(r, allPlacements)) {
                continue;
            }
            JobDetails details = fetchJobSafely(r.getJob_id(), userId, jobCache);
            if (details != null && "INTERNSHIP".equalsIgnoreCase(details.type())) {
                return Optional.of(new ActiveInternshipInfo(
                        userId,
                        true,
                        "HIRED_RECRUITMENT",
                        r.getJob_id(),
                        details.title(),
                        r.getId(),
                        r.getIocBatchId(),
                        RecruitmentStatus.HIRED.name()));
            }
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<ActiveInternshipInfo> findActiveInternships(Collection<UUID> rawUserIds) {
        if (rawUserIds == null || rawUserIds.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = rawUserIds.stream().filter(Objects::nonNull).distinct().toList();
        if (userIds.isEmpty()) {
            return List.of();
        }

        Map<UUID, ActiveInternshipInfo> activeByUser = new LinkedHashMap<>();
        Map<UUID, JobDetails> jobCache = new HashMap<>();

        List<InternshipPlacement> placedList = placementRepository.findByUserIdInAndStatus(
                userIds, InternshipPlacement.Status.PLACED);
        for (InternshipPlacement p : placedList) {
            if (!activeByUser.containsKey(p.getUserId())) {
                JobDetails details = fetchJobSafely(p.getJobId(), p.getUserId(), jobCache);
                activeByUser.put(p.getUserId(), new ActiveInternshipInfo(
                        p.getUserId(),
                        true,
                        "PLACEMENT",
                        p.getJobId(),
                        details != null ? details.title() : null,
                        p.getApplicationId(),
                        p.getBatchId(),
                        p.getStatus().name()));
            }
        }

        List<UUID> remaining = userIds.stream()
                .filter(id -> !activeByUser.containsKey(id))
                .toList();
        if (!remaining.isEmpty()) {
            List<Recruitment> hiredList = recruitmentRepository.findForUsersAndStatus(remaining, RecruitmentStatus.HIRED);
            if (!hiredList.isEmpty()) {
                Map<UUID, List<InternshipPlacement>> placementsByUser = new HashMap<>();
                for (InternshipPlacement p : placementRepository.findByUserIdIn(remaining)) {
                    placementsByUser.computeIfAbsent(p.getUserId(), k -> new ArrayList<>()).add(p);
                }
                for (Recruitment r : hiredList) {
                    UUID uid = r.getUser_id();
                    if (activeByUser.containsKey(uid)) {
                        continue;
                    }
                    List<InternshipPlacement> userPlacements = placementsByUser.getOrDefault(uid, List.of());
                    if (isClosedByPlacement(r, userPlacements)) {
                        continue;
                    }
                    JobDetails details = fetchJobSafely(r.getJob_id(), uid, jobCache);
                    if (details != null && "INTERNSHIP".equalsIgnoreCase(details.type())) {
                        activeByUser.put(uid, new ActiveInternshipInfo(
                                uid,
                                true,
                                "HIRED_RECRUITMENT",
                                r.getJob_id(),
                                details.title(),
                                r.getId(),
                                r.getIocBatchId(),
                                RecruitmentStatus.HIRED.name()));
                    }
                }
            }
        }

        return List.copyOf(activeByUser.values());
    }

    @Transactional(readOnly = true)
    public boolean isEligibleForInternship(UUID userId, UUID targetJobId) {
        Optional<ActiveInternshipInfo> active = getActiveInternship(userId);
        if (active.isEmpty()) {
            return true;
        }
        return targetJobId != null && targetJobId.equals(active.get().jobId());
    }

    private boolean isClosedByPlacement(Recruitment r, List<InternshipPlacement> placements) {
        for (InternshipPlacement p : placements) {
            boolean matches;
            if (p.getApplicationId() != null && r.getId() != null) {
                matches = p.getApplicationId().equals(r.getId());
            } else {
                matches = p.getJobId() != null && p.getJobId().equals(r.getJob_id());
            }
            if (matches && (p.getStatus() == InternshipPlacement.Status.COMPLETED
                    || p.getStatus() == InternshipPlacement.Status.CANCELLED)) {
                return true;
            }
        }
        return false;
    }

    private JobDetails fetchJobSafely(UUID jobId, UUID userId, Map<UUID, JobDetails> cache) {
        if (jobId == null || jobServiceClient == null) {
            return null;
        }
        if (cache.containsKey(jobId)) {
            return cache.get(jobId);
        }
        try {
            JobDetails details = jobServiceClient.getJob(
                    jobId,
                    userId != null ? userId.toString() : null,
                    "STAFF");
            cache.put(jobId, details);
            return details;
        } catch (Exception ex) {
            log.debug("Could not fetch job {} for eligibility check: {}", jobId, ex.getMessage());
            cache.put(jobId, null);
            return null;
        }
    }
}
