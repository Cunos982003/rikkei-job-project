package com.example.recruitment_service.entity;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewRoundResult;

import org.hibernate.annotations.CreationTimestamp;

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
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity
@Table(
        name = "interview_rounds",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_interview_rounds_recruitment_round_no",
                columnNames = {"recruitment_id", "round_no"}))
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@ToString
public class InterviewRound {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recruitment_id", nullable = false)
    @ToString.Exclude
    private Recruitment recruitment;

    @Column(name = "round_no", nullable = false)
    private Integer roundNo;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "interviewer_email")
    private String interviewerEmail;

    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false)
    private InterviewRoundResult result = InterviewRoundResult.PENDING;

    @Column(name = "score", columnDefinition = "integer check (score IS NULL OR (score >= 0 AND score <= 100))")
    private Integer score;

    @Column(name = "note")
    private String note;

    @Column(name = "score_edit_count", nullable = false)
    private Integer scoreEditCount = 0;

    @Column(name = "slots_response_deadline")
    private Instant slotsResponseDeadline;

    @Column(name = "pending_invitation", nullable = false)
    private boolean pendingInvitation = false;

    @Column(name = "invited_by_user_id")
    private UUID invitedByUserId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    // Explicit getters for Lombok compatibility
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Recruitment getRecruitment() { return recruitment; }
    public void setRecruitment(Recruitment recruitment) { this.recruitment = recruitment; }

    public Integer getRoundNo() { return roundNo; }
    public void setRoundNo(Integer roundNo) { this.roundNo = roundNo; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getInterviewerEmail() { return interviewerEmail; }
    public void setInterviewerEmail(String interviewerEmail) { this.interviewerEmail = interviewerEmail; }

    public LocalDateTime getScheduledAt() { return scheduledAt; }
    public void setScheduledAt(LocalDateTime scheduledAt) { this.scheduledAt = scheduledAt; }

    public InterviewRoundResult getResult() { return result; }
    public void setResult(InterviewRoundResult result) { this.result = result; }

    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public Integer getScoreEditCount() { return scoreEditCount; }
    public void setScoreEditCount(Integer scoreEditCount) { this.scoreEditCount = scoreEditCount != null ? scoreEditCount : 0; }

    public Instant getSlotsResponseDeadline() { return slotsResponseDeadline; }
    public void setSlotsResponseDeadline(Instant slotsResponseDeadline) { this.slotsResponseDeadline = slotsResponseDeadline; }

    public Boolean getPendingInvitation() { return pendingInvitation; }
    public void setPendingInvitation(Boolean pendingInvitation) { this.pendingInvitation = pendingInvitation; }
    public boolean isPendingInvitation() { return pendingInvitation; }

    public UUID getInvitedByUserId() { return invitedByUserId; }
    public void setInvitedByUserId(UUID invitedByUserId) { this.invitedByUserId = invitedByUserId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
