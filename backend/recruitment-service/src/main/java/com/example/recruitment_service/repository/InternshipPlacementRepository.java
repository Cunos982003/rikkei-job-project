package com.example.recruitment_service.repository;

import com.example.recruitment_service.entity.InternshipPlacement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InternshipPlacementRepository extends JpaRepository<InternshipPlacement, UUID> {

    boolean existsByJobIdAndUserIdAndStatus(UUID jobId, UUID userId, InternshipPlacement.Status status);

    java.util.Optional<InternshipPlacement> findFirstByJobIdAndUserIdAndStatus(
            UUID jobId, UUID userId, InternshipPlacement.Status status);

    List<InternshipPlacement> findByJobIdInAndStatus(Collection<UUID> jobIds, InternshipPlacement.Status status);

    List<InternshipPlacement> findByStatusOrderByPlacedAtDesc(InternshipPlacement.Status status);

    List<InternshipPlacement> findByUserIdAndStatusOrderByPlacedAtDesc(UUID userId, InternshipPlacement.Status status);

    java.util.Optional<InternshipPlacement> findFirstByUserIdAndStatusOrderByPlacedAtDesc(
            UUID userId, InternshipPlacement.Status status);

    List<InternshipPlacement> findByUserIdOrderByPlacedAtDesc(UUID userId);

    List<InternshipPlacement> findByUserIdInAndStatus(
            Collection<UUID> userIds, InternshipPlacement.Status status);

    List<InternshipPlacement> findByUserIdIn(Collection<UUID> userIds);

    List<InternshipPlacement> findByJobIdOrderByPlacedAtDesc(UUID jobId);

    List<InternshipPlacement> findAllByOrderByPlacedAtDesc();

    List<InternshipPlacement> findByBatchIdAndStatus(String batchId, InternshipPlacement.Status status);
}
