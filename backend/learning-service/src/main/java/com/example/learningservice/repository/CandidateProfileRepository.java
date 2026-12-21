package com.example.learningservice.repository;

import com.example.learningservice.model.entity.CandidateProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {

    List<CandidateProfile> findByClassCode(String classCode);

    List<CandidateProfile> findByCourseNameContainingIgnoreCase(String courseName);

    List<CandidateProfile> findByClassCodeAndCourseNameContainingIgnoreCase(String classCode, String courseName);

    @Query("""
            SELECT c FROM CandidateProfile c
            WHERE (:classCode IS NULL OR c.classCode = :classCode)
              AND (:courseName IS NULL OR LOWER(c.courseName) LIKE LOWER(CONCAT('%', :courseName, '%')))
            """)
    Page<CandidateProfile> findFilteredPage(
            @Param("classCode") String classCode,
            @Param("courseName") String courseName,
            Pageable pageable);
}
