package com.example.recruitment_service.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;

public interface InterviewScheduleRepository extends JpaRepository<InterviewSchedule, UUID> {
    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.id = :scheduleId
            """)
    Optional<InterviewSchedule> findWithDetailsById(@Param("scheduleId") UUID scheduleId);

    Optional<InterviewSchedule> findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
            UUID roundId,
            InterviewScheduleStatus status);

    List<InterviewSchedule> findByRound_IdAndStatus(UUID roundId, InterviewScheduleStatus status);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE rec.company_id = :companyId
            ORDER BY sl.startAt DESC
            """)
    List<InterviewSchedule> findCompanyHistoryByCompanyId(@Param("companyId") UUID companyId);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE r.id IN :roundIds
            ORDER BY s.createdAt DESC
            """)
    List<InterviewSchedule> findAllWithDetailsByRoundIds(@Param("roundIds") Collection<UUID> roundIds);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE rec.company_id = :companyId
              AND sl.startAt >= :from
              AND sl.startAt <= :to
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findCompanySchedulesInRange(
            @Param("companyId") UUID companyId,
            @Param("from") Instant from,
            @Param("to") Instant to);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
              AND rec.user_id = :candidateId
              AND r.id <> :excludeRoundId
              AND sl.startAt < :endAt
              AND sl.endAt > :startAt
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findConflictingCandidateSchedules(
            @Param("candidateId") UUID candidateId,
            @Param("excludeRoundId") UUID excludeRoundId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
              AND r.interviewerEmail IS NOT NULL
              AND LOWER(r.interviewerEmail) = LOWER(:interviewerEmail)
              AND r.id <> :excludeRoundId
              AND sl.startAt < :endAt
              AND sl.endAt > :startAt
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findConflictingInterviewerSchedules(
            @Param("interviewerEmail") String interviewerEmail,
            @Param("excludeRoundId") UUID excludeRoundId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
              AND s.reminded24hAt IS NULL
              AND sl.startAt > :windowStart
              AND sl.startAt <= :windowEnd
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findDueFor24hReminder(
            @Param("windowStart") Instant windowStart,
            @Param("windowEnd") Instant windowEnd);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
              AND s.reminded1hAt IS NULL
              AND sl.startAt > :windowStart
              AND sl.startAt <= :windowEnd
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findDueFor1hReminder(
            @Param("windowStart") Instant windowStart,
            @Param("windowEnd") Instant windowEnd);

    List<InterviewSchedule> findByRecordingStatus(InterviewRecordingStatus recordingStatus);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            WHERE s.recordingStatus = com.example.recruitment_service.enums.InterviewRecordingStatus.RECORDING
              AND sl.endAt < :cutoff
            """)
    List<InterviewSchedule> findStaleRecordingSchedules(@Param("cutoff") Instant cutoff);

    List<InterviewSchedule> findByDownloadedAtBeforeAndRecordingPathIsNotNull(Instant cutoff);

    Optional<InterviewSchedule> findByConfirmationTokenHash(String confirmationTokenHash);

    @Query("SELECT s.status, COUNT(s) FROM InterviewSchedule s GROUP BY s.status")
    List<Object[]> countGroupByStatus();

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.slot sl
            JOIN FETCH s.round r
            JOIN FETCH r.recruitment rec
            WHERE s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
              AND s.confirmationStatus = com.example.recruitment_service.enums.InterviewConfirmationStatus.PENDING
              AND sl.startAt <= :cutoff
            ORDER BY sl.startAt ASC
            """)
    List<InterviewSchedule> findUnconfirmedSchedulesStartingBefore(@Param("cutoff") Instant cutoff);

    @Query("""
            SELECT s FROM InterviewSchedule s
            JOIN FETCH s.round r
            JOIN FETCH s.slot sl
            WHERE r.recruitment.id = :recruitmentId
              AND s.status = com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED
            """)
    List<InterviewSchedule> findScheduledByRecruitmentId(@Param("recruitmentId") UUID recruitmentId);
}
