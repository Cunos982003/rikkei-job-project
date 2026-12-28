package com.example.notificationservice;

import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.NotificationDto;
import com.example.notificationservice.enums.NotificationType;
import com.example.notificationservice.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class NotificationServiceTest {

    @Autowired
    private NotificationService notificationService;

    private static final String TEST_USER_ID = "test-cand-001";

    @BeforeEach
    void setUp() {
        // Tạo một thông báo mẫu cho mỗi test
        CreateNotificationRequest req = CreateNotificationRequest.builder()
                .userId(TEST_USER_ID)
                .recipientRole("CANDIDATE")
                .type(NotificationType.OFFER_RECEIVED)
                .title("Thư mời nhận việc kiểm thử")
                .body("Chúc mừng bạn đã nhận được offer làm việc.")
                .actionUrl("/candidate/offers")
                .build();
        notificationService.createNotification(req);
    }

    @Test
    @DisplayName("Lấy danh sách thông báo của người dùng phân trang thành công")
    void testGetMyNotifications() {
        PageResponse<NotificationDto> page = notificationService.getMyNotifications(TEST_USER_ID, false, 0, 10);
        assertNotNull(page);
        assertFalse(page.items().isEmpty());
        assertTrue(page.pagination().totalElements() >= 1);
    }

    @Test
    @DisplayName("Lấy số lượng thông báo chưa đọc chính xác")
    void testGetUnreadCount() {
        Map<String, Object> countData = notificationService.getUnreadCount(TEST_USER_ID);
        assertNotNull(countData);
        long unreadCount = (long) countData.get("unreadCount");
        assertTrue(unreadCount >= 1);
    }

    @Test
    @DisplayName("Đánh dấu 1 thông báo là đã đọc thành công")
    void testMarkAsRead() {
        PageResponse<NotificationDto> page = notificationService.getMyNotifications(TEST_USER_ID, true, 0, 1);
        assertFalse(page.items().isEmpty());
        NotificationDto item = page.items().get(0);

        NotificationDto readItem = notificationService.markAsRead(TEST_USER_ID, item.id());
        assertTrue(readItem.isRead());
        assertNotNull(readItem.readAt());
    }

    @Test
    @DisplayName("Đánh dấu tất cả thông báo của người dùng là đã đọc")
    void testMarkAllAsRead() {
        Map<String, Object> result = notificationService.markAllAsRead(TEST_USER_ID);
        assertNotNull(result);

        Map<String, Object> unreadData = notificationService.getUnreadCount(TEST_USER_ID);
        assertEquals(0L, unreadData.get("unreadCount"));
    }

    @Test
    @DisplayName("Xóa thông báo thành công")
    void testDeleteNotification() {
        PageResponse<NotificationDto> page = notificationService.getMyNotifications(TEST_USER_ID, false, 0, 10);
        assertFalse(page.items().isEmpty());
        NotificationDto item = page.items().get(0);

        assertDoesNotThrow(() -> notificationService.deleteNotification(TEST_USER_ID, item.id()));
    }

    @Test
    @DisplayName("Tạo và đọc thông báo CONTACT_REQUEST_SUBMITTED cho ứng viên thành công")
    void testCreateAndFetchContactRequestSubmittedForCandidate() {
        String candidateId = UUID.randomUUID().toString();
        UUID reqId = UUID.randomUUID();
        CreateNotificationRequest req = CreateNotificationRequest.builder()
                .userId(candidateId)
                .recipientRole("CANDIDATE")
                .type(NotificationType.CONTACT_REQUEST_SUBMITTED)
                .title("Doanh nghiệp muốn xem thông tin liên hệ của bạn")
                .body("Rikkeisoft vừa gửi yêu cầu xem Email và Số điện thoại của bạn.")
                .actionUrl("/candidate/contact-requests")
                .metadata("{\"kind\":\"CONTACT_REQUEST_SUBMITTED\",\"requestId\":\"" + reqId + "\"}")
                .idempotencyKey("contact-req-new:" + reqId + ":" + candidateId)
                .build();

        NotificationDto created = notificationService.createNotification(req);
        assertEquals(NotificationType.CONTACT_REQUEST_SUBMITTED, created.type());
        assertEquals("/candidate/contact-requests", created.actionUrl());

        PageResponse<NotificationDto> list = notificationService.getMyNotifications(candidateId, false, 0, 10);
        assertEquals(1, list.items().size());
        assertEquals(NotificationType.CONTACT_REQUEST_SUBMITTED, list.items().get(0).type());
        assertEquals(1L, notificationService.getUnreadCount(candidateId).get("unreadCount"));
    }

    @Test
    @DisplayName("Chống tạo trùng thông báo khi có cùng idempotencyKey cho cùng user")
    void testCreateNotificationIdempotency() {
        String userId = "test-idem-user-001";
        String idemKey = "offer-received:12345";

        CreateNotificationRequest req = CreateNotificationRequest.builder()
                .userId(userId)
                .recipientRole("CANDIDATE")
                .type(NotificationType.OFFER_RECEIVED)
                .title("Nhận offer mới")
                .body("Bạn có offer mới")
                .actionUrl("/candidate/offers")
                .idempotencyKey(idemKey)
                .build();

        NotificationDto first = notificationService.createNotification(req);
        NotificationDto second = notificationService.createNotification(req);

        assertEquals(first.id(), second.id());
        PageResponse<NotificationDto> page = notificationService.getMyNotifications(userId, false, 0, 10);
        assertEquals(1, page.pagination().totalElements());
    }

    @Test
    @DisplayName("Tự động đánh dấu đã đọc các thông báo khớp ngữ cảnh trang đang mở (kể cả metadata jobId)")
    void testMarkReadByContextMarksMatchingAndPreservesOthers() {
        String staffUserId = "staff-auto-read-001";
        String jobA = "3cf818f3-9890-48df-b257-645fa18d1327";
        String jobB = "88888888-9890-48df-b257-645fa18d1327";

        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.JOB_REVIEWED)
                .title("Có tin tuyển dụng mới chờ duyệt (A)")
                .body("Job A chờ duyệt")
                .actionUrl("/staff/jobs")
                .metadata("{\"kind\":\"JOB_PENDING_REVIEW\",\"jobId\":\"" + jobA + "\"}")
                .build());

        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.JOB_REVIEWED)
                .title("HR đã chỉnh sửa JD Nội bộ (A)")
                .body("HR cập nhật Job A")
                .actionUrl("/staff/jobs/" + jobA)
                .build());

        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.JOB_REVIEWED)
                .title("Có tin tuyển dụng mới chờ duyệt (B)")
                .body("Job B chờ duyệt")
                .actionUrl("/staff/jobs")
                .metadata("{\"kind\":\"JOB_PENDING_REVIEW\",\"jobId\":\"" + jobB + "\"}")
                .build());

        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.SYSTEM_ANNOUNCEMENT)
                .title("Thông báo bảo trì hệ thống")
                .body("Không có actionUrl")
                .build());

        Map<String, Object> result = notificationService.markReadByContext(staffUserId, "/staff/jobs/" + jobA, "");
        assertEquals(2, result.get("updatedCount"));
        assertEquals(2L, result.get("unreadCount"));

        // Verify exact remaining unread count in DB
        assertEquals(2L, notificationService.getUnreadCount(staffUserId).get("unreadCount"));
    }

    @Test
    @DisplayName("NOTI-06: markReadByContext xử lý phân trang khi có > 205 thông báo chưa đọc và đếm remaining chính xác")
    void testMarkReadByContextPaginatedAcrossMoreThan200Unread() {
        String staffUserId = "staff-paged-context-001";
        String targetJobId = "44444444-9890-48df-b257-645fa18d1327";

        for (int i = 0; i < 205; i++) {
            notificationService.createNotification(CreateNotificationRequest.builder()
                    .userId(staffUserId)
                    .recipientRole("STAFF")
                    .type(NotificationType.JOB_REVIEWED)
                    .title("Thông báo công việc #" + i)
                    .body("Chi tiết khác #" + i)
                    .actionUrl("/staff/jobs/99999999-0000-0000-0000-" + String.format("%012d", i))
                    .build());
        }
        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.JOB_REVIEWED)
                .title("Tin đích cần đánh dấu")
                .body("Khớp job hiện tại")
                .actionUrl("/staff/jobs/" + targetJobId)
                .build());
        notificationService.createNotification(CreateNotificationRequest.builder()
                .userId(staffUserId)
                .recipientRole("STAFF")
                .type(NotificationType.SYSTEM_ANNOUNCEMENT)
                .title("System notice without URL")
                .body("Should stay unread")
                .build());

        Map<String, Object> result = notificationService.markReadByContext(staffUserId, "/staff/jobs/" + targetJobId, "");
        assertEquals(1, result.get("updatedCount"));
        assertEquals(206L, result.get("unreadCount"));
        assertEquals(206L, notificationService.getUnreadCount(staffUserId).get("unreadCount"));
    }

    @Test
    @DisplayName("NOTI-03: createSystemAnnouncementBatch kiểm tra idempotency theo từng user và bỏ qua bản ghi trùng")
    void testCreateSystemAnnouncementBatchDeduplicatesPerUser() {
        java.util.UUID announcementId = java.util.UUID.randomUUID();
        var recipients = java.util.List.of(
                new com.example.notificationservice.client.AuthServiceClient.ActiveUserRecipient("batch-u1", "HR"),
                new com.example.notificationservice.client.AuthServiceClient.ActiveUserRecipient("batch-u2", "CANDIDATE"));

        int firstInserted = notificationService.createSystemAnnouncementBatch(
                announcementId, "Thông báo mới", "Nội dung chi tiết", recipients);
        int secondInserted = notificationService.createSystemAnnouncementBatch(
                announcementId, "Thông báo mới", "Nội dung chi tiết", recipients);

        assertEquals(2, firstInserted);
        assertEquals(0, secondInserted);
    }
}
