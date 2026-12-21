package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.ChangeLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChangeLogRepository extends JpaRepository<ChangeLog, UUID> {
    Page<ChangeLog> findByEntityAndEntityId(String entity, UUID entityId, Pageable pageable);

    Page<ChangeLog> findByAdminId(UUID adminId, Pageable pageable);

    @Query("SELECT c FROM ChangeLog c " +
           "WHERE (:entity IS NULL OR c.entity = :entity) " +
           "AND (:entityId IS NULL OR c.entityId = :entityId) " +
           "AND (:adminId IS NULL OR c.adminId = :adminId) " +
           "AND (c.createdAt >= :from) " +
           "AND (c.createdAt <= :to) " +
           "ORDER BY c.createdAt DESC")
    Page<ChangeLog> findWithFilters(
            @Param("entity") String entity,
            @Param("entityId") UUID entityId,
            @Param("adminId") UUID adminId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            Pageable pageable);

    @Query("SELECT c FROM ChangeLog c " +
           "WHERE (:entity IS NULL OR c.entity = :entity) " +
           "AND (:entityId IS NULL OR c.entityId = :entityId) " +
           "AND c.adminId IN :adminIds " +
           "AND (c.createdAt >= :from) " +
           "AND (c.createdAt <= :to) " +
           "ORDER BY c.createdAt DESC")
    Page<ChangeLog> findWithFiltersAndAdminIds(
            @Param("entity") String entity,
            @Param("entityId") UUID entityId,
            @Param("adminIds") Collection<UUID> adminIds,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            Pageable pageable);
}