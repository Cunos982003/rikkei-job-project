package com.example.profileservice.service;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.ExternalMockClient;
import com.example.profileservice.client.RecruitmentPlacementClient;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ExternalRecordRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InternshipUnenrollAndDedupeTest {

    private JdbcTemplate jdbc;
    private InternshipSyncService syncService;

    @BeforeEach
    void setUp() {
        String dbName = "profile_unenroll_test_" + UUID.randomUUID().toString().replace("-", "");
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE internships (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    batch_id VARCHAR(100) NOT NULL,
                    batch_name VARCHAR(200),
                    group_name VARCHAR(200),
                    topic_name VARCHAR(300),
                    mentor_id UUID,
                    mentor_email VARCHAR(200),
                    job_id UUID,
                    job_title VARCHAR(255),
                    company_name VARCHAR(255),
                    source VARCHAR(30) NOT NULL DEFAULT 'PM',
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    removed_at TIMESTAMP WITH TIME ZONE,
                    removal_reason TEXT,
                    start_date DATE,
                    end_date DATE,
                    final_score NUMERIC(5,2),
                    synced_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE(user_id, batch_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE internship_tasks (
                    id UUID PRIMARY KEY,
                    internship_id UUID NOT NULL,
                    title VARCHAR(300) NOT NULL,
                    accepted_score NUMERIC(5,2),
                    accepted_at TIMESTAMP WITH TIME ZONE
                )
                """);
        jdbc.execute("""
                CREATE TABLE portfolio_projects (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    source VARCHAR(20) NOT NULL,
                    source_ref VARCHAR(100) NOT NULL,
                    name VARCHAR(300) NOT NULL,
                    role VARCHAR(300),
                    start_date DATE,
                    end_date DATE,
                    visible BOOLEAN NOT NULL DEFAULT TRUE,
                    sort_order INT NOT NULL DEFAULT 0,
                    internship_id UUID,
                    UNIQUE(user_id, source, source_ref)
                )
                """);
        jdbc.execute("""
                CREATE TABLE mentor_candidate_assignments (
                    id UUID PRIMARY KEY,
                    mentor_id UUID NOT NULL,
                    mentor_email VARCHAR(200) NOT NULL,
                    candidate_user_id UUID NOT NULL,
                    batch_id VARCHAR(100) NOT NULL,
                    job_id UUID,
                    source VARCHAR(30),
                    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                    assigned_by UUID,
                    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
                )
                """);

        syncService = new InternshipSyncService(
                jdbc,
                mock(ExternalRecordRepository.class),
                mock(CandidateProfileRepository.class),
                mock(ExternalMockClient.class),
                mock(AssessmentServiceClient.class),
                new ObjectMapper()
        );
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("SHUTDOWN");
    }

    @Test
    void unenrollHidesPortfolioAndReEnrollRestoresActiveStatus() {
        UUID userId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID job1 = UUID.randomUUID();
        UUID job2 = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        int enrolled = syncService.enrollPrivateJobInternships(new InternshipSyncService.EnrollPrivateJobInternshipsCommand(
                job1, "Java Backend JD1", "Rikkeisoft", "IOC-2026-B1", "Đợt B1", "Nhóm 1", "Đề tài 1",
                mentorId, "mentor1@rikkeijobs.test", LocalDate.of(2026, 9, 15), LocalDate.of(2026, 12, 7), actorId,
                List.of(new InternshipSyncService.EnrollCandidateInput(userId, "c1@test.com", "Nguyen Van A"))
        ));
        assertEquals(1, enrolled);
        assertEquals(1, syncService.getInternshipsWithTasks(userId).size());

        boolean removed = syncService.unenrollPrivateJobInternship(
                new InternshipSyncService.UnenrollPrivateJobInternshipCommand(job1, userId, "IOC-2026-B1", "Vi phạm nội quy"));
        assertTrue(removed);
        assertEquals(0, syncService.getInternshipsWithTasks(userId).size());

        Boolean visibleAfterRemove = jdbc.queryForObject(
                "SELECT visible FROM portfolio_projects WHERE user_id = ? AND source = 'IOC' AND source_ref = 'IOC-2026-B1'",
                Boolean.class, userId);
        assertEquals(Boolean.FALSE, visibleAfterRemove);

        // Re-enroll into another JD in the same batch (allowed after POLICY_VIOLATION)
        int reEnrolled = syncService.enrollPrivateJobInternships(new InternshipSyncService.EnrollPrivateJobInternshipsCommand(
                job2, "Java Backend JD2", "FPT", "IOC-2026-B1", "Đợt B1", "Nhóm 2", "Đề tài 2",
                mentorId, "mentor1@rikkeijobs.test", LocalDate.of(2026, 9, 15), LocalDate.of(2026, 12, 7), actorId,
                List.of(new InternshipSyncService.EnrollCandidateInput(userId, "c1@test.com", "Nguyen Van A"))
        ));
        assertEquals(1, reEnrolled);
        assertEquals(1, syncService.getInternshipsWithTasks(userId).size());

        Boolean visibleAfterReEnroll = jdbc.queryForObject(
                "SELECT visible FROM portfolio_projects WHERE user_id = ? AND source = 'IOC' AND source_ref = 'IOC-2026-B1'",
                Boolean.class, userId);
        assertEquals(Boolean.TRUE, visibleAfterReEnroll);
    }

    @Test
    void updateInternshipStatusMatchesNullJobIdRowByBatchId() {
        UUID userId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        jdbc.update(
                "INSERT INTO internships(id, user_id, batch_id, batch_name, source, status) VALUES (?, ?, ?, ?, 'PM', 'ACTIVE')",
                internshipId, userId, "1212", "Đợt 1212"
        );

        int updated = syncService.updateInternshipStatus(
                new InternshipSyncService.UpdateInternshipStatusCommand(
                        jobId,
                        "1212",
                        List.of(userId),
                        "COMPLETED",
                        actorId,
                        "Hoàn thành thực tập IOC đợt 1212"
                )
        );
        assertEquals(1, updated);

        String status = jdbc.queryForObject("SELECT status FROM internships WHERE id = ?", String.class, internshipId);
        assertEquals("COMPLETED", status);
    }

    @Test
    void syncUserInternshipsReconcilesStaleActiveStatusFromCompletedPlacement() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID internshipId = UUID.randomUUID();

        jdbc.update(
                "INSERT INTO internships(id, user_id, job_id, batch_id, batch_name, source, status) VALUES (?, ?, ?, ?, ?, 'PRIVATE_JD', 'ACTIVE')",
                internshipId, userId, jobId, "1212", "1212"
        );

        RecruitmentPlacementClient placementClient = mock(RecruitmentPlacementClient.class);
        when(placementClient.getCandidatePlacementStatuses(userId)).thenReturn(List.of(
                new RecruitmentPlacementClient.PlacementStatusItem(UUID.randomUUID(), jobId, "1212", "COMPLETED")
        ));
        ReflectionTestUtils.setField(syncService, "recruitmentPlacementClient", placementClient);

        syncService.syncUserInternships(userId);

        String status = jdbc.queryForObject("SELECT status FROM internships WHERE id = ?", String.class, internshipId);
        assertEquals("COMPLETED", status);
    }

    @Test
    void completingInternshipKeepsMentorAssignmentActiveForFinalGrading() {
        UUID userId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        syncService.enrollPrivateJobInternships(new InternshipSyncService.EnrollPrivateJobInternshipsCommand(
                jobId, "Backend IOC", "Rikkeisoft", "IOC-2026-Q4", "Đợt Q4", "Nhóm 1", "Đề tài 1",
                mentorId, "mentor1@rikkeijobs.test", LocalDate.of(2026, 9, 15), LocalDate.of(2026, 12, 7), actorId,
                List.of(new InternshipSyncService.EnrollCandidateInput(userId, "c1@test.com", "Nguyen Van A"))
        ));

        int updated = syncService.updateInternshipStatus(
                new InternshipSyncService.UpdateInternshipStatusCommand(
                        jobId, "IOC-2026-Q4", List.of(userId), "COMPLETED", actorId, "Kết thúc đợt"
                )
        );
        assertEquals(1, updated);

        String assignStatus = jdbc.queryForObject(
                "SELECT status FROM mentor_candidate_assignments WHERE mentor_id = ? AND candidate_user_id = ? AND job_id = ?",
                String.class, mentorId, userId, jobId);
        assertEquals("ACTIVE", assignStatus);
    }
}
