package com.example.notificationservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.notificationservice.entity.Notification;
import com.example.notificationservice.enums.NotificationType;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NotificationContextMatcherTest {

    private static Notification notif(String actionUrl, String metadata) {
        return Notification.builder()
                .id(UUID.randomUUID())
                .userId("user-1")
                .type(NotificationType.JOB_REVIEWED)
                .title("Test")
                .body("Body")
                .actionUrl(actionUrl)
                .metadata(metadata)
                .build();
    }

    @Test
    @DisplayName("Exact route match ignores trailing slash and casing")
    void exactRouteMatch() {
        Notification n = notif("/hr/internal-proposals", null);
        assertThat(NotificationContextMatcher.matches(n, "/hr/internal-proposals", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(n, "/HR/internal-proposals/", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(n, "/hr/internal-proposals", "?tab=pending")).isTrue();
        assertThat(NotificationContextMatcher.matches(n, "/hr/intern-complaints", "")).isFalse();
    }

    @Test
    @DisplayName("Parent list notification matches detail route ONLY when metadata contains the opened entity ID")
    void parentListWithMetadataMatchesExactEntityDetail() {
        String jobA = "3cf818f3-9890-48df-b257-645fa18d1327";
        String jobB = "99999999-9890-48df-b257-645fa18d1327";

        Notification pendingJobA = notif("/staff/jobs", "{\"kind\":\"JOB_PENDING_REVIEW\",\"jobId\":\"" + jobA + "\"}");
        Notification pendingJobB = notif("/staff/jobs", "{\"kind\":\"JOB_PENDING_REVIEW\",\"jobId\":\"" + jobB + "\"}");
        Notification editedJobA = notif("/staff/jobs/" + jobA, null);

        assertThat(NotificationContextMatcher.matches(pendingJobA, "/staff/jobs/" + jobA, "")).isTrue();
        assertThat(NotificationContextMatcher.matches(editedJobA, "/staff/jobs/" + jobA, "")).isTrue();
        assertThat(NotificationContextMatcher.matches(pendingJobB, "/staff/jobs/" + jobA, "")).isFalse();
    }

    @Test
    @DisplayName("Entity detail sub-routes (/edit, /board, /candidates) match entity detail notifications")
    void entityDetailSubRouteMatches() {
        String jobId = "3cf818f3-9890-48df-b257-645fa18d1327";
        Notification hrJobNotif = notif("/hr/jobs/" + jobId, null);

        assertThat(NotificationContextMatcher.matches(hrJobNotif, "/hr/jobs/" + jobId + "/edit", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(hrJobNotif, "/hr/jobs/" + jobId + "/board", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(hrJobNotif, "/hr/jobs", "")).isFalse();
    }

    @Test
    @DisplayName("Route aliases match across candidate, HR, and mentor sections")
    void routeAliasesMatch() {
        assertThat(NotificationContextMatcher.matches(
                notif("/candidate/evaluations", null), "/profile/evaluations", "")).isTrue();

        String appId = "11111111-2222-3333-4444-555555555555";
        assertThat(NotificationContextMatcher.matches(
                notif("/hr/applications/" + appId, null), "/hr/recruitments/" + appId, "")).isTrue();

        assertThat(NotificationContextMatcher.matches(
                notif("/candidate/applications/" + appId, null), "/candidate/recruitments", "")).isTrue();

        assertThat(NotificationContextMatcher.matches(
                notif("/mentor/evaluations/create", null), "/mentor/evaluations", "")).isTrue();

        assertThat(NotificationContextMatcher.matches(
                notif("/candidate/profile", null), "/profile/skills", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(
                notif("/candidate/profile", null), "/profile/internships", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(
                notif("/hr/interviews", null), "/hr/interview-invitations", "")).isTrue();
        assertThat(NotificationContextMatcher.matches(
                notif("/hr/interviews", null), "/hr/interview-history", "")).isTrue();
    }

    @Test
    @DisplayName("Conflicting entity query parameters do not match")
    void conflictingEntityQueryDoesNotMatch() {
        Notification n = notif("/hr/internal-proposals?proposalId=aaa", null);
        assertThat(NotificationContextMatcher.matches(n, "/hr/internal-proposals", "?proposalId=aaa")).isTrue();
        assertThat(NotificationContextMatcher.matches(n, "/hr/internal-proposals", "?proposalId=bbb")).isFalse();
    }

    @Test
    @DisplayName("System announcements without actionUrl and ignored paths never auto-match")
    void systemAnnouncementsAndIgnoredPathsNeverMatch() {
        Notification announcement = notif(null, null);
        assertThat(NotificationContextMatcher.matches(announcement, "/staff/jobs", "")).isFalse();

        Notification jobNotif = notif("/staff/jobs", null);
        assertThat(NotificationContextMatcher.matches(jobNotif, "/notifications", "")).isFalse();
        assertThat(NotificationContextMatcher.matches(jobNotif, "/", "")).isFalse();
        assertThat(NotificationContextMatcher.isTrackablePath("/notifications")).isFalse();
        assertThat(NotificationContextMatcher.isTrackablePath("/")).isFalse();
    }
}
