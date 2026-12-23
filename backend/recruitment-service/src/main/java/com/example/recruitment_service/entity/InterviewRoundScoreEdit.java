package com.example.recruitment_service.entity;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewRoundResult;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Audit trail for every HR edit to an already-scored interview round, capturing previous/new values and required reason.
 */
@Entity
@Table(name = "interview_round_score_edits")
public class InterviewRoundScoreEdit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "round_id", nullable = false)
    private UUID roundId;

    @Column(name = "recruitment_id", nullable = false)
    private UUID recruitmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_result", nullable = false, length = 32)
    private InterviewRoundResult previousResult;

    @Column(name = "previous_score")
    private Integer previousScore;

    @Column(name = "previous_note")
    private String previousNote;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_result", nullable = false, length = 32)
    private InterviewRoundResult newResult;

    @Column(name = "new_score")
    private Integer newScore;

    @Column(name = "new_note")
    private String newNote;

    @Column(name = "edit_reason", nullable = false)
    private String editReason;

    @Column(name = "edited_by")
    private UUID editedBy;

    @Column(name = "edited_by_email")
    private String editedByEmail;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public UUID getRecruitmentId() { return recruitmentId; }
    public void setRecruitmentId(UUID recruitmentId) { this.recruitmentId = recruitmentId; }

    public InterviewRoundResult getPreviousResult() { return previousResult; }
    public void setPreviousResult(InterviewRoundResult previousResult) { this.previousResult = previousResult; }

    public Integer getPreviousScore() { return previousScore; }
    public void setPreviousScore(Integer previousScore) { this.previousScore = previousScore; }

    public String getPreviousNote() { return previousNote; }
    public void setPreviousNote(String previousNote) { this.previousNote = previousNote; }

    public InterviewRoundResult getNewResult() { return newResult; }
    public void setNewResult(InterviewRoundResult newResult) { this.newResult = newResult; }

    public Integer getNewScore() { return newScore; }
    public void setNewScore(Integer newScore) { this.newScore = newScore; }

    public String getNewNote() { return newNote; }
    public void setNewNote(String newNote) { this.newNote = newNote; }

    public String getEditReason() { return editReason; }
    public void setEditReason(String editReason) { this.editReason = editReason; }

    public UUID getEditedBy() { return editedBy; }
    public void setEditedBy(UUID editedBy) { this.editedBy = editedBy; }

    public String getEditedByEmail() { return editedByEmail; }
    public void setEditedByEmail(String editedByEmail) { this.editedByEmail = editedByEmail; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
