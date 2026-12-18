package com.example.recruitment_service.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.example.recruitment_service.enums.RecruitmentStatus;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity
@AllArgsConstructor 
@NoArgsConstructor 
@Getter 
@Setter 
@ToString 
@Table(name = "recruitments")

public class Recruitment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID job_id;

    @Column(name = "company_id")
    private UUID company_id;

    @Column(name = "user_id", nullable = false)
    private UUID user_id;

    @Column(name = "cv_id") 
    private UUID cv_id;

    @Column(name = "cv_snapshot_url")
    private String cv_snapshot_url;

    @Column(name = "cover_letter")
    private String cover_letter;

    @Column(name = "candidate_email")
    private String candidate_email;

    @Column(name = "status", nullable = false)
    private RecruitmentStatus status;

    @Column(name = "interview_expired_count", nullable = false)
    private int interviewExpiredCount = 0;

    @Column(name = "source", length = 30)
    private String source = "DIRECT_APPLY";

    @Column(name = "ioc_batch_id", length = 100)
    private String iocBatchId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at")
    @CreationTimestamp 
    private java.time.LocalDateTime created_at;

    @Column(name = "updated_at")
    @UpdateTimestamp 
    private java.time.LocalDateTime updated_at;

    @OneToMany(mappedBy = "recruitment", cascade = CascadeType.ALL, orphanRemoval = true)
    @ToString.Exclude
    private List<InterviewRound> interviewRounds = new ArrayList<>();

    // Explicit getters for Lombok compatibility
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getJobId() { return job_id; }
    public void setJobId(UUID job_id) { this.job_id = job_id; }
    // Snake_case aliases for legacy code
    public UUID getJob_id() { return job_id; }
    public void setJob_id(UUID job_id) { this.job_id = job_id; }

    public UUID getCompanyId() { return company_id; }
    public void setCompanyId(UUID company_id) { this.company_id = company_id; }
    // Snake_case aliases for legacy code
    public UUID getCompany_id() { return company_id; }
    public void setCompany_id(UUID company_id) { this.company_id = company_id; }

    public UUID getUserId() { return user_id; }
    public void setUserId(UUID user_id) { this.user_id = user_id; }
    // Snake_case aliases for legacy code
    public UUID getUser_id() { return user_id; }
    public void setUser_id(UUID user_id) { this.user_id = user_id; }

    public UUID getCvId() { return cv_id; }
    public void setCvId(UUID cv_id) { this.cv_id = cv_id; }
    // Snake_case aliases for legacy code
    public UUID getCv_id() { return cv_id; }
    public void setCv_id(UUID cv_id) { this.cv_id = cv_id; }

    public String getCvSnapshotUrl() { return cv_snapshot_url; }
    public void setCvSnapshotUrl(String cv_snapshot_url) { this.cv_snapshot_url = cv_snapshot_url; }
    // Snake_case aliases for legacy code
    public String getCv_snapshot_url() { return cv_snapshot_url; }
    public void setCv_snapshot_url(String cv_snapshot_url) { this.cv_snapshot_url = cv_snapshot_url; }

    public String getCoverLetter() { return cover_letter; }
    public void setCoverLetter(String cover_letter) { this.cover_letter = cover_letter; }
    // Snake_case aliases for legacy code
    public String getCover_letter() { return cover_letter; }
    public void setCover_letter(String cover_letter) { this.cover_letter = cover_letter; }

    public String getCandidateEmail() { return candidate_email; }
    public void setCandidateEmail(String candidate_email) { this.candidate_email = candidate_email; }
    // Snake_case aliases for legacy code
    public String getCandidate_email() { return candidate_email; }
    public void setCandidate_email(String candidate_email) { this.candidate_email = candidate_email; }

    public RecruitmentStatus getStatus() { return status; }
    public void setStatus(RecruitmentStatus status) { this.status = status; }

    public Integer getInterviewExpiredCount() { return interviewExpiredCount; }
    public void setInterviewExpiredCount(Integer interviewExpiredCount) { this.interviewExpiredCount = interviewExpiredCount; }

    public LocalDateTime getCreatedAt() { return created_at; }
    public void setCreatedAt(LocalDateTime created_at) { this.created_at = created_at; }
    // Snake_case aliases for legacy code
    public LocalDateTime getCreated_at() { return created_at; }
    public void setCreated_at(LocalDateTime created_at) { this.created_at = created_at; }

    public LocalDateTime getUpdatedAt() { return updated_at; }
    public void setUpdatedAt(LocalDateTime updated_at) { this.updated_at = updated_at; }
    // Snake_case aliases for legacy code
    public LocalDateTime getUpdated_at() { return updated_at; }
    public void setUpdated_at(LocalDateTime updated_at) { this.updated_at = updated_at; }

    public List<InterviewRound> getInterviewRounds() { return interviewRounds; }
    public void setInterviewRounds(List<InterviewRound> interviewRounds) { this.interviewRounds = interviewRounds; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getIocBatchId() { return iocBatchId; }
    public void setIocBatchId(String iocBatchId) { this.iocBatchId = iocBatchId; }
}
