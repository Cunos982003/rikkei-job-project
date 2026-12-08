package com.example.recruitment_service.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitment_service.entity.InterviewRecording;

public interface InterviewRecordingRepository extends JpaRepository<InterviewRecording, UUID> {
    List<InterviewRecording> findBySchedule_IdOrderByVersionNoDesc(UUID scheduleId);

    Optional<InterviewRecording> findFirstBySchedule_IdOrderByVersionNoDesc(UUID scheduleId);

    List<InterviewRecording> findByDownloadedAtBefore(Instant cutoff);
}
