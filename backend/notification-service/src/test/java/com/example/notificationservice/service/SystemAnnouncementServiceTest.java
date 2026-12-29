package com.example.notificationservice.service;

import com.example.notificationservice.client.AuditLogClient;
import com.example.notificationservice.client.AuthServiceClient;
import com.example.notificationservice.dto.CreateSystemAnnouncementRequest;
import com.example.notificationservice.dto.PreviewRecipientsResponse;
import com.example.notificationservice.dto.SystemAnnouncementDto;
import com.example.notificationservice.entity.SystemAnnouncement;
import com.example.notificationservice.repository.SystemAnnouncementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SystemAnnouncementServiceTest {

    private SystemAnnouncementRepository announcementRepository;
    private NotificationService notificationService;
    private AuditLogClient auditLogClient;
    private AuthServiceClient authServiceClient;
    private SystemAnnouncementService service;

    @BeforeEach
    void setUp() {
        announcementRepository = mock(SystemAnnouncementRepository.class);
        notificationService = mock(NotificationService.class);
        auditLogClient = mock(AuditLogClient.class);
        authServiceClient = mock(AuthServiceClient.class);
        service = new SystemAnnouncementService(
                announcementRepository,
                notificationService,
                null,
                auditLogClient,
                authServiceClient,
                Runnable::run);
    }

    @Test
    void createAnnouncement_rejectsInvalidRole() {
        UUID adminId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () ->
                service.createAnnouncement(new CreateSystemAnnouncementRequest("Tiêu đề", "Nội dung", "INVALID_ROLE"), adminId));
    }

    @Test
    void previewRecipients_returnsCountsFromAuthService() {
        when(authServiceClient.getUserCountsByRoles(Set.of("HR", "CANDIDATE")))
                .thenReturn(AuthServiceClient.UserCountResponse.builder()
                        .total(12L)
                        .byRole(Map.of("HR", 2L, "CANDIDATE", 10L))
                        .build());

        PreviewRecipientsResponse preview = service.previewRecipients("hr, candidate, hr");
        assertEquals(12L, preview.totalRecipients());
        assertEquals(2L, preview.byRole().get("HR"));
        assertEquals(10L, preview.byRole().get("CANDIDATE"));
    }

    @Test
    void previewRecipients_throws503WhenAuthServiceFailsInsteadOfReturningZero() {
        when(authServiceClient.getUserCountsByRoles(Set.of("HR")))
                .thenThrow(new RuntimeException("auth-service down"));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.previewRecipients("HR"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
    }

    @Test
    void sendAnnouncement_preventsDuplicates_batchesNotifications_andLogsAudit() {
        UUID id = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        SystemAnnouncement entity = SystemAnnouncement.builder()
                .id(id)
                .title("Bảo trì hệ thống")
                .content("Bảo trì lúc 23:00")
                .targetRoles("HR,STAFF")
                .createdBy(adminId)
                .status(SystemAnnouncement.AnnouncementStatus.DRAFT)
                .recipientCount(0)
                .build();

        when(announcementRepository.findById(id)).thenReturn(Optional.of(entity));
        when(announcementRepository.markSendingIfDraft(eq(id), any())).thenReturn(1).thenReturn(0);
        when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        List<AuthServiceClient.ActiveUserRecipient> recipients = List.of(
                new AuthServiceClient.ActiveUserRecipient("u-hr-1", "HR"),
                new AuthServiceClient.ActiveUserRecipient("u-staff-1", "STAFF"));
        when(authServiceClient.getActiveUsersByRolesPage(Set.of("HR", "STAFF"), 0, 500)).thenReturn(recipients);
        when(notificationService.createSystemAnnouncementBatch(eq(id), eq("Bảo trì hệ thống"), eq("Bảo trì lúc 23:00"), eq(recipients)))
                .thenReturn(2);

        SystemAnnouncementDto first = service.sendAnnouncement(id, adminId);
        assertEquals("SENT", first.status());
        assertEquals(2, first.recipientCount());
        verify(notificationService, times(1)).createSystemAnnouncementBatch(id, "Bảo trì hệ thống", "Bảo trì lúc 23:00", recipients);
        verify(auditLogClient, times(1)).recordSystemAnnouncementBatchSent(id, adminId, "Bảo trì hệ thống", "HR,STAFF", 2);

        // Duplicate send attempt -> blocked with IllegalStateException
        assertThrows(IllegalStateException.class, () -> service.sendAnnouncement(id, adminId));
        verify(notificationService, times(1)).createSystemAnnouncementBatch(any(), any(), any(), any());
    }

    @Test
    void sendAnnouncement_streamsMultiplePagesWithoutUnboundedFetch_andSupportsRetryAndStuckRecovery() {
        UUID id = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        SystemAnnouncement failedEntity = SystemAnnouncement.builder()
                .id(id)
                .title("Cập nhật hệ thống")
                .content("Chi tiết cập nhật")
                .targetRoles("CANDIDATE")
                .createdBy(adminId)
                .status(SystemAnnouncement.AnnouncementStatus.FAILED)
                .recipientCount(0)
                .build();

        List<AuthServiceClient.ActiveUserRecipient> page0 = java.util.stream.IntStream.range(0, 500)
                .mapToObj(i -> new AuthServiceClient.ActiveUserRecipient("u-" + i, "CANDIDATE"))
                .toList();
        List<AuthServiceClient.ActiveUserRecipient> page1 = List.of(
                new AuthServiceClient.ActiveUserRecipient("u-500", "CANDIDATE"),
                new AuthServiceClient.ActiveUserRecipient("u-501", "CANDIDATE"));

        when(announcementRepository.findById(id)).thenReturn(Optional.of(failedEntity));
        when(announcementRepository.markSendingIfRetryable(eq(id), any(), any())).thenReturn(1);
        when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(authServiceClient.getActiveUsersByRolesPage(Set.of("CANDIDATE"), 0, 500)).thenReturn(page0);
        when(authServiceClient.getActiveUsersByRolesPage(Set.of("CANDIDATE"), 1, 500)).thenReturn(page1);
        when(notificationService.createSystemAnnouncementBatch(eq(id), anyString(), anyString(), eq(page0))).thenReturn(500);
        when(notificationService.createSystemAnnouncementBatch(eq(id), anyString(), anyString(), eq(page1))).thenReturn(2);

        SystemAnnouncementDto retried = service.retryAnnouncement(id, adminId);
        assertEquals("SENT", retried.status());
        assertEquals(502, retried.recipientCount());
        verify(authServiceClient).getActiveUsersByRolesPage(Set.of("CANDIDATE"), 0, 500);
        verify(authServiceClient).getActiveUsersByRolesPage(Set.of("CANDIDATE"), 1, 500);

        when(announcementRepository.markStuckSendingAsFailed(any(), any(), anyString())).thenReturn(3);
        assertEquals(3, service.recoverStuckAnnouncements());
    }

    @Test
    void retryAnnouncement_preservesCumulativeCountFromPreviousPartialSend() {
        UUID id = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        SystemAnnouncement failedEntity = SystemAnnouncement.builder()
                .id(id)
                .title("Nhắc nhở")
                .content("Chi tiết")
                .targetRoles("HR")
                .createdBy(adminId)
                .status(SystemAnnouncement.AnnouncementStatus.FAILED)
                .recipientCount(0)
                .build();

        List<AuthServiceClient.ActiveUserRecipient> page = List.of(
                new AuthServiceClient.ActiveUserRecipient("u-1", "HR"),
                new AuthServiceClient.ActiveUserRecipient("u-2", "HR"),
                new AuthServiceClient.ActiveUserRecipient("u-3", "HR"));

        when(announcementRepository.findById(id)).thenReturn(Optional.of(failedEntity));
        when(announcementRepository.markSendingIfRetryable(eq(id), any(), any())).thenReturn(1);
        when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(authServiceClient.getActiveUsersByRolesPage(Set.of("HR"), 0, 500)).thenReturn(page);
        when(notificationService.createSystemAnnouncementBatch(eq(id), anyString(), anyString(), eq(page))).thenReturn(1);
        when(notificationService.countSystemAnnouncementRecipients(id)).thenReturn(3);

        SystemAnnouncementDto retried = service.retryAnnouncement(id, adminId);
        assertEquals("SENT", retried.status());
        assertEquals(3, retried.recipientCount());
    }
}
