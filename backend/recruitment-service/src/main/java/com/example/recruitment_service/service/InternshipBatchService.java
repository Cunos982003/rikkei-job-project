package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.InternshipBatch;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.RecruitmentAuditClient;
import com.example.recruitment_service.repository.InternshipBatchRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class InternshipBatchService {

    private static final Logger log = LoggerFactory.getLogger(InternshipBatchService.class);
    private static final Pattern BATCH_CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{3,64}$");
    private static final int MAX_DURATION_WEEKS = 104;

    private final InternshipBatchRepository batchRepository;
    private final PmBatchClient pmBatchClient;
    private InternshipPlacementRepository placementRepository;
    private InternshipPlacementService placementService;
    private NotificationClient notificationClient;
    private RecruitmentAuditClient recruitmentAuditClient;

    @Autowired(required = false)
    public void setPlacementRepository(InternshipPlacementRepository placementRepository) {
        this.placementRepository = placementRepository;
    }

    @Autowired(required = false)
    public void setPlacementService(InternshipPlacementService placementService) {
        this.placementService = placementService;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setRecruitmentAuditClient(RecruitmentAuditClient recruitmentAuditClient) {
        this.recruitmentAuditClient = recruitmentAuditClient;
    }

    @Autowired
    public InternshipBatchService(
            InternshipBatchRepository batchRepository,
            @Autowired(required = false) PmBatchClient pmBatchClient) {
        this.batchRepository = batchRepository;
        this.pmBatchClient = pmBatchClient;
    }

    public record InternshipBatchDto(
            UUID recordId,
            String id,
            String batchId,
            String batchCode,
            String name,
            LocalDate startDate,
            LocalDate endDate,
            int durationWeeks,
            String status,
            String description,
            Instant createdAt
    ) {
        public static InternshipBatchDto from(InternshipBatch entity) {
            return new InternshipBatchDto(
                    entity.getId(),
                    entity.getBatchCode(),
                    entity.getBatchCode(),
                    entity.getBatchCode(),
                    entity.getName(),
                    entity.getStartDate(),
                    entity.getEndDate(),
                    entity.getDurationWeeks(),
                    entity.getStatus() != null ? entity.getStatus().name() : InternshipBatch.Status.OPEN.name(),
                    entity.getDescription(),
                    entity.getCreatedAt()
            );
        }
    }

    public record CreateBatchRequest(
            String batchCode,
            String name,
            LocalDate startDate,
            LocalDate endDate,
            String status,
            String description
    ) {}

    public record UpdateBatchRequest(
            String name,
            LocalDate startDate,
            LocalDate endDate,
            String status,
            String description
    ) {}

    public record UpdateBatchStatusRequest(String status) {}

    @Transactional(readOnly = true)
    public List<InternshipBatchDto> listAllBatches() {
        List<InternshipBatch> rows = batchRepository.findAllByOrderByStartDateDescCreatedAtDesc();
        if (!rows.isEmpty()) {
            return rows.stream().map(InternshipBatchDto::from).toList();
        }
        return fallbackBatches();
    }

    @Transactional(readOnly = true)
    public List<InternshipBatchDto> listBatches(boolean includeClosed) {
        List<InternshipBatch> rows = includeClosed
                ? batchRepository.findAllByOrderByStartDateDescCreatedAtDesc()
                : batchRepository.findByStatusNotOrderByStartDateDescCreatedAtDesc(InternshipBatch.Status.CLOSED);
        if (!rows.isEmpty()) {
            return rows.stream().map(InternshipBatchDto::from).toList();
        }
        if (!includeClosed && batchRepository.count() > 0) {
            return List.of();
        }
        return fallbackBatches();
    }

    @Transactional
    public InternshipBatchDto createBatch(CreateBatchRequest request, UUID actorId) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu tạo đợt thực tập không hợp lệ");
        }
        String code = normalizeBatchCode(request.batchCode());
        if (!BATCH_CODE_PATTERN.matcher(code).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Mã đợt thực tập chỉ gồm chữ in hoa, số, dấu gạch ngang (-) hoặc gạch dưới (_), từ 3 đến 64 ký tự");
        }
        if (batchRepository.existsByBatchCodeIgnoreCase(code)) {
            throw new ApiException(HttpStatus.CONFLICT, "Mã đợt thực tập " + code + " đã tồn tại");
        }
        String name = normalizeRequiredText(request.name(), "Vui lòng nhập tên đợt thực tập");
        validateDateRange(request.startDate(), request.endDate());
        InternshipBatch.Status status = parseStatus(request.status(), InternshipBatch.Status.OPEN);

        InternshipBatch batch = new InternshipBatch();
        batch.setBatchCode(code);
        batch.setName(name);
        batch.setStartDate(request.startDate());
        batch.setEndDate(request.endDate());
        batch.setStatus(status);
        batch.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        batch.setCreatedBy(actorId);
        InternshipBatch saved = batchRepository.save(batch);
        if (recruitmentAuditClient != null) {
            runAfterCommit(() -> recruitmentAuditClient.recordEvent(
                    "STAFF",
                    actorId,
                    "STAFF_CREATE_INTERNSHIP_BATCH",
                    "INTERNSHIP_BATCH",
                    saved.getId(),
                    Map.of("batchCode", saved.getBatchCode(), "name", saved.getName(),
                            "summary", "Tạo đợt thực tập IOC: " + saved.getBatchCode())));
        }
        return InternshipBatchDto.from(saved);
    }

    @Transactional
    public InternshipBatchDto updateBatch(UUID id, UpdateBatchRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu cập nhật đợt thực tập không hợp lệ");
        }
        InternshipBatch batch = batchRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy đợt thực tập IOC"));
        String name = normalizeRequiredText(request.name(), "Vui lòng nhập tên đợt thực tập");
        validateDateRange(request.startDate(), request.endDate());
        InternshipBatch.Status previousStatus = batch.getStatus();
        batch.setName(name);
        batch.setStartDate(request.startDate());
        batch.setEndDate(request.endDate());
        if (StringUtils.hasText(request.status())) {
            batch.setStatus(parseStatus(request.status(), batch.getStatus()));
        }
        batch.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        InternshipBatch saved = batchRepository.save(batch);
        if (saved.getStatus() != previousStatus
                && (saved.getStatus() == InternshipBatch.Status.IN_PROGRESS
                        || saved.getStatus() == InternshipBatch.Status.CLOSED)) {
            List<InternshipPlacement> notificationTargets = snapshotPlacementsForBatchStatusChange(saved);
            runAfterCommit(() -> notifyBatchStatusChanged(saved, notificationTargets));
            if (saved.getStatus() == InternshipBatch.Status.CLOSED) {
                releasePlacementsForClosedBatch(saved);
            }
        }
        return InternshipBatchDto.from(saved);
    }

    @Transactional
    public InternshipBatchDto updateStatus(UUID id, String statusStr) {
        InternshipBatch batch = batchRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy đợt thực tập IOC"));
        InternshipBatch.Status next = parseStatus(statusStr, null);
        if (next == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái đợt thực tập không hợp lệ (OPEN, IN_PROGRESS, CLOSED)");
        }
        InternshipBatch.Status previousStatus = batch.getStatus();
        batch.setStatus(next);
        InternshipBatch saved = batchRepository.save(batch);
        if (next != previousStatus
                && (next == InternshipBatch.Status.IN_PROGRESS || next == InternshipBatch.Status.CLOSED)) {
            List<InternshipPlacement> notificationTargets = snapshotPlacementsForBatchStatusChange(saved);
            runAfterCommit(() -> notifyBatchStatusChanged(saved, notificationTargets));
            if (next == InternshipBatch.Status.CLOSED) {
                releasePlacementsForClosedBatch(saved);
            }
        }
        return InternshipBatchDto.from(saved);
    }

    private List<InternshipPlacement> snapshotPlacementsForBatchStatusChange(InternshipBatch batch) {
        if (placementRepository == null || batch == null) {
            return List.of();
        }
        List<InternshipPlacement> placed = placementRepository.findByBatchIdAndStatus(
                batch.getBatchCode(), InternshipPlacement.Status.PLACED);
        List<InternshipPlacement> snapshot = new java.util.ArrayList<>();
        if (placed != null) {
            snapshot.addAll(placed);
        }
        if (batch.getStatus() == InternshipBatch.Status.CLOSED) {
            List<InternshipPlacement> completed = placementRepository.findByBatchIdAndStatus(
                    batch.getBatchCode(), InternshipPlacement.Status.COMPLETED);
            if (completed != null) {
                snapshot.addAll(completed);
            }
        }
        return List.copyOf(snapshot);
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void releasePlacementsForClosedBatch(InternshipBatch batch) {
        if (batch == null || placementRepository == null) {
            return;
        }
        List<InternshipPlacement> placed = placementRepository.findByBatchIdAndStatus(
                batch.getBatchCode(), InternshipPlacement.Status.PLACED);
        if (placed == null || placed.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        List<UUID> releasedUserIds = new java.util.ArrayList<>(placed.size());
        for (InternshipPlacement p : placed) {
            p.setStatus(InternshipPlacement.Status.COMPLETED);
            p.setCompletedAt(now);
            placementRepository.save(p);
            if (p.getUserId() != null) {
                releasedUserIds.add(p.getUserId());
            }
        }
        if (placementService != null && !releasedUserIds.isEmpty()) {
            placementService.notifyJobAndProfileReleaseAfterCommit(
                    null,
                    batch.getBatchCode(),
                    releasedUserIds,
                    "COMPLETED",
                    null,
                    "Đợt thực tập IOC " + batch.getBatchCode() + " đã đóng");
        }
    }

    private void notifyBatchStatusChanged(InternshipBatch batch, List<InternshipPlacement> targetPlacements) {
        if (notificationClient == null || batch == null || targetPlacements == null || targetPlacements.isEmpty()) {
            return;
        }
        try {
            boolean isClosed = batch.getStatus() == InternshipBatch.Status.CLOSED;
            String title = isClosed
                    ? "Đợt thực tập IOC đã kết thúc (" + batch.getBatchCode() + ")"
                    : "Đợt thực tập IOC đã bắt đầu (" + batch.getBatchCode() + ")";
            String body = isClosed
                    ? "Đợt thực tập \"" + batch.getName() + "\" (" + batch.getBatchCode()
                            + ") đã được đóng. Vui lòng kiểm tra điểm tổng kết và nhận xét đánh giá."
                    : "Đợt thực tập \"" + batch.getName() + "\" (" + batch.getBatchCode()
                            + ") đã chuyển sang trạng thái Đang diễn ra.";
            String mentorTitle = isClosed
                    ? "Đợt thực tập " + batch.getBatchCode() + " đã kết thúc — nhắc chấm điểm học viên"
                    : title;
            String mentorBody = isClosed
                    ? "Đợt thực tập \"" + batch.getName() + "\" (" + batch.getBatchCode()
                            + ") đã kết thúc. Vui lòng hoàn tất chấm điểm phiếu đánh giá cho các học viên của đợt này."
                    : body;
            String mentorLink = isClosed ? "/mentor/evaluations" : "/mentor/interns";
            Map<String, String> meta = Map.of(
                    "kind", isClosed ? "MENTOR_EVALUATION_REMINDER" : ("IOC_BATCH_STATUS_" + batch.getStatus().name()),
                    "batchId", batch.getBatchCode());
            Set<UUID> notifiedCandidates = new LinkedHashSet<>();
            Set<UUID> notifiedMentors = new LinkedHashSet<>();
            for (InternshipPlacement p : targetPlacements) {
                if (p.getUserId() != null && notifiedCandidates.add(p.getUserId())) {
                    notificationClient.sendNotification(
                            p.getUserId(),
                            "CANDIDATE",
                            "INTERNSHIP_PLACEMENT",
                            title,
                            body,
                            "/profile/internships",
                            meta,
                            "batch-status:" + batch.getBatchCode() + ":" + batch.getStatus().name() + ":cand:" + p.getUserId());
                }
                if (p.getMentorId() != null && notifiedMentors.add(p.getMentorId())) {
                    notificationClient.sendNotification(
                            p.getMentorId(),
                            "MENTOR",
                            "INTERNSHIP_PLACEMENT",
                            mentorTitle,
                            mentorBody,
                            mentorLink,
                            meta,
                            "batch-status:" + batch.getBatchCode() + ":" + batch.getStatus().name() + ":mentor:" + p.getMentorId());
                }
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo đổi trạng thái đợt IOC {}: {}", batch.getBatchCode(), ex.getMessage());
        }
    }

    private List<InternshipBatchDto> fallbackBatches() {
        if (pmBatchClient != null) {
            return pmBatchClient.listBatches().stream()
                    .map(b -> new InternshipBatchDto(
                            null,
                            b.batchId(),
                            b.batchId(),
                            b.batchId(),
                            b.name(),
                            LocalDate.of(2026, 9, 15),
                            LocalDate.of(2026, 12, 7),
                            12,
                            InternshipBatch.Status.OPEN.name(),
                            null,
                            null
                    ))
                    .toList();
        }
        return List.of();
    }

    private static String normalizeBatchCode(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng nhập mã đợt thực tập");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeRequiredText(String raw, String message) {
        if (!StringUtils.hasText(raw)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return raw.trim();
    }

    private static void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng chọn đầy đủ ngày bắt đầu và ngày kết thúc");
        }
        if (endDate.isBefore(startDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
        int weeks = InternshipBatch.calculateDurationWeeks(startDate, endDate);
        if (weeks > MAX_DURATION_WEEKS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thời lượng đợt thực tập không được vượt quá " + MAX_DURATION_WEEKS + " tuần");
        }
    }

    private static InternshipBatch.Status parseStatus(String raw, InternshipBatch.Status defaultStatus) {
        if (!StringUtils.hasText(raw)) {
            return defaultStatus;
        }
        try {
            return InternshipBatch.Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái đợt thực tập không hợp lệ: " + raw);
        }
    }
}
