package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InternDisciplinaryRestrictionRepository extends JpaRepository<InternDisciplinaryRestriction, UUID> {

    List<InternDisciplinaryRestriction> findByUserIdAndActiveTrue(UUID userId);

    List<InternDisciplinaryRestriction> findByUserIdInAndActiveTrue(Collection<UUID> userIds);

    List<InternDisciplinaryRestriction> findByActiveTrueOrderByCreatedAtDesc();

    Optional<InternDisciplinaryRestriction> findBySourceComplaintId(UUID sourceComplaintId);
}
