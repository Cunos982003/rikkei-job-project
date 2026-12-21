package com.example.jobservice.job.service;

import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.job.domain.SavedJob;
import com.example.jobservice.job.dto.SavedJobResponse;
import com.example.jobservice.job.repository.SavedJobRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SavedJobService {

    public record ToggleSaveJobResponse(UUID jobId, boolean saved) {}

    private final SavedJobRepository savedJobRepository;
    private final JobRepository jobRepository;
    private final JobService jobService;
    private final Clock clock;
    private JobEnrolledCandidateRepository enrolledCandidateRepository;

    @Autowired(required = false)
    public void setEnrolledCandidateRepository(JobEnrolledCandidateRepository enrolledCandidateRepository) {
        this.enrolledCandidateRepository = enrolledCandidateRepository;
    }

    public SavedJobService(
            SavedJobRepository savedJobRepository,
            JobRepository jobRepository,
            JobService jobService,
            Clock clock) {
        this.savedJobRepository = savedJobRepository;
        this.jobRepository = jobRepository;
        this.jobService = jobService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<SavedJobResponse> getSavedJobs(UUID userId) {
        List<SavedJob> savedList = savedJobRepository.findByUserIdOrderBySavedAtDesc(userId);
        if (savedList.isEmpty()) {
            return List.of();
        }
        List<UUID> jobIds = savedList.stream().map(SavedJob::getJobId).distinct().toList();
        Map<UUID, Job> jobsById = jobRepository.findAllById(jobIds).stream()
                .collect(Collectors.toMap(Job::getId, Function.identity()));
        List<Job> orderedJobs = savedList.stream()
                .map(saved -> jobsById.get(saved.getJobId()))
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, com.example.jobservice.job.dto.JobResponse> visibleResponses =
                jobService.buildVisiblePublicJobResponses(orderedJobs, userId);

        return savedList.stream()
                .map(saved -> {
                    com.example.jobservice.job.dto.JobResponse response = visibleResponses.get(saved.getJobId());
                    return response != null ? SavedJobResponse.from(response, saved.getSavedAt()) : null;
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional
    public ToggleSaveJobResponse saveJob(UUID userId, UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
        if (job.getStatus() != JobStatus.APPROVED) {
            throw new ResourceNotFoundException("Tin tuyển dụng chưa được công khai hoặc đã đóng");
        }
        if (!jobService.isJobVisibleToCandidate(job, userId)) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
        }
        savedJobRepository.findByUserIdAndJobId(userId, jobId).orElseGet(() -> {
            SavedJob entity = new SavedJob();
            entity.setId(UUID.randomUUID());
            entity.setUserId(userId);
            entity.setJobId(jobId);
            entity.setSavedAt(OffsetDateTime.now(clock));
            return savedJobRepository.save(entity);
        });
        return new ToggleSaveJobResponse(jobId, true);
    }

    @Transactional
    public ToggleSaveJobResponse unsaveJob(UUID userId, UUID jobId) {
        savedJobRepository.findByUserIdAndJobId(userId, jobId)
                .ifPresent(savedJobRepository::delete);
        return new ToggleSaveJobResponse(jobId, false);
    }
}
