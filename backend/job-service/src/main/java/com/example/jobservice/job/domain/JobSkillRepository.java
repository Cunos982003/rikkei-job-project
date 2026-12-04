package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JobSkillRepository extends JpaRepository<JobSkill, JobSkillId> {

    List<JobSkill> findByJobId(UUID jobId);

    List<JobSkill> findByJobIdIn(List<UUID> jobIds);

    void deleteByJobId(UUID jobId);
}

