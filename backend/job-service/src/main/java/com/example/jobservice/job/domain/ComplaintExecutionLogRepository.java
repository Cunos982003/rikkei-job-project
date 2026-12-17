package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ComplaintExecutionLogRepository extends JpaRepository<ComplaintExecutionLog, UUID> {
}
