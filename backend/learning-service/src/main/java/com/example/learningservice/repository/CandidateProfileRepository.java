package com.example.learningservice.repository;

import com.example.learningservice.model.entity.CandidateProfile;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Repository
public interface CandidateProfileRepository
        extends JpaRepository<CandidateProfile, UUID>, JpaSpecificationExecutor<CandidateProfile> {

    List<CandidateProfile> findByClassCode(String classCode);

    List<CandidateProfile> findByCourseNameContainingIgnoreCase(String courseName);

    List<CandidateProfile> findByClassCodeAndCourseNameContainingIgnoreCase(String classCode, String courseName);

    // Dùng Specification động để tránh lỗi PostgreSQL không suy ra được kiểu tham số khi classCode/courseName là null
    default Page<CandidateProfile> findFilteredPage(
            String classCode,
            String courseName,
            Pageable pageable) {
        String cleanClass = classCode != null && !classCode.isBlank() ? classCode.trim() : null;
        String cleanCourse = courseName != null && !courseName.isBlank() ? courseName.trim().toLowerCase(Locale.ROOT) : null;

        Specification<CandidateProfile> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (cleanClass != null) {
                predicates.add(cb.equal(root.get("classCode"), cleanClass));
            }
            if (cleanCourse != null) {
                String pattern = "%" + cleanCourse.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.like(cb.lower(root.get("courseName")), pattern, '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(spec, pageable);
    }
}
