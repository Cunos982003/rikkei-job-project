package com.example.recruitment_service.entity;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import com.example.recruitment_service.enums.RecruitmentStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Id;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity 
@Getter 
@Setter 
@AllArgsConstructor 
@NoArgsConstructor 
@ToString 
@Table(name = "recruitment_status_history")
public class RecruitmentStatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "recruitment_id", nullable = false)
    private UUID recruitment_id;

    @Column(name = "from_status", nullable = false)
    private RecruitmentStatus from_status;

    @Column(name = "to_status", nullable = false)
    private RecruitmentStatus to_status;

    @Column(name = "actor_id", nullable = false)
    private UUID actor_id;

    @Column(name = "note")
    private String note;

    @Column(name = "created_at", nullable = false)
    @CreationTimestamp
    private java.time.LocalDateTime created_at;

    // Explicit getters for Lombok compatibility
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getRecruitmentId() { return recruitment_id; }
    public void setRecruitmentId(UUID recruitment_id) { this.recruitment_id = recruitment_id; }
    // Snake_case aliases for legacy code
    public void setRecruitment_id(UUID recruitment_id) { this.recruitment_id = recruitment_id; }

    public RecruitmentStatus getFromStatus() { return from_status; }
    public void setFromStatus(RecruitmentStatus from_status) { this.from_status = from_status; }
    // Snake_case aliases for legacy code
    public RecruitmentStatus getFrom_status() { return from_status; }
    public void setFrom_status(RecruitmentStatus from_status) { this.from_status = from_status; }

    public RecruitmentStatus getToStatus() { return to_status; }
    public void setToStatus(RecruitmentStatus to_status) { this.to_status = to_status; }
    // Snake_case aliases for legacy code
    public RecruitmentStatus getTo_status() { return to_status; }
    public void setTo_status(RecruitmentStatus to_status) { this.to_status = to_status; }

    public UUID getActorId() { return actor_id; }
    public void setActorId(UUID actor_id) { this.actor_id = actor_id; }
    // Snake_case aliases for legacy code
    public UUID getActor_id() { return actor_id; }
    public void setActor_id(UUID actor_id) { this.actor_id = actor_id; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public LocalDateTime getCreatedAt() { return created_at; }
    public void setCreatedAt(LocalDateTime created_at) { this.created_at = created_at; }
    // Snake_case aliases for legacy code
    public LocalDateTime getCreated_at() { return created_at; }
    public void setCreated_at(LocalDateTime created_at) { this.created_at = created_at; }
}
