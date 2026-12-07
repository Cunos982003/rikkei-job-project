package com.example.recruitment_service.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.example.recruitment_service.enums.InterviewConfirmationStatus;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity
@Table(name = "interview_schedules")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@ToString
public class InterviewSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false)
    @ToString.Exclude
    private InterviewRound round;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "slot_id", nullable = false)
    @ToString.Exclude
    private InterviewSlot slot;

    @Column(name = "meet_url", nullable = false, length = 500)
    private String meetUrl;

    @Column(name = "reminded_24h_at")
    private Instant reminded24hAt;

    @Column(name = "reminded_1h_at")
    private Instant reminded1hAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InterviewScheduleStatus status = InterviewScheduleStatus.SCHEDULED;

    @Enumerated(EnumType.STRING)
    @Column(name = "confirmation_status", nullable = false, length = 20)
    private InterviewConfirmationStatus confirmationStatus = InterviewConfirmationStatus.NOT_REQUIRED;

    @Column(name = "confirmation_token_hash", length = 64)
    private String confirmationTokenHash;

    @Column(name = "confirmation_sent_at")
    private Instant confirmationSentAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "recording_status", nullable = false, length = 20)
    private InterviewRecordingStatus recordingStatus = InterviewRecordingStatus.NONE;

    @Column(name = "recording_path", length = 500)
    private String recordingPath;

    @Column(name = "recording_duration_seconds")
    private Integer recordingDurationSeconds;

    @Column(name = "recording_size_bytes")
    private Long recordingSizeBytes;

    @Column(name = "recorded_at")
    private Instant recordedAt;

    @Column(name = "downloaded_at")
    private Instant downloadedAt;

    @Column(name = "admitted_user_ids", columnDefinition = "TEXT")
    private String admittedUserIds;

    @Column(name = "recording_active", nullable = false)
    private boolean recordingActive = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
