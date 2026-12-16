package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "profile_badges")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfileBadge {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "badge_rule_id", nullable = false, columnDefinition = "uuid")
    private UUID badgeRuleId;

    @Column(name = "granted_type", nullable = false, length = 10)
    private String grantedType; // AUTO, MANUAL

    @Column(name = "granted_at", nullable = false)
    private OffsetDateTime grantedAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "grant_reason", columnDefinition = "text")
    private String grantReason;

    @Column(name = "grant_admin_id", columnDefinition = "uuid")
    private UUID grantAdminId;

    @Column(name = "revoke_reason", columnDefinition = "text")
    private String revokeReason;

    @Column(name = "revoke_admin_id", columnDefinition = "uuid")
    private UUID revokeAdminId;
}
