package com.example.notificationservice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "email_templates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailTemplate {

    @Id
    @Column(name = "code", length = 50)
    private String code;

    @Column(name = "subject", nullable = false, length = 255)
    private String subject;

    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables", nullable = false, columnDefinition = "JSONB")
    private List<String> variables;

    @Column(name = "default_subject", nullable = false, length = 255)
    private String defaultSubject;

    @Column(name = "default_body", nullable = false, columnDefinition = "TEXT")
    private String defaultBody;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public enum TemplateCode {
        INTERVIEW_INVITATION,
        SCHEDULE_REMINDER,
        OFFER_SENT,
        PASSWORD_RESET
    }
}