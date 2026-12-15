package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JobViewRepository extends JpaRepository<JobView, UUID>, JobViewRepositoryCustom {

    long countByJobId(UUID jobId);
}
