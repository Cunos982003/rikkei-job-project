package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.ChangeLog;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChangeLogRepository extends JpaRepository<ChangeLog, UUID>, JpaSpecificationExecutor<ChangeLog> {
    Page<ChangeLog> findByEntityAndEntityId(String entity, UUID entityId, Pageable pageable);

    Page<ChangeLog> findByAdminId(UUID adminId, Pageable pageable);

    // Tránh bind null untyped trong JPQL (:param IS NULL) gây lỗi 500 trên PostgreSQL
    default Page<ChangeLog> findWithFilters(
            String entity,
            UUID entityId,
            UUID adminId,
            OffsetDateTime from,
            OffsetDateTime to,
            Pageable pageable) {
        return findAll(buildFilterSpec(entity, entityId, adminId, null, from, to), ensureCreatedAtDescSort(pageable));
    }

    default Page<ChangeLog> findWithFiltersAndAdminIds(
            String entity,
            UUID entityId,
            Collection<UUID> adminIds,
            OffsetDateTime from,
            OffsetDateTime to,
            Pageable pageable) {
        if (adminIds == null || adminIds.isEmpty()) {
            return Page.empty(ensureCreatedAtDescSort(pageable));
        }
        return findAll(buildFilterSpec(entity, entityId, null, adminIds, from, to), ensureCreatedAtDescSort(pageable));
    }

    private static Specification<ChangeLog> buildFilterSpec(
            String entity,
            UUID entityId,
            UUID adminId,
            Collection<UUID> adminIds,
            OffsetDateTime from,
            OffsetDateTime to) {
        String cleanEntity = entity != null && !entity.isBlank() ? entity.trim() : null;
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (cleanEntity != null) {
                predicates.add(cb.equal(root.get("entity"), cleanEntity));
            }
            if (entityId != null) {
                predicates.add(cb.equal(root.get("entityId"), entityId));
            }
            if (adminId != null) {
                predicates.add(cb.equal(root.get("adminId"), adminId));
            }
            if (adminIds != null) {
                predicates.add(root.get("adminId").in(adminIds));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Pageable ensureCreatedAtDescSort(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return pageable;
        }
        if (pageable.getSort().isSorted()) {
            return pageable;
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}