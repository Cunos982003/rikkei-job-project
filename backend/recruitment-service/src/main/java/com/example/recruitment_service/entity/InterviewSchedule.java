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
import jakarta.persistence.Version;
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

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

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

    // Explicit getters for Lombok compatibility
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public InterviewRound getRound() { return round; }
    public void setRound(InterviewRound round) { this.round = round; }

    public InterviewSlot getSlot() { return slot; }
    public void setSlot(InterviewSlot slot) { this.slot = slot; }

    public String getMeetUrl() { return meetUrl; }
    public void setMeetUrl(String meetUrl) { this.meetUrl = meetUrl; }

    public Instant getReminded24hAt() { return reminded24hAt; }
    public void setReminded24hAt(Instant reminded24hAt) { this.reminded24hAt = reminded24hAt; }

    public Instant getReminded1hAt() { return reminded1hAt; }
    public void setReminded1hAt(Instant reminded1hAt) { this.reminded1hAt = reminded1hAt; }

    public InterviewScheduleStatus getStatus() { return status; }
    public void setStatus(InterviewScheduleStatus status) { this.status = status; }

    public InterviewConfirmationStatus getConfirmationStatus() { return confirmationStatus; }
    public void setConfirmationStatus(InterviewConfirmationStatus confirmationStatus) { this.confirmationStatus = confirmationStatus; }

    public String getConfirmationTokenHash() { return confirmationTokenHash; }
    public void setConfirmationTokenHash(String confirmationTokenHash) { this.confirmationTokenHash = confirmationTokenHash; }

    public Instant getConfirmationSentAt() { return confirmationSentAt; }
    public void setConfirmationSentAt(Instant confirmationSentAt) { this.confirmationSentAt = confirmationSentAt; }

    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    public InterviewRecordingStatus getRecordingStatus() { return recordingStatus; }
    public void setRecordingStatus(InterviewRecordingStatus recordingStatus) { this.recordingStatus = recordingStatus; }

    public String getRecordingPath() { return recordingPath; }
    public void setRecordingPath(String recordingPath) { this.recordingPath = recordingPath; }

    public Integer getRecordingDurationSeconds() { return recordingDurationSeconds; }
    public void setRecordingDurationSeconds(Integer recordingDurationSeconds) { this.recordingDurationSeconds = recordingDurationSeconds; }

    public Long getRecordingSizeBytes() { return recordingSizeBytes; }
    public void setRecordingSizeBytes(Long recordingSizeBytes) { this.recordingSizeBytes = recordingSizeBytes; }

    public Instant getRecordedAt() { return recordedAt; }
    public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

    public Instant getDownloadedAt() { return downloadedAt; }
    public void setDownloadedAt(Instant downloadedAt) { this.downloadedAt = downloadedAt; }

    public String getAdmittedUserIds() { return admittedUserIds; }
    public void setAdmittedUserIds(String admittedUserIds) { this.admittedUserIds = admittedUserIds; }

    public Boolean getRecordingActive() { return recordingActive; }
    public void setRecordingActive(Boolean recordingActive) { this.recordingActive = recordingActive; }
    public boolean isRecordingActive() { return recordingActive; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
