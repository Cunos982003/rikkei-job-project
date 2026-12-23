package com.example.profileservice.repository;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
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
import org.springframework.stereotype.Repository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CandidateProfileRepository
        extends JpaRepository<CandidateProfile, UUID>, JpaSpecificationExecutor<CandidateProfile> {
    Optional<CandidateProfile> findByUserId(UUID userId);
    List<CandidateProfile> findByVisibility(Visibility visibility);
    List<CandidateProfile> findByVisibilityOrderByCreatedAtDesc(Visibility visibility);
    List<CandidateProfile> findByVisibilityInOrderByCreatedAtDesc(java.util.Collection<Visibility> visibilities);
    Page<CandidateProfile> findByVisibility(Visibility visibility, Pageable pageable);

    @Query("SELECT p.userId FROM CandidateProfile p WHERE p.visibility = :visibility")
    List<UUID> findUserIdsByVisibility(@Param("visibility") Visibility visibility);

    default Page<CandidateProfile> findByVisibilityAndFilters(
            Visibility visibility,
            String q,
            String classCode,
            Pageable pageable) {
        String cleanQ = q != null && !q.isBlank() ? q.trim().toLowerCase(Locale.ROOT) : null;
        String cleanClass = classCode != null && !classCode.isBlank() ? classCode.trim() : null;

        Specification<CandidateProfile> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (visibility != null) {
                predicates.add(cb.equal(root.get("visibility"), visibility));
            }
            if (cleanQ != null) {
                String pattern = "%" + cleanQ.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("fullName")), pattern, '\\'),
                        cb.like(cb.lower(root.get("email")), pattern, '\\')
                ));
            }
            if (cleanClass != null) {
                predicates.add(cb.equal(root.get("classCode"), cleanClass));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Pageable sortedPageable = pageable != null && pageable.isPaged() && pageable.getSort().isUnsorted()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.ASC, "updatedAt"))
                : pageable;
        return findAll(spec, sortedPageable);
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CandidateProfile p WHERE p.userId = :userId")
    Optional<CandidateProfile> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Query("""
            SELECT DISTINCT p.classCode
            FROM CandidateProfile p
            WHERE p.classCode IS NOT NULL AND p.classCode <> ''
            """)
    List<String> findDistinctClassCodes();
}