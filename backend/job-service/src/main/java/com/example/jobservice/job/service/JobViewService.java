package com.example.jobservice.job.service;

import com.example.jobservice.job.domain.JobView;
import com.example.jobservice.job.domain.JobViewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class JobViewService {

    private final JobViewRepository jobViewRepository;

    public JobViewService(JobViewRepository jobViewRepository) {
        this.jobViewRepository = jobViewRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordView(UUID jobId, UUID userId) {
        jobViewRepository.save(new JobView(jobId, userId));
    }
}

