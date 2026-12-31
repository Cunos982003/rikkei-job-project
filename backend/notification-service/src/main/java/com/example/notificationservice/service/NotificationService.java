package com.example.notificationservice.service;

import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.NotificationDto;
import com.example.notificationservice.entity.Notification;
import com.example.notificationservice.client.AuditLogClient;
import com.example.notificationservice.enums.NotificationType;
import com.example.notificationservice.repository.NotificationRepository;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Slf4j
@Service
public class NotificationService {

    private static final int CONTEXT_READ_PAGE_SIZE = 200;
    private static final int CONTEXT_READ_MAX_PAGES = 5;

    private final NotificationRepository notificationRepository;
    private final NotificationSseService notificationSseService;
    private final AuditLogClient auditLogClient;
    private Executor notificationAsyncExecutor;

    @Autowired(required = false)
    public void setNotificationAsyncExecutor(
            @Qualifier("notificationAsyncExecutor") Executor notificationAsyncExecutor) {
        this.notificationAsyncExecutor = notificationAsyncExecutor;
    }

    public NotificationService(NotificationRepository notificationRepository) {
        this(notificationRepository, null, null);
    }

    @Autowired
    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationSseService notificationSseService,
            @Autowired(required = false) AuditLogClient auditLogClient) {
        this.notificationRepository = notificationRepository;
        this.notificationSseService = notificationSseService;
        this.auditLogClient = auditLogClient;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationDto> getMyNotifications(String userId, boolean unreadOnly, int page, int size) {
        int validPage = Math.max(0, page);
        int validSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(validPage, validSize);

        Page<Notification> notificationPage;
        if (unreadOnly) {
            notificationPage = notificationRepository.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId, pageable);
        } else {
            notificationPage = notificationRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable);
        }

        return PageResponse.from(notificationPage, NotificationDto::from);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getUnreadCount(String userId) {
        long unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(userId);
        return Map.of("unreadCount", unreadCount);
    }

    @Transactional
    public NotificationDto markAsRead(String userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo hoặc bạn không có quyền truy cập"));

        notification.markAsRead();
        notification = notificationRepository.save(notification);
        return NotificationDto.from(notification);
    }

    @Transactional
    public Map<String, Object> markAllAsRead(String userId) {
        int updated = notificationRepository.markAllAsRead(userId, OffsetDateTime.now());
        log.info("Đã đánh dấu đã đọc {} thông báo cho user {}", updated, userId);
        return Map.of("updatedCount", updated);
    }

    @Transactional
    public Map<String, Object> markReadByContext(String userId, String path, String search) {
        long totalUnread = notificationRepository.countByUserIdAndReadAtIsNull(userId);
        if (totalUnread == 0 || !NotificationContextMatcher.isTrackablePath(path)) {
            return Map.of("updatedCount", 0, "unreadCount", totalUnread);
        }

        List<UUID> matchedIds = new ArrayList<>();
        for (int pageIndex = 0; pageIndex < CONTEXT_READ_MAX_PAGES; pageIndex++) {
            Page<Notification> pageResult = notificationRepository
                    .findByUserIdAndReadAtIsNullAndActionUrlIsNotNullOrderByCreatedAtDesc(
                            userId,
                            PageRequest.of(pageIndex, CONTEXT_READ_PAGE_SIZE));
            for (Notification item : pageResult.getContent()) {
                if (NotificationContextMatcher.matches(item, path, search)) {
                    matchedIds.add(item.getId());
                }
            }
            if (!pageResult.hasNext()) {
                break;
            }
        }

        if (matchedIds.isEmpty()) {
            return Map.of("updatedCount", 0, "unreadCount", totalUnread);
        }

        int updated = notificationRepository.markAsReadByIds(userId, matchedIds, OffsetDateTime.now());
        long remaining = Math.max(0L, totalUnread - updated);
        if (updated > 0) {
            log.info("Tự động đánh dấu đã đọc {} thông báo theo ngữ cảnh route '{}' cho user {}", updated, path, userId);
        }
        return Map.of("updatedCount", updated, "unreadCount", remaining);
    }

    @Transactional
    public void deleteNotification(String userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo hoặc bạn không có quyền xóa"));

        notificationRepository.delete(notification);
    }

    public NotificationDto createNotification(CreateNotificationRequest request) {
        String normalizedKey = normalizeIdempotencyKey(request.idempotencyKey());
        if (normalizedKey != null) {
            var existing = notificationRepository.findByUserIdAndIdempotencyKey(request.userId(), normalizedKey);
            if (existing.isPresent()) {
                log.debug("Bỏ qua thông báo trùng idempotencyKey={} cho user={}", normalizedKey, request.userId());
                return NotificationDto.from(existing.get());
            }
        }

        Notification notification = Notification.builder()
                .userId(request.userId())
                .recipientRole(request.recipientRole())
                .type(request.type())
                .title(request.title())
                .body(request.body())
                .actionUrl(request.actionUrl())
                .metadata(request.metadata())
                .idempotencyKey(normalizedKey)
                .build();

        try {
            notification = notificationRepository.saveAndFlush(notification);
        } catch (DataIntegrityViolationException ex) {
            if (normalizedKey != null) {
                var existing = notificationRepository.findByUserIdAndIdempotencyKey(request.userId(), normalizedKey);
                if (existing.isPresent()) {
                    return NotificationDto.from(existing.get());
                }
            }
            throw ex;
        }

        log.info("Đã tạo thông báo mới [type={}, user={}]", request.type(), request.userId());
        if (auditLogClient != null && request.type() == NotificationType.SYSTEM_ANNOUNCEMENT) {
            final UUID notificationId = notification.getId();
            final String recipientUserId = notification.getUserId();
            final String notificationTitle = notification.getTitle();
            final String recipientRole = notification.getRecipientRole();
            final Map<String, String> mdcSnapshot = MDC.getCopyOfContextMap();
            Runnable auditTask = () -> {
                Map<String, String> previous = MDC.getCopyOfContextMap();
                try {
                    if (mdcSnapshot != null) {
                        MDC.setContextMap(mdcSnapshot);
                    } else {
                        MDC.clear();
                    }
                    auditLogClient.recordSystemAnnouncementSent(
                            notificationId, recipientUserId, notificationTitle, recipientRole);
                } finally {
                    if (previous != null) {
                        MDC.setContextMap(previous);
                    } else {
                        MDC.clear();
                    }
                }
            };
            if (notificationAsyncExecutor != null) {
                CompletableFuture.runAsync(auditTask, notificationAsyncExecutor);
            } else {
                auditTask.run();
            }
        }
        NotificationDto dto = NotificationDto.from(notification);
        if (notificationSseService != null) {
            notificationSseService.sendNotificationEvent(notification.getUserId(), dto);
        }
        return dto;
    }

    public List<NotificationDto> createNotificationsBatch(List<CreateNotificationRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        List<NotificationDto> created = new ArrayList<>(requests.size());
        for (CreateNotificationRequest req : requests) {
            if (req == null
                    || req.userId() == null || req.userId().isBlank()
                    || req.type() == null
                    || req.title() == null || req.title().isBlank()
                    || req.body() == null || req.body().isBlank()) {
                continue;
            }
            try {
                created.add(createNotification(req));
            } catch (Exception ex) {
                log.warn("Bỏ qua thông báo lỗi trong batch (userId={}, type={}): {}",
                        req.userId(), req.type(), ex.getMessage());
            }
        }
        return created;
    }

    public int countSystemAnnouncementRecipients(UUID announcementId) {
        if (announcementId == null) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE,
                notificationRepository.countByIdempotencyKeyStartingWith("announcement-" + announcementId + "-"));
    }

    public int createSystemAnnouncementBatch(
            UUID announcementId,
            String title,
            String content,
            List<com.example.notificationservice.client.AuthServiceClient.ActiveUserRecipient> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return 0;
        }
        int chunkSize = 500;
        int insertedCount = 0;
        String keyPrefix = "announcement-" + announcementId + "-";

        for (int start = 0; start < recipients.size(); start += chunkSize) {
            List<com.example.notificationservice.client.AuthServiceClient.ActiveUserRecipient> chunk =
                    recipients.subList(start, Math.min(start + chunkSize, recipients.size()));
            List<String> chunkUserIds = chunk.stream()
                    .map(com.example.notificationservice.client.AuthServiceClient.ActiveUserRecipient::userId)
                    .filter(uid -> uid != null && !uid.isBlank())
                    .distinct()
                    .toList();
            List<String> chunkKeys = chunk.stream()
                    .map(r -> keyPrefix + r.userId())
                    .toList();
            Set<String> existingKeys = chunkUserIds.isEmpty()
                    ? Set.of()
                    : new HashSet<>(notificationRepository.findExistingIdempotencyKeysForUsers(chunkUserIds, chunkKeys));

            List<Notification> toInsert = new ArrayList<>();
            for (var recipient : chunk) {
                if (recipient.userId() == null || recipient.userId().isBlank()) {
                    continue;
                }
                String key = keyPrefix + recipient.userId();
                if (existingKeys.contains(key)) {
                    continue;
                }
                existingKeys.add(key);
                toInsert.add(Notification.builder()
                        .userId(recipient.userId())
                        .recipientRole(recipient.role() != null && !recipient.role().isBlank() ? recipient.role() : "CANDIDATE")
                        .type(NotificationType.SYSTEM_ANNOUNCEMENT)
                        .title(title)
                        .body(content)
                        .idempotencyKey(key)
                        .build());
            }

            if (toInsert.isEmpty()) {
                continue;
            }

            List<Notification> saved;
            try {
                saved = notificationRepository.saveAllAndFlush(toInsert);
            } catch (DataIntegrityViolationException ex) {
                saved = new ArrayList<>();
                for (Notification item : toInsert) {
                    try {
                        saved.add(notificationRepository.saveAndFlush(item));
                    } catch (DataIntegrityViolationException duplicate) {
                        log.debug("Bỏ qua notification trùng idempotencyKey={}", item.getIdempotencyKey());
                    }
                }
            }

            insertedCount += saved.size();
            if (notificationSseService != null) {
                for (Notification item : saved) {
                    notificationSseService.sendNotificationEvent(item.getUserId(), NotificationDto.from(item));
                }
            }
        }
        return insertedCount;
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null) {
            return null;
        }
        String trimmed = key.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
