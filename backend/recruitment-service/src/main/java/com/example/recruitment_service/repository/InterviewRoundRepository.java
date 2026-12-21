package com.example.recruitment_service.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.recruitment_service.entity.InterviewRound;

public interface InterviewRoundRepository extends JpaRepository<InterviewRound, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InterviewRound r WHERE r.id = :id")
    Optional<InterviewRound> findByIdForUpdate(@Param("id") UUID id);

    List<InterviewRound> findByRecruitment_IdOrderByRoundNoAsc(UUID recruitmentId);

    @Query("""
            SELECT r FROM InterviewRound r
            JOIN FETCH r.recruitment rec
            WHERE rec.user_id = :userId
            ORDER BY r.createdAt DESC, r.roundNo DESC
            """)
    List<InterviewRound> findByCandidateUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT DISTINCT r FROM InterviewRound r
            JOIN FETCH r.recruitment rec
            WHERE rec.company_id = :companyId
              AND EXISTS (SELECT 1 FROM InterviewSlot sl WHERE sl.round = r)
            ORDER BY r.createdAt DESC, r.roundNo DESC
            """)
    List<InterviewRound> findCompanyRoundsWithSlots(@Param("companyId") UUID companyId);

    @Query("""
            SELECT DISTINCT r FROM InterviewRound r
            JOIN FETCH r.recruitment rec
            WHERE r.pendingInvitation = true
            """)
    List<InterviewRound> findPendingInvitationRounds();

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE InterviewRound r SET r.pendingInvitation = false WHERE r.id = :roundId AND r.pendingInvitation = true")
    int claimPendingInvitationExpiration(@Param("roundId") UUID roundId);

    @Query("""
            SELECT r FROM InterviewRound r
            JOIN FETCH r.recruitment rec
            WHERE r.interviewerEmail IS NOT NULL
              AND LOWER(TRIM(r.interviewerEmail)) = LOWER(TRIM(:email))
            ORDER BY COALESCE(r.scheduledAt, r.createdAt) DESC
            """)
    List<InterviewRound> findByInterviewerEmail(@Param("email") String email);
}
