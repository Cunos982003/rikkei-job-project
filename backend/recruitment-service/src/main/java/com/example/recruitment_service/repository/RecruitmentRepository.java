package com.example.recruitment_service.repository;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.recruitment_service.dto.BoardDto;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;

import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

public interface RecruitmentRepository
        extends JpaRepository<Recruitment, UUID>, JpaSpecificationExecutor<Recruitment> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Recruitment r where r.id = :id")
    Optional<Recruitment> findByIdForUpdate(@Param("id") UUID id);
    @Query("select r from Recruitment r where r.user_id = :userId order by r.created_at desc")
    List<Recruitment> findForUser(@Param("userId") UUID userId);

    @Query("select r from Recruitment r where r.user_id = :userId and r.status = :status order by r.created_at desc")
    List<Recruitment> findForUserAndStatus(
            @Param("userId") UUID userId,
            @Param("status") RecruitmentStatus status);

    @Query("select r from Recruitment r where r.user_id in :userIds and r.status = :status order by r.created_at desc")
    List<Recruitment> findForUsersAndStatus(
            @Param("userIds") Collection<UUID> userIds,
            @Param("status") RecruitmentStatus status);

    @Query("select r from Recruitment r where r.id = :id and r.user_id = :userId")
    Optional<Recruitment> findForUserById(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select r.status, count(r) from Recruitment r group by r.status")
    List<Object[]> countGroupByStatus();

    @Query("select count(r) from Recruitment r where r.status in :statuses and r.created_at <= :cutoff")
    long countStaleByStatuses(
            @Param("statuses") Collection<RecruitmentStatus> statuses,
            @Param("cutoff") LocalDateTime cutoff);

    @Query("select r from Recruitment r where r.created_at >= :since order by r.created_at asc")
    List<Recruitment> findAllCreatedSince(@Param("since") LocalDateTime since);

    @Query("select case when count(r) > 0 then true else false end from Recruitment r "
            + "where r.job_id = :jobId and r.user_id = :userId and r.status <> :withdrawn")
    boolean existsActiveByJobAndUser(
            @Param("jobId") UUID jobId,
            @Param("userId") UUID userId,
            @Param("withdrawn") RecruitmentStatus withdrawn);

    @Query("select case when count(r) > 0 then true else false end from Recruitment r "
            + "where r.company_id = :companyId and r.user_id = :userId and r.status <> :withdrawn")
    boolean existsActiveByCompanyAndUser(
            @Param("companyId") UUID companyId,
            @Param("userId") UUID userId,
            @Param("withdrawn") RecruitmentStatus withdrawn);

    @Query("select distinct r.user_id from Recruitment r "
            + "where r.company_id = :companyId and r.user_id in :userIds "
            + "and r.status not in :excludedStatuses")
    List<UUID> findActiveApplicantUserIdsByCompany(
            @Param("companyId") UUID companyId,
            @Param("userIds") Collection<UUID> userIds,
            @Param("excludedStatuses") Collection<RecruitmentStatus> excludedStatuses);

    @Query("select r from Recruitment r "
            + "where r.job_id = :jobId and r.user_id in :userIds "
            + "order by r.created_at desc")
    List<Recruitment> findByJobIdAndUserIds(
            @Param("jobId") UUID jobId,
            @Param("userIds") Collection<UUID> userIds);

    default Page<Recruitment> findForHr(
            UUID companyId,
            UUID jobId,
            Collection<UUID> excludedJobIds,
            RecruitmentStatus status,
            Pageable pageable) {
        if (excludedJobIds == null || excludedJobIds.isEmpty()) {
            return findForStaff(companyId, jobId, status, pageable);
        }
        Specification<Recruitment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (companyId != null) {
                predicates.add(cb.equal(root.get("company_id"), companyId));
            }
            if (jobId != null) {
                predicates.add(cb.equal(root.get("job_id"), jobId));
            }
            predicates.add(cb.not(root.get("job_id").in(excludedJobIds)));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class
                    && pageable != null && pageable.getSort().isSorted()) {
                List<Order> orders = new ArrayList<>();
                for (Sort.Order sortOrder : pageable.getSort()) {
                    var expr = root.get(sortOrder.getProperty());
                    orders.add(sortOrder.isAscending() ? cb.asc(expr) : cb.desc(expr));
                }
                query.orderBy(orders);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Pageable unsorted = pageable != null && pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : Pageable.unpaged();
        return findAll(spec, unsorted);
    }

    default Page<Recruitment> findForHrByStatuses(
            UUID companyId,
            UUID jobId,
            Collection<UUID> excludedJobIds,
            Collection<RecruitmentStatus> statuses,
            Pageable pageable) {
        if (statuses == null || statuses.isEmpty()) {
            return findForHr(companyId, jobId, excludedJobIds, null, pageable);
        }
        if (statuses.size() == 1) {
            return findForHr(companyId, jobId, excludedJobIds, statuses.iterator().next(), pageable);
        }
        Specification<Recruitment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (companyId != null) {
                predicates.add(cb.equal(root.get("company_id"), companyId));
            }
            if (jobId != null) {
                predicates.add(cb.equal(root.get("job_id"), jobId));
            }
            if (excludedJobIds != null && !excludedJobIds.isEmpty()) {
                predicates.add(cb.not(root.get("job_id").in(excludedJobIds)));
            }
            predicates.add(root.get("status").in(statuses));
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class
                    && pageable != null && pageable.getSort().isSorted()) {
                List<Order> orders = new ArrayList<>();
                for (Sort.Order sortOrder : pageable.getSort()) {
                    var expr = root.get(sortOrder.getProperty());
                    orders.add(sortOrder.isAscending() ? cb.asc(expr) : cb.desc(expr));
                }
                query.orderBy(orders);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Pageable unsorted = pageable != null && pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : Pageable.unpaged();
        return findAll(spec, unsorted);
    }

    default Page<Recruitment> findForStaff(
            UUID companyId,
            UUID jobId,
            RecruitmentStatus status,
            Pageable pageable) {
        return findForStaffByQuery(
                companyId != null ? companyId.toString() : null,
                jobId != null ? jobId.toString() : null,
                status,
                pageable);
    }

    default Page<Recruitment> findForStaffByQuery(
            String companyQuery,
            String jobQuery,
            RecruitmentStatus status,
            Pageable pageable) {
        Specification<Recruitment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Predicate companyPredicate = buildUuidOrPrefixPredicate(cb, root.get("company_id"), companyQuery);
            if (companyPredicate != null) {
                predicates.add(companyPredicate);
            }
            Predicate jobPredicate = buildUuidOrPrefixPredicate(cb, root.get("job_id"), jobQuery);
            if (jobPredicate != null) {
                predicates.add(jobPredicate);
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class
                    && pageable != null && pageable.getSort().isSorted()) {
                List<Order> orders = new ArrayList<>();
                for (Sort.Order sortOrder : pageable.getSort()) {
                    var expr = root.get(sortOrder.getProperty());
                    orders.add(sortOrder.isAscending() ? cb.asc(expr) : cb.desc(expr));
                }
                query.orderBy(orders);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Pageable unsorted = pageable != null && pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : Pageable.unpaged();
        return findAll(spec, unsorted);
    }

    private static Predicate buildUuidOrPrefixPredicate(
            jakarta.persistence.criteria.CriteriaBuilder cb,
            jakarta.persistence.criteria.Path<UUID> path,
            String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        String normalized = rawQuery.trim();
        if (normalized.startsWith("#")) {
            normalized = normalized.substring(1).trim();
        }
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            UUID exact = UUID.fromString(normalized);
            return cb.equal(path, exact);
        } catch (IllegalArgumentException ignored) {
            UUID[] bounds = parseUuidPrefixBounds(normalized);
            if (bounds == null) {
                return cb.disjunction();
            }
            return cb.between(path, bounds[0], bounds[1]);
        }
    }

    // Chuyển tiền tố UUID chuẩn 8-4-4-4-12 sang khoảng [minUuid, maxUuid] để tránh cast/lower(uuid) trên PostgreSQL
    private static UUID[] parseUuidPrefixBounds(String prefix) {
        if (prefix.length() > 36) {
            return null;
        }
        StringBuilder hex = new StringBuilder(32);
        for (int i = 0; i < prefix.length(); i++) {
            char ch = prefix.charAt(i);
            boolean hyphenIndex = (i == 8 || i == 13 || i == 18 || i == 23);
            if (hyphenIndex) {
                if (ch != '-') {
                    return null;
                }
                continue;
            }
            if ((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) {
                hex.append(Character.toLowerCase(ch));
            } else {
                return null;
            }
        }
        if (hex.isEmpty()) {
            return null;
        }
        int pad = 32 - hex.length();
        String minHex = hex + "0".repeat(pad);
        String maxHex = hex + "f".repeat(pad);
        return new UUID[] { formatUuidFromHex(minHex), formatUuidFromHex(maxHex) };
    }

    private static UUID formatUuidFromHex(String hex32) {
        return UUID.fromString(
                hex32.substring(0, 8) + "-"
                        + hex32.substring(8, 12) + "-"
                        + hex32.substring(12, 16) + "-"
                        + hex32.substring(16, 20) + "-"
                        + hex32.substring(20, 32));
    }

    @Query(value = """
            SELECT
                r.id as id,
                r.candidate_email as candidateEmail,
                NULL as matchScore,
                r.created_at as appliedAt,
                (
                    SELECT MIN(isl.start_at)
                    FROM interview_rounds ir2
                    JOIN interview_schedules ish ON ish.round_id = ir2.id
                    JOIN interview_slots isl ON isl.id = ish.slot_id
                    WHERE ir2.recruitment_id = r.id
                    AND ish.status = 'SCHEDULED'
                    AND isl.start_at > CURRENT_TIMESTAMP
                ) as nextInterviewAt,
                r.status as status,
                r.user_id as candidateId,
                r.cv_id as cvId
            FROM recruitments r
            WHERE r.job_id = :jobId
            ORDER BY r.created_at DESC
            """, nativeQuery = true)
    List<BoardDto.ApplicationBoardProjection> findBoardDataByJobId(@Param("jobId") UUID jobId);

    default List<Recruitment> findByFilters(
            UUID companyId,
            UUID jobId,
            OffsetDateTime from,
            OffsetDateTime to) {
        Specification<Recruitment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (companyId != null) {
                predicates.add(cb.equal(root.get("company_id"), companyId));
            }
            if (jobId != null) {
                predicates.add(cb.equal(root.get("job_id"), jobId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("created_at"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("created_at"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(spec, Sort.by(Sort.Direction.ASC, "created_at"));
    }

    @Query("select r from Recruitment r where r.job_id in :jobIds and r.status = :status order by r.updated_at desc")
    List<Recruitment> findByJobIdsAndStatus(
            @Param("jobIds") java.util.Collection<UUID> jobIds,
            @Param("status") RecruitmentStatus status);

    @Query("select r from Recruitment r where r.job_id = :jobId and r.user_id = :userId and r.status = :status")
    Optional<Recruitment> findByJobIdAndUserIdAndStatus(
            @Param("jobId") UUID jobId,
            @Param("userId") UUID userId,
            @Param("status") RecruitmentStatus status);

    @Query("select r from Recruitment r where r.job_id = :jobId and r.user_id = :userId order by r.updated_at desc")
    List<Recruitment> findByJobIdAndUserIdOrderByUpdatedAtDesc(
            @Param("jobId") UUID jobId,
            @Param("userId") UUID userId);

    @Query("select r from Recruitment r where r.company_id = :companyId and r.id in :ids")
    List<Recruitment> findByCompanyIdAndIdIn(
            @Param("companyId") UUID companyId,
            @Param("ids") java.util.Collection<UUID> ids);

    @Query("select r from Recruitment r where r.job_id = :jobId order by r.created_at desc")
    List<Recruitment> findByJobIdOrderByCreatedAtDesc(@Param("jobId") UUID jobId);

    @Query("select r from Recruitment r where r.job_id = :jobId and r.status = :status order by r.created_at desc")
    List<Recruitment> findByJobIdAndStatusOrderByCreatedAtDesc(
            @Param("jobId") UUID jobId,
            @Param("status") RecruitmentStatus status);
}
