package com.example.notificationservice.service;

import com.example.notificationservice.client.AuditLogClient;
import com.example.notificationservice.client.AuthServiceClient;
import com.example.notificationservice.dto.CreateSystemAnnouncementRequest;
import com.example.notificationservice.dto.PreviewRecipientsResponse;
import com.example.notificationservice.dto.SystemAnnouncementDto;
import com.example.notificationservice.entity.SystemAnnouncement;
import com.example.notificationservice.repository.SystemAnnouncementRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@Slf4j
@Service
public class SystemAnnouncementService {

    private static final Set<String> VALID_ROLES = Set.of("CANDIDATE", "HR", "MENTOR", "STAFF", "ADMIN");
    static final int BROADCAST_PAGE_SIZE = 500;
    private static final int MAX_BROADCAST_PAGES = 1000;
    private static final long STUCK_SENDING_MINUTES = 10L;

    private final SystemAnnouncementRepository announcementRepository;
    private final NotificationService notificationService;
    private final AuditLogClient auditLogClient;
    private final AuthServiceClient authServiceClient;
    private final Executor asyncExecutor;

    public SystemAnnouncementService(SystemAnnouncementRepository announcementRepository) {
        this(announcementRepository, null, null, null, null, Runnable::run);
    }

    @Autowired
    public SystemAnnouncementService(
            SystemAnnouncementRepository announcementRepository,
            NotificationService notificationService,
            NotificationSseService notificationSseService,
            @Autowired(required = false) AuditLogClient auditLogClient,
            @Autowired(required = false) AuthServiceClient authServiceClient,
            @Qualifier("notificationAsyncExecutor") Executor asyncExecutor) {
        this.announcementRepository = announcementRepository;
        this.notificationService = notificationService;
        this.auditLogClient = auditLogClient;
        this.authServiceClient = authServiceClient;
        this.asyncExecutor = asyncExecutor != null ? asyncExecutor : Runnable::run;
    }

    @Transactional
    public SystemAnnouncementDto createAnnouncement(CreateSystemAnnouncementRequest request, UUID createdBy) {
        if (createdBy == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản quản trị");
        }
        String normalizedTargetRoles = normalizeAndValidateTargetRoles(request.targetRoles());

        SystemAnnouncement announcement = SystemAnnouncement.builder()
                .title(request.title().trim())
                .content(request.content().trim())
                .targetRoles(normalizedTargetRoles)
                .createdBy(createdBy)
                .status(SystemAnnouncement.AnnouncementStatus.DRAFT)
                .recipientCount(0)
                .build();

        announcement = announcementRepository.save(announcement);
        log.info("Đã tạo thông báo hệ thống (draft) id={} by={}", announcement.getId(), createdBy);

        return SystemAnnouncementDto.from(announcement);
    }

    @Transactional(readOnly = true)
    public Page<SystemAnnouncementDto> getAllAnnouncements(Pageable pageable) {
        return announcementRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(SystemAnnouncementDto::from);
    }

    @Transactional(readOnly = true)
    public Page<SystemAnnouncementDto> getAnnouncementsByCreator(UUID createdBy, Pageable pageable) {
        return announcementRepository.findByCreatedByOrderByCreatedAtDesc(createdBy, pageable)
                .map(SystemAnnouncementDto::from);
    }

    @Transactional(readOnly = true)
    public Optional<SystemAnnouncementDto> getAnnouncementById(UUID id) {
        return announcementRepository.findById(id).map(SystemAnnouncementDto::from);
    }

    public PreviewRecipientsResponse previewRecipients(String targetRoles) {
        String normalizedRoles = normalizeAndValidateTargetRoles(targetRoles);
        Set<String> roleSet = parseRoles(normalizedRoles);
        if (roleSet.isEmpty()) {
            roleSet = VALID_ROLES;
        }

        if (authServiceClient == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ xác thực không khả dụng");
        }

        Map<String, Long> byRole = new LinkedHashMap<>();
        long total;
        try {
            AuthServiceClient.UserCountResponse response = authServiceClient.getUserCountsByRoles(roleSet);
            if (response == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không nhận được thống kê người nhận từ auth-service");
            }
            if (response.getByRole() != null) {
                byRole.putAll(response.getByRole());
            }
            total = response.getTotal();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Lỗi gọi auth-service getUserCountsByRoles: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối auth-service để thống kê người nhận", ex);
        }

        return PreviewRecipientsResponse.builder()
                .totalRecipients(total)
                .byRole(byRole)
                .build();
    }

    @Transactional
    public SystemAnnouncementDto sendAnnouncement(UUID id, UUID actorId) {
        SystemAnnouncement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo: " + id));

        int updated = announcementRepository.markSendingIfDraft(id, OffsetDateTime.now());
        if (updated == 0) {
            throw new IllegalStateException("Thông báo đã được gửi hoặc đang trong quá trình gửi");
        }

        SystemAnnouncement updatedEntity = announcementRepository.findById(id).orElse(announcement);
        updatedEntity.setStatus(SystemAnnouncement.AnnouncementStatus.SENDING);
        if (updatedEntity.getSentAt() == null) {
            updatedEntity.setSentAt(OffsetDateTime.now());
        }

        scheduleDispatchAfterCommit(updatedEntity, actorId);
        return SystemAnnouncementDto.from(updatedEntity);
    }

