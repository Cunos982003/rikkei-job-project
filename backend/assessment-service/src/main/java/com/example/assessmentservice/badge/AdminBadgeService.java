
package com.example.assessmentservice.badge;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminBadgeService {

    private final JdbcTemplate jdbcTemplate;
    private final ProfileServiceClient profileServiceClient;
    private AssessmentNotificationClient notificationClient;
    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    public void setNotificationClient(AssessmentNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public record CandidateItem(
            UUID userId,
            String fullName,
            String email,
            String classCode
    ) {}

    public record BadgeRuleItem(
            UUID id,
            String code,
            String skillName,
            Double minScore,
            boolean needInternshipTask
    ) {}

    public record BadgeHistoryItem(
            UUID id,
            UUID userId,
            UUID badgeRuleId,
            String badgeCode,
            String skillName,
            String grantedType,
            OffsetDateTime grantedAt,
            OffsetDateTime revokedAt,
            String grantReason,
            String revokeReason,
            UUID grantAdminId,
            UUID revokeAdminId,
            boolean active
    ) {}

    public record BadgeActionResult(
            UUID id,
            UUID userId,
            UUID badgeRuleId,
            String action,
            OffsetDateTime actionAt
    ) {}

    public List<CandidateItem> searchCandidates(String keyword) {
        return profileServiceClient.searchCandidates(keyword).stream()
                .map(c -> new CandidateItem(c.userId(), c.fullName(), c.email(), c.classCode()))
                .toList();
    }

    public List<BadgeRuleItem> getBadgeRules() {
        return jdbcTemplate.query("""
                SELECT br.id,
                       br.code,
                       s.name AS skill_name,
                       br.min_score,
                       br.need_internship_task
                FROM badge_rules br
                LEFT JOIN skills s ON s.id = br.skill_id
                ORDER BY br.code
                """,
                (rs, rowNum) -> new BadgeRuleItem(
                        rs.getObject("id", UUID.class),
                        rs.getString("code"),
                        rs.getString("skill_name"),
                        rs.getBigDecimal("min_score") == null
                                ? null
                                : rs.getBigDecimal("min_score").doubleValue(),
                        rs.getBoolean("need_internship_task")
                )
        );
    }

    public List<BadgeHistoryItem> getCandidateBadgeHistory(UUID userId) {
        ensureCandidateExists(userId);

        return jdbcTemplate.query("""
                SELECT pb.id,
                       pb.user_id,
                       pb.badge_rule_id,
                       br.code AS badge_code,
                       s.name AS skill_name,
                       pb.granted_type,
                       pb.granted_at,
                       pb.revoked_at,
                       pb.grant_reason,
                       pb.revoke_reason,
                       pb.grant_admin_id,
                       pb.revoke_admin_id
                FROM profile_badges pb
                JOIN badge_rules br ON br.id = pb.badge_rule_id
                LEFT JOIN skills s ON s.id = br.skill_id
                WHERE pb.user_id = ?
                ORDER BY pb.granted_at DESC
                """,
                (rs, rowNum) -> mapHistory(rs),
                userId
        );
    }

    public BadgeActionResult grantBadge(
            UUID userId,
            UUID badgeRuleId,
            String reason,
            UUID adminId
    ) {
        validateReason(reason);
        // Perform remote profile lookup outside the DB transaction to avoid holding connections
        ensureCandidateExists(userId);

        return transactionTemplate != null
                ? transactionTemplate.execute(status -> persistManualBadgeGrant(userId, badgeRuleId, reason, adminId))
                : persistManualBadgeGrant(userId, badgeRuleId, reason, adminId);
    }

    private BadgeActionResult persistManualBadgeGrant(
            UUID userId,
            UUID badgeRuleId,
            String reason,
            UUID adminId
    ) {
        ensureBadgeRuleExists(badgeRuleId);

        Integer activeCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM profile_badges
                WHERE user_id = ?
                  AND badge_rule_id = ?
                  AND revoked_at IS NULL
                """, Integer.class, userId, badgeRuleId);

        if (activeCount != null && activeCount > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ứng viên đã sở hữu huy hiệu này"
            );
        }

        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update("""
                INSERT INTO profile_badges (
                    id,
                    user_id,
                    badge_rule_id,
                    granted_type,
                    granted_at,
                    revoked_at,
                    grant_reason,
                    grant_admin_id
                )
                VALUES (?, ?, ?, 'MANUAL', ?, NULL, ?, ?)
                """,
                id,
                userId,
                badgeRuleId,
                now,
                reason.trim(),
                adminId
        );

        notifyBadgeAction(userId, badgeRuleId, id, true, reason.trim());

        return new BadgeActionResult(
                id, userId, badgeRuleId, "GRANTED", now
        );
    }

    @Transactional
    public BadgeActionResult revokeBadge(
            UUID profileBadgeId,
            String reason,
            UUID adminId
    ) {
        validateReason(reason);

        List<BadgeActionResult> rows = jdbcTemplate.query("""
                SELECT id, user_id, badge_rule_id
                FROM profile_badges
                WHERE id = ?
                  AND revoked_at IS NULL
                FOR UPDATE
                """,
                (rs, rowNum) -> new BadgeActionResult(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getObject("badge_rule_id", UUID.class),
                        "REVOKED",
                        null
                ),
                profileBadgeId
        );

        if (rows.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Không tìm thấy huy hiệu đang có hiệu lực"
            );
        }

        BadgeActionResult current = rows.get(0);
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update("""
                UPDATE profile_badges
                SET revoked_at = ?,
                    revoke_reason = ?,
                    revoke_admin_id = ?
                WHERE id = ?
                  AND revoked_at IS NULL
                """,
                now,
                reason.trim(),
                adminId,
                profileBadgeId
        );

        notifyBadgeAction(current.userId(), current.badgeRuleId(), current.id(), false, reason.trim());

        return new BadgeActionResult(
                current.id(),
                current.userId(),
                current.badgeRuleId(),
                "REVOKED",
                now
        );
    }

    private void notifyBadgeAction(UUID userId, UUID badgeRuleId, UUID profileBadgeId, boolean granted, String reason) {
        if (notificationClient == null || userId == null) return;
        String badgeLabel = "huy hiệu năng lực";
        try {
            List<String> labels = jdbcTemplate.query(
                    "SELECT COALESCE(NULLIF(TRIM(name), ''), code) FROM badge_rules WHERE id = ?",
                    (rs, rowNum) -> rs.getString(1),
                    badgeRuleId);
            if (!labels.isEmpty() && labels.get(0) != null && !labels.get(0).isBlank()) {
                badgeLabel = "\"" + labels.get(0).trim() + "\"";
            }
        } catch (Exception ignored) {
        }
        String finalLabel = badgeLabel;
        Runnable send = () -> notificationClient.sendNotification(
                userId,
                "CANDIDATE",
                "BADGE_UPDATED",
                granted ? "Chúc mừng! Bạn vừa được cấp huy hiệu kỹ năng" : "Huy hiệu trên hồ sơ đã được thu hồi",
                (granted
                        ? "Quản trị viên đã cấp " + finalLabel + " cho hồ sơ của bạn."
                        : "Quản trị viên đã thu hồi " + finalLabel + " khỏi hồ sơ của bạn.")
                        + " Lý do: " + reason,
                "/candidate/profile",
                java.util.Map.of(
                        "kind", granted ? "BADGE_GRANTED_MANUAL" : "BADGE_REVOKED_MANUAL",
                        "profileBadgeId", String.valueOf(profileBadgeId)),
                (granted ? "badge-grant:" : "badge-revoke:") + profileBadgeId);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send.run();
                        }
                    });
        } else {
            send.run();
        }
    }

    private BadgeHistoryItem mapHistory(ResultSet rs) throws SQLException {
        OffsetDateTime revokedAt =
                rs.getObject("revoked_at", OffsetDateTime.class);

        return new BadgeHistoryItem(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("badge_rule_id", UUID.class),
                rs.getString("badge_code"),
                rs.getString("skill_name"),
                rs.getString("granted_type"),
                rs.getObject("granted_at", OffsetDateTime.class),
                revokedAt,
                rs.getString("grant_reason"),
                rs.getString("revoke_reason"),
                rs.getObject("grant_admin_id", UUID.class),
                rs.getObject("revoke_admin_id", UUID.class),
                revokedAt == null
        );
    }

    private void ensureCandidateExists(UUID userId) {
        if (profileServiceClient.getCandidateSummary(userId).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Không tìm thấy hồ sơ ứng viên"
            );
        }
    }

    private void ensureBadgeRuleExists(UUID badgeRuleId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM badge_rules
                WHERE id = ?
                """, Integer.class, badgeRuleId);

        if (count == null || count == 0) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Không tìm thấy quy tắc huy hiệu"
            );
        }
    }

    private void validateReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Lý do là bắt buộc"
            );
        }

        if (reason.trim().length() < 5) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Lý do phải có ít nhất 5 ký tự"
            );
        }

        if (reason.trim().length() > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Lý do không được vượt quá 1000 ký tự"
            );
        }
    }
}
