package com.example.jobservice.job.domain;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID> {

    Optional<Job> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM Job j WHERE j.id = :id AND j.companyId = :companyId")
    Optional<Job> findByIdAndCompanyIdForUpdate(@Param("id") UUID id, @Param("companyId") UUID companyId);

    Page<Job> findByCompanyId(UUID companyId, Pageable pageable);

    Page<Job> findByCompanyIdAndStatus(UUID companyId, JobStatus status, Pageable pageable);

    Page<Job> findByCompanyIdAndVisibility(UUID companyId, JobVisibility visibility, Pageable pageable);

    Page<Job> findByCompanyIdAndStatusAndVisibility(UUID companyId, JobStatus status, JobVisibility visibility, Pageable pageable);

    List<Job> findByCompanyIdAndVisibility(UUID companyId, JobVisibility visibility);

    @Query("""
            SELECT j FROM Job j
            WHERE j.companyId = :companyId
              AND (:status IS NULL OR j.status = :status)
              AND (:visibility IS NULL OR j.visibility = :visibility)
              AND (j.visibility <> com.example.jobservice.job.domain.JobVisibility.PRIVATE
                   OR :hrUserId IS NULL
                   OR j.ownerHrId IS NULL
                   OR j.ownerHrId = :hrUserId)
            """)
    Page<Job> findHrJobs(
            @Param("companyId") UUID companyId,
            @Param("hrUserId") UUID hrUserId,
            @Param("status") JobStatus status,
            @Param("visibility") JobVisibility visibility,
            Pageable pageable);

    @Query("""
            SELECT j FROM Job j
            WHERE j.companyId = :companyId
              AND (:status IS NULL OR j.status = :status)
              AND (:visibility IS NULL OR j.visibility = :visibility)
              AND (:level IS NULL OR j.level = :level)
              AND (:type IS NULL OR j.type = :type)
              AND (:keywordPattern = ''
                   OR LOWER(j.title) LIKE :keywordPattern
                   OR LOWER(j.position) LIKE :keywordPattern
                   OR LOWER(COALESCE(j.city, '')) LIKE :keywordPattern
                   OR LOWER(COALESCE(j.assignedMentorName, '')) LIKE :keywordPattern
                   OR LOWER(COALESCE(j.assignedMentorEmail, '')) LIKE :keywordPattern)
              AND (j.visibility <> com.example.jobservice.job.domain.JobVisibility.PRIVATE
                   OR :hrUserId IS NULL
                   OR j.ownerHrId IS NULL
                   OR j.ownerHrId = :hrUserId)
            """)
    Page<Job> findHrJobsFiltered(
            @Param("companyId") UUID companyId,
            @Param("hrUserId") UUID hrUserId,
            @Param("status") JobStatus status,
            @Param("visibility") JobVisibility visibility,
            @Param("level") JobLevel level,
            @Param("type") JobType type,
            @Param("keywordPattern") String keywordPattern,
            Pageable pageable);

    List<Job> findByAssignedMentorIdOrderByCreatedAtDesc(UUID assignedMentorId);

    List<Job> findByAssignedMentorEmailIgnoreCaseOrderByCreatedAtDesc(String assignedMentorEmail);

    Page<Job> findByStatus(JobStatus status, Pageable pageable);

    Page<Job> findByStatusAndCompanyId(JobStatus status, UUID companyId, Pageable pageable);

    @Query("SELECT j FROM Job j WHERE j.companyId = :companyId")
    Page<Job> findAllByCompanyId(@Param("companyId") UUID companyId, Pageable pageable);

    @Query("SELECT j FROM Job j WHERE j.status = :status AND j.companyId = :companyId")
    Page<Job> findByStatusAndCompanyIdFiltered(@Param("status") JobStatus status, @Param("companyId") UUID companyId,
            Pageable pageable);

    @Modifying
    @Query("UPDATE Job j SET j.status = com.example.jobservice.job.domain.JobStatus.EXPIRED, j.updatedAt = :now, j.version = j.version + 1 WHERE j.status = com.example.jobservice.job.domain.JobStatus.APPROVED AND j.visibility = com.example.jobservice.job.domain.JobVisibility.PUBLIC AND j.deadline < :today")
    int closeExpiredJobs(@Param("today") LocalDate today, @Param("now") OffsetDateTime now);

    default int closeExpiredJobs(LocalDate today) {
        return closeExpiredJobs(today, OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Query("SELECT j.id FROM Job j WHERE j.status = com.example.jobservice.job.domain.JobStatus.APPROVED AND j.visibility = com.example.jobservice.job.domain.JobVisibility.PUBLIC AND j.deadline < :today")
    List<UUID> findExpiredApprovedJobIds(@Param("today") LocalDate today);

    List<Job> findByTypeAndStatusOrderByCreatedAtDesc(JobType type, JobStatus status);

    List<Job> findByIdIn(List<UUID> ids);

    long countByStatus(JobStatus status);

    @Query("SELECT j.status, COUNT(j) FROM Job j GROUP BY j.status")
    List<Object[]> countJobsGroupByStatus();

    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = com.example.jobservice.job.domain.JobStatus.PENDING AND j.createdAt <= :cutoff")
    long countStalePendingJobs(@Param("cutoff") OffsetDateTime cutoff);

    @Query("SELECT j.companyId, COUNT(j) FROM Job j WHERE j.companyId IN :companyIds AND j.status <> com.example.jobservice.job.domain.JobStatus.DRAFT GROUP BY j.companyId")
    List<Object[]> countNonDraftJobsByCompanyIds(@Param("companyIds") Collection<UUID> companyIds);
}
