package com.example.profileservice.controller;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.ExternalMockClient;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ExternalRecordRepository;
import com.example.profileservice.service.InternshipSyncService;
import com.example.profileservice.service.ProfileVisibilityService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InternshipControllerTest {

    @Test
    @SuppressWarnings("unchecked")
    void getUserInternshipDetailComputesWeeklyTasksAverageAndDangThucTapStatus() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProfileVisibilityService visibility = mock(ProfileVisibilityService.class);

        UUID userId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();

        when(visibility.canViewProfile(userId, userId)).thenReturn(true);
        when(jdbc.queryForList(anyString(), eq(internshipId), eq(userId)))
                .thenReturn(List.of(Map.of(
                        "id", internshipId,
                        "user_id", userId,
                        "batch_id", "IOC-2026-B1",
                        "batch_name", "Đợt IOC Mùa Thu 2026",
                        "start_date", Date.valueOf(LocalDate.of(2026, 10, 1))
                )));
        when(jdbc.queryForList(anyString(), eq(internshipId)))
                .thenReturn(List.of(
                        Map.of(
                                "id", UUID.randomUUID(),
                                "title", "Task 1",
                                "accepted_score", new BigDecimal("8.0"),
                                "accepted_at", Timestamp.valueOf(LocalDateTime.of(2026, 10, 2, 10, 0))
                        ),
                        Map.of(
                                "id", UUID.randomUUID(),
                                "title", "Task 2",
                                "accepted_score", new BigDecimal("9.0"),
                                "accepted_at", Timestamp.valueOf(LocalDateTime.of(2026, 10, 16, 10, 0))
                        )
                ));
        AssessmentServiceClient assessmentClient = mock(AssessmentServiceClient.class);
        when(assessmentClient.getLatestMentorComment(eq(userId), eq("IOC-2026-B1")))
                .thenReturn("Tốt, cần rà soát kỹ unit test.");

        InternshipSyncService syncService = new InternshipSyncService(
                jdbc,
                mock(ExternalRecordRepository.class),
                mock(CandidateProfileRepository.class),
                mock(ExternalMockClient.class),
                assessmentClient,
                new ObjectMapper());
        InternshipController controller = new InternshipController(syncService, visibility);

        var response = controller.getUserInternshipDetail(userId, internshipId, userId, null, null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        Map<String, Object> detail = response.getBody().data();
        assertThat(detail.get("acceptedTasksCount")).isEqualTo(2);
        assertThat(detail.get("averageScore")).isEqualTo(new BigDecimal("8.50"));
        assertThat(detail.get("status")).isEqualTo("Đang thực tập");
        assertThat(detail.get("mentorComment")).isEqualTo("Tốt, cần rà soát kỹ unit test.");

        List<Map<String, Object>> weekly = (List<Map<String, Object>>) detail.get("weeklyTasks");
        assertThat(weekly).hasSize(3);
        assertThat(weekly.get(0).get("count")).isEqualTo(1);
        assertThat(weekly.get(1).get("count")).isEqualTo(0);
        assertThat(weekly.get(2).get("count")).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getUserInternshipDetailReturnsCompletedStatusEvenWithoutFinalScore() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProfileVisibilityService visibility = mock(ProfileVisibilityService.class);

        UUID userId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();

        when(visibility.canViewProfile(userId, userId)).thenReturn(true);
        when(jdbc.queryForList(anyString(), eq(internshipId), eq(userId)))
                .thenReturn(List.of(Map.of(
                        "id", internshipId,
                        "user_id", userId,
                        "batch_id", "1212",
                        "batch_name", "1212",
                        "status", "COMPLETED",
                        "start_date", Date.valueOf(LocalDate.of(2026, 10, 1))
                )));
        when(jdbc.queryForList(anyString(), eq(internshipId))).thenReturn(List.of());
        AssessmentServiceClient assessmentClient = mock(AssessmentServiceClient.class);

        InternshipSyncService syncService = new InternshipSyncService(
                jdbc,
                mock(ExternalRecordRepository.class),
                mock(CandidateProfileRepository.class),
                mock(ExternalMockClient.class),
                assessmentClient,
                new ObjectMapper());
        InternshipController controller = new InternshipController(syncService, visibility);

        var response = controller.getUserInternshipDetail(userId, internshipId, userId, null, null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> detail = response.getBody().data();
        assertThat(detail.get("status")).isEqualTo("Đã hoàn thành");
        assertThat(detail.get("internshipStatus")).isEqualTo("COMPLETED");
    }
}