    @Transactional
    public SystemAnnouncementDto retryAnnouncement(UUID id, UUID actorId) {
        SystemAnnouncement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo: " + id));

        OffsetDateTime now = OffsetDateTime.now();
        int updated = announcementRepository.markSendingIfRetryable(
                id,
                now.minusMinutes(STUCK_SENDING_MINUTES),
                now);
        if (updated == 0) {
            throw new IllegalStateException("Chỉ có thể gửi lại thông báo ở trạng thái FAILED hoặc bị treo SENDING quá 10 phút");
        }

        SystemAnnouncement updatedEntity = announcementRepository.findById(id).orElse(announcement);
        updatedEntity.setStatus(SystemAnnouncement.AnnouncementStatus.SENDING);
        updatedEntity.setSentAt(now);
        updatedEntity.setCompletedAt(null);
        updatedEntity.setErrorMessage(null);

        scheduleDispatchAfterCommit(updatedEntity, actorId);
        return SystemAnnouncementDto.from(updatedEntity);
    }

    @Scheduled(fixedDelay = 300_000L)
    @Transactional
    public int recoverStuckAnnouncements() {
        OffsetDateTime now = OffsetDateTime.now();
        int recovered = announcementRepository.markStuckSendingAsFailed(
                now.minusMinutes(STUCK_SENDING_MINUTES),
                now,
                "Quá thời gian xử lý phát thông báo (> 10 phút)");
        if (recovered > 0) {
            log.warn("Đã khôi phục {} thông báo hệ thống bị treo ở trạng thái SENDING sang FAILED", recovered);
        }
        return recovered;
    }

    private void scheduleDispatchAfterCommit(SystemAnnouncement entity, UUID actorId) {
        Runnable dispatchTask = () -> CompletableFuture.runAsync(
                () -> sendAnnouncementAsync(entity, actorId),
                asyncExecutor);

        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchTask.run();
                }
            });
        } else {
            dispatchTask.run();
        }
    }

    void sendAnnouncementAsync(SystemAnnouncement announcement, UUID actorId) {
        try {
            String normalizedRoles = normalizeAndValidateTargetRoles(announcement.getTargetRoles());
            Set<String> roleSet = parseRoles(normalizedRoles);
            if (roleSet.isEmpty()) {
                roleSet = VALID_ROLES;
            }

            if (authServiceClient == null) {
                updateAnnouncementFailed(announcement, "AuthServiceClient không khả dụng");
                return;
            }
            if (notificationService == null) {
                updateAnnouncementFailed(announcement, "NotificationService không khả dụng");
                return;
            }

            int sentCount = 0;
            try {
                for (int page = 0; page < MAX_BROADCAST_PAGES; page++) {
                    List<AuthServiceClient.ActiveUserRecipient> batch =
                            authServiceClient.getActiveUsersByRolesPage(roleSet, page, BROADCAST_PAGE_SIZE);
                    if (batch == null || batch.isEmpty()) {
                        break;
                    }
                    sentCount += notificationService.createSystemAnnouncementBatch(
                            announcement.getId(),
                            announcement.getTitle(),
                            announcement.getContent(),
                            batch);
                    if (batch.size() < BROADCAST_PAGE_SIZE) {
                        break;
                    }
                }
            } catch (Exception ex) {
                log.error("Lỗi khi lấy/gửi danh sách user từ auth-service: {}", ex.getMessage());
                updateAnnouncementFailed(announcement, "Lỗi lấy danh sách người nhận: " + ex.getMessage());
                return;
            }

            int totalPersisted = notificationService.countSystemAnnouncementRecipients(announcement.getId());
            int effectiveCount = Math.max(sentCount, totalPersisted);
            updateAnnouncementCompleted(announcement, effectiveCount);

            if (auditLogClient != null) {
                auditLogClient.recordSystemAnnouncementBatchSent(
                        announcement.getId(),
                        actorId != null ? actorId : announcement.getCreatedBy(),
                        announcement.getTitle(),
                        announcement.getTargetRoles(),
                        effectiveCount);
            }
        } catch (Exception ex) {
            log.error("Lỗi không mong muốn khi gửi thông báo id={}: {}", announcement.getId(), ex.getMessage(), ex);
            updateAnnouncementFailed(announcement, ex.getMessage());
        }
    }

    private void updateAnnouncementCompleted(SystemAnnouncement announcement, int sentCount) {
        announcement.setStatus(SystemAnnouncement.AnnouncementStatus.SENT);
        announcement.setCompletedAt(OffsetDateTime.now());
        announcement.setRecipientCount(sentCount);
        announcementRepository.save(announcement);
        log.info("Đã gửi thông báo id={} cho {} người nhận", announcement.getId(), sentCount);
    }

    private void updateAnnouncementFailed(SystemAnnouncement announcement, String error) {
        announcement.setStatus(SystemAnnouncement.AnnouncementStatus.FAILED);
        announcement.setCompletedAt(OffsetDateTime.now());
        announcement.setErrorMessage(error);
        announcementRepository.save(announcement);
        log.error("Gửi thông báo id={} thất bại: {}", announcement.getId(), error);
    }

    private String normalizeAndValidateTargetRoles(String targetRoles) {
        if (targetRoles == null || targetRoles.isBlank()) {
            return "";
        }
        List<String> normalized = Arrays.stream(targetRoles.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        for (String role : normalized) {
            if (!VALID_ROLES.contains(role)) {
                throw new IllegalArgumentException("Vai trò nhận thông báo không hợp lệ: " + role);
            }
        }
        return String.join(",", normalized);
    }

    private Set<String> parseRoles(String targetRoles) {
        if (targetRoles == null || targetRoles.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(targetRoles.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }
}
