package com.example.learningservice.repository;

import com.example.learningservice.model.entity.Enrollment;
import com.example.learningservice.model.entity.EnrollmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {

    List<Enrollment> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Enrollment e WHERE e.userId = :userId")
    List<Enrollment> findByUserIdForUpdate(@Param("userId") UUID userId);

    List<Enrollment> findByUserIdIn(Collection<UUID> userIds);

    List<Enrollment> findByUserIdOrderByEnrolledAtDesc(UUID userId);

    List<Enrollment> findByUserIdAndStatus(UUID userId, EnrollmentStatus status);

    Optional<Enrollment> findByUserIdAndLmsCourseId(UUID userId, String lmsCourseId);

    boolean existsByUserIdAndLmsCourseId(UUID userId, String lmsCourseId);

    List<Enrollment> findByStatusIn(Collection<EnrollmentStatus> statuses);

    List<Enrollment> findByStatusAndSkillSyncedFalse(EnrollmentStatus status);

    @Modifying
    @Query("UPDATE Enrollment e SET e.skillSynced = true WHERE e.id = :id AND e.skillSynced = false")
    int markSkillSyncedIfPending(@Param("id") UUID id);

    @Query("SELECT e.userId, e.status FROM Enrollment e")
    List<Object[]> findUserIdAndStatusSummary();
}
