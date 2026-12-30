package com.example.recruitment_service.service;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitment_service.dto.InterviewRecordingResponse;
import com.example.recruitment_service.dto.InterviewRecordingVersionResponse;
import com.example.recruitment_service.entity.InterviewRecording;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.repository.InterviewRecordingRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.example.recruitment_service.security.UserPrincipal;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class InterviewRecordingService {
    private static final long CHUNK_SIZE = 2L * 1024L * 1024L;
    private static final int MAX_SEGMENT_INDEX = 2000;
    private static final long MAX_SEGMENT_BYTES = 200L * 1024L * 1024L;
    private static final long MAX_TOTAL_RECORDING_BYTES = 2L * 1024L * 1024L * 1024L;
    private static final long FFMPEG_TIMEOUT_MINUTES = 20L;
    private static final long MP4_DOWNLOAD_WAIT_SECONDS = 20L;
    private static final long MIN_USABLE_DISK_BYTES = 100L * 1024L * 1024L;
    private static final long WARN_USABLE_DISK_BYTES = 2L * 1024L * 1024L * 1024L;
    private static final Duration TMP_RETENTION = Duration.ofDays(7);
    private static final Duration DOWNLOADED_RECORDING_RETENTION = Duration.ofDays(30);
    private static final Set<String> WEBM_VIDEO_CODECS = Set.of("vp8", "vp9", "av1");
    private static final Set<String> WEBM_AUDIO_CODECS = Set.of("opus", "vorbis");

    private final InterviewScheduleRepository scheduleRepository;
    private final InterviewRecordingRepository recordingRepository;
    private final InterviewRoomTokenService tokenService;
    private final Path recordingRoot;
    private final String ffmpegPath;
    private final Clock clock;
    private final boolean asyncFinalize;
    private NotificationClient notificationClient;
    private AuthHrClient authHrClient;
    private JobServiceClient jobServiceClient;
    private TransactionTemplate txTemplate;

    private int ffmpegThreads = 1;

    @Autowired(required = false)
    public void setFfmpegThreads(@Value("${app.recording.ffmpeg-threads:1}") int ffmpegThreads) {
        this.ffmpegThreads = Math.max(1, ffmpegThreads);
    }

    @Autowired(required = false)
    public void setJobServiceClient(JobServiceClient jobServiceClient) {
        this.jobServiceClient = jobServiceClient;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setAuthHrClient(AuthHrClient authHrClient) {
        this.authHrClient = authHrClient;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.txTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }
    private final ExecutorService mergeExecutor = io.opentelemetry.context.Context.taskWrapping(
            Executors.newFixedThreadPool(1, runnable -> {
                Thread t = new Thread(runnable, "interview-recording-merge");
                t.setDaemon(true);
                return t;
            }));
    private final ExecutorService mp4ConvertExecutor = io.opentelemetry.context.Context.taskWrapping(
            Executors.newFixedThreadPool(1, runnable -> {
                Thread t = new Thread(runnable, "interview-recording-mp4-convert");
                t.setDaemon(true);
                return t;
            }));
    private final ConcurrentHashMap<Path, CompletableFuture<Path>> pendingMp4Conversions = new ConcurrentHashMap<>();

    @Autowired
    public InterviewRecordingService(
            InterviewScheduleRepository scheduleRepository,
            InterviewRecordingRepository recordingRepository,
            InterviewRoomTokenService tokenService,
            @Value("${app.interview.recording-directory:uploads/recruitments/recordings}") String recordingDir,
            @Value("${app.interview.ffmpeg-path:ffmpeg}") String ffmpegPath,
            Clock clock) {
        this(scheduleRepository, recordingRepository, tokenService, recordingDir, ffmpegPath, clock, true);
    }

    public InterviewRecordingService(
            InterviewScheduleRepository scheduleRepository,
            String recordingDir,
            String ffmpegPath,
            Clock clock) {
        this(scheduleRepository, null, null, recordingDir, ffmpegPath, clock, false);
    }

    private InterviewRecordingService(
            InterviewScheduleRepository scheduleRepository,
            InterviewRecordingRepository recordingRepository,
            InterviewRoomTokenService tokenService,
            String recordingDir,
            String ffmpegPath,
            Clock clock,
            boolean asyncFinalize) {
        this.scheduleRepository = scheduleRepository;
        this.recordingRepository = recordingRepository;
        this.tokenService = tokenService;
        this.recordingRoot = Path.of(recordingDir).toAbsolutePath().normalize();
        this.ffmpegPath = StringUtils.hasText(ffmpegPath) ? ffmpegPath.trim() : "ffmpeg";
        this.clock = clock;
        this.asyncFinalize = asyncFinalize;
    }

    @PreDestroy
    public void shutdownExecutor() {
        mergeExecutor.shutdownNow();
        mp4ConvertExecutor.shutdownNow();
    }

    void shutdownAndAwaitExecutorsForTest() {
        mergeExecutor.shutdownNow();
        mp4ConvertExecutor.shutdownNow();
        try {
            mergeExecutor.awaitTermination(5, TimeUnit.SECONDS);
            mp4ConvertExecutor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverStaleProcessingRecordings() {
        if (!asyncFinalize) {
            return;
        }
        try {
            List<InterviewSchedule> stuck = scheduleRepository.findByRecordingStatus(InterviewRecordingStatus.PROCESSING);
            for (InterviewSchedule schedule : stuck) {
                UUID scheduleId = schedule.getId();
                if (schedule.getRecordingStatus() != InterviewRecordingStatus.PROCESSING) {
                    continue;
                }
                LockEntry entry = scheduleLocks.get(scheduleId);
                if (entry != null && entry.lock.isLocked()) {
                    continue;
                }
                Path tmpDir = resolveScheduleTmpDir(scheduleId);
                try {
                    List<Path> segments = listSegmentFiles(tmpDir);
                    if (!segments.isEmpty()) {
                        log.info("Recovering interrupted recording merge for schedule {} ({} segments)", scheduleId, segments.size());
                        submitAsyncMerge(scheduleId, tmpDir, segments, schedule.getRecordingDurationSeconds());
                    } else if (resolveExistingRecordingFile(schedule.getRecordingPath()) != null) {
                        schedule.setRecordingStatus(InterviewRecordingStatus.READY);
                        scheduleRepository.save(schedule);
                    } else {
                        schedule.setRecordingStatus(InterviewRecordingStatus.FAILED);
                        scheduleRepository.save(schedule);
                    }
                } catch (Exception ex) {
                    log.warn("Failed recovering stale PROCESSING recording {}: {}", scheduleId, ex.getMessage());
                }
            }
        } catch (Exception ex) {
            log.warn("Could not scan stale PROCESSING recordings on startup: {}", ex.getMessage());
        }
    }

    @Scheduled(cron = "0 */15 * * * *")
    public void autoFinalizeAbandonedRecordings() {
        if (!asyncFinalize) {
            return;
        }
        try {
            Instant cutoff = Instant.now(clock).minus(Duration.ofMinutes(30));
            List<InterviewSchedule> abandoned = scheduleRepository.findStaleRecordingSchedules(cutoff);
            for (InterviewSchedule schedule : abandoned) {
                UUID scheduleId = schedule.getId();
                LockEntry lockEntry = acquireScheduleLock(scheduleId);
                try {
                    InterviewSchedule current = scheduleRepository.findById(scheduleId).orElse(schedule);
                    if (current.getRecordingStatus() == InterviewRecordingStatus.PROCESSING
                            || activeMergeSchedules.contains(scheduleId)) {
                        continue;
                    }
                    Path tmpDir = resolveScheduleTmpDir(scheduleId);
                    List<Path> segments = listSegmentFiles(tmpDir);
                    if (segments.isEmpty()) {
                        runInTx(() -> {
                            current.setRecordingStatus(
                                    resolveExistingRecordingFile(current.getRecordingPath()) != null
                                            ? InterviewRecordingStatus.READY
                                            : InterviewRecordingStatus.NONE);
                            current.setRecordingActive(false);
                            return scheduleRepository.save(current);
                        });
                        continue;
                    }
                    runInTx(() -> {
                        current.setRecordingStatus(InterviewRecordingStatus.PROCESSING);
                        current.setRecordingActive(false);
                        return scheduleRepository.save(current);
                    });
                    submitAsyncMerge(scheduleId, tmpDir, segments, current.getRecordingDurationSeconds());
                } catch (Exception ex) {
                    log.warn("Failed auto-finalizing abandoned recording {}: {}", scheduleId, ex.getMessage());
                } finally {
                    releaseScheduleLock(scheduleId, lockEntry);
                }
            }
        } catch (Exception ex) {
            log.warn("Abandoned recording scan failed: {}", ex.getMessage());
        }
    }

    @Scheduled(cron = "0 0 3 * * *")
    public void cleanupOrphanedTmpDirectories() {
        Path tmpRoot = recordingRoot.resolve("tmp").normalize();
        if (!Files.isDirectory(tmpRoot)) {
            return;
        }
        Instant cutoff = Instant.now(clock).minus(TMP_RETENTION);
        try (Stream<Path> dirs = Files.list(tmpRoot)) {
            dirs.filter(Files::isDirectory).forEach(dir -> {
                try {
                    Instant modified = Files.getLastModifiedTime(dir).toInstant();
                    if (modified.isAfter(cutoff)) {
                        return;
                    }
                    UUID scheduleId = UUID.fromString(dir.getFileName().toString());
                    boolean isProcessing = scheduleRepository.findById(scheduleId)
                            .map(s -> s.getRecordingStatus() == InterviewRecordingStatus.PROCESSING)
                            .orElse(false);
                    if (!isProcessing) {
                        deleteDirectoryQuietly(dir);
                        log.info("Cleaned up orphaned recording temp directory: {}", dir.getFileName());
                    }
                } catch (Exception ex) {
                    log.debug("Skipping tmp cleanup for {}: {}", dir, ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Failed scanning tmp recording directory: {}", ex.getMessage());
        }
    }

    @Scheduled(cron = "0 10 3 * * *")
    @Transactional
    public void cleanupDownloadedRecordings() {
        Instant cutoff = Instant.now(clock).minus(DOWNLOADED_RECORDING_RETENTION);

        if (recordingRepository != null) {
            List<InterviewRecording> expiredVersions = recordingRepository.findByDownloadedAtBefore(cutoff);
            for (InterviewRecording version : expiredVersions) {
                deleteRecordingFileIfInsideRoot(version.getFilePath());
                InterviewSchedule schedule = version.getSchedule();
                if (schedule != null
                        && StringUtils.hasText(schedule.getRecordingPath())
                        && schedule.getRecordingPath().equals(version.getFilePath())) {
                    schedule.setRecordingPath(null);
                    schedule.setRecordingSizeBytes(null);
                    schedule.setRecordingStatus(InterviewRecordingStatus.NONE);
                    scheduleRepository.save(schedule);
                }
                recordingRepository.delete(version);
                log.info("Deleted downloaded recording version {} (schedule={}, downloadedAt={})",
                        version.getId(), schedule != null ? schedule.getId() : null, version.getDownloadedAt());
            }
        }

        List<InterviewSchedule> expiredSchedules = scheduleRepository.findByDownloadedAtBeforeAndRecordingPathIsNotNull(cutoff);
        for (InterviewSchedule schedule : expiredSchedules) {
            deleteRecordingFileIfInsideRoot(schedule.getRecordingPath());
            schedule.setRecordingPath(null);
            schedule.setRecordingSizeBytes(null);
            schedule.setRecordingStatus(InterviewRecordingStatus.NONE);
            scheduleRepository.save(schedule);
            log.info("Deleted downloaded recording file for schedule {} (downloadedAt={})",
                    schedule.getId(), schedule.getDownloadedAt());
        }
    }

    private void deleteRecordingFileIfInsideRoot(String rawPath) {
        if (!StringUtils.hasText(rawPath)) {
            return;
        }
        try {
            Path path = Path.of(rawPath).toAbsolutePath().normalize();
            if (path.startsWith(recordingRoot)) {
                Files.deleteIfExists(path);
            }
        } catch (Exception ex) {
            log.warn("Failed to delete expired recording file {}: {}", rawPath, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public InterviewRecordingResponse getRecordingStatus(UUID scheduleId, UserPrincipal actor) {
        InterviewSchedule schedule = requireCompanyHrSchedule(scheduleId, actor);
        int uploadedCount = 0;
        try {
            uploadedCount = listSegmentFiles(resolveScheduleTmpDir(scheduleId)).size();
        } catch (IOException ignored) {
            uploadedCount = 0;
        }
        return new InterviewRecordingResponse(
                schedule.getId(),
                schedule.getRecordingStatus() != null ? schedule.getRecordingStatus() : InterviewRecordingStatus.NONE,
                schedule.getRecordingDurationSeconds(),
                schedule.getRecordingSizeBytes(),
                schedule.getRecordedAt(),
                uploadedCount);
    }

    public InterviewRecordingResponse uploadSegment(
            UUID scheduleId,
            int segmentIndex,
            MultipartFile file,
            UserPrincipal actor) {
        if (segmentIndex < 0 || segmentIndex > MAX_SEGMENT_INDEX) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "segmentIndex must be between 0 and " + MAX_SEGMENT_INDEX);
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Recording segment file is required");
        }
        if (file.getSize() > MAX_SEGMENT_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Kích thước đoạn video vượt quá giới hạn tối đa " + (MAX_SEGMENT_BYTES / (1024 * 1024)) + " MB",
                    "SEGMENT_TOO_LARGE");
        }
        InterviewSchedule authorizedSchedule = requireCompanyHrSchedule(scheduleId, actor, true);

        LockEntry lockEntry = acquireScheduleLock(scheduleId);
        try {
            InterviewSchedule schedule = scheduleRepository.findById(scheduleId).orElse(authorizedSchedule);
            if (schedule.getRecordingStatus() == InterviewRecordingStatus.PROCESSING
                    || activeMergeSchedules.contains(scheduleId)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Bản ghi phỏng vấn đang được xử lý ghép video, không thể tải thêm đoạn mới",
                        "RECORDING_PROCESSING");
            }
            if (segmentIndex == 0 && !hasEbmlMagicBytes(file)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Định dạng video ghi hình không hợp lệ (yêu cầu luồng WebM/EBML chuẩn)",
                        "INVALID_RECORDING_FORMAT");
            }

            Path tmpDir = resolveScheduleTmpDir(scheduleId);
            Files.createDirectories(tmpDir);
            List<Path> existingSegments = listSegmentFiles(tmpDir);
            long existingTotalBytes = 0L;
            String targetFilename = String.format("segment-%05d.webm", segmentIndex);
            for (Path existing : existingSegments) {
                if (!targetFilename.equals(existing.getFileName().toString())) {
                    existingTotalBytes += Files.size(existing);
                }
            }
            if (existingTotalBytes + file.getSize() > MAX_TOTAL_RECORDING_BYTES) {
                throw new ApiException(
                        HttpStatus.PAYLOAD_TOO_LARGE,
                        "Tổng dung lượng bản ghi phỏng vấn vượt quá giới hạn 2 GB",
                        "RECORDING_TOO_LARGE");
            }
            long usableSpace = Files.getFileStore(tmpDir).getUsableSpace();
            if (usableSpace < MIN_USABLE_DISK_BYTES) {
                throw new ApiException(
                        HttpStatus.INSUFFICIENT_STORAGE,
                        "Dung lượng ổ đĩa máy chủ lưu trữ ghi hình sắp hết, không thể lưu thêm đoạn mới");
            }
            if (usableSpace < WARN_USABLE_DISK_BYTES) {
                log.warn("Low disk space in recording directory ({} MB remaining)", usableSpace / (1024 * 1024));
            }
            Path target = tmpDir.resolve(targetFilename).normalize();
            if (!target.startsWith(tmpDir)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid segment path");
            }
            try (var in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            int count = listSegmentFiles(tmpDir).size();
            long segmentBytes = Files.size(target);
            InterviewSchedule finalSchedule = schedule;
            if (finalSchedule.getRecordingStatus() != InterviewRecordingStatus.READY) {
                finalSchedule = runInTx(() -> {
                    InterviewSchedule fresh = scheduleRepository.findById(scheduleId).orElse(schedule);
                    if (fresh.getRecordingStatus() != InterviewRecordingStatus.READY
                            && fresh.getRecordingStatus() != InterviewRecordingStatus.PROCESSING) {
                        fresh.setRecordingStatus(InterviewRecordingStatus.RECORDING);
                        return scheduleRepository.save(fresh);
                    }
                    return fresh;
                });
            }
            return new InterviewRecordingResponse(
                    finalSchedule.getId(),
                    finalSchedule.getRecordingStatus(),
                    finalSchedule.getRecordingDurationSeconds(),
                    segmentBytes,
                    finalSchedule.getRecordedAt(),
                    count);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu đoạn ghi hình");
        } finally {
            releaseScheduleLock(scheduleId, lockEntry);
        }
    }

    private static final class LockEntry {
        private final ReentrantLock lock = new ReentrantLock(true);
        private final AtomicInteger refs = new AtomicInteger(0);
    }

    private final ConcurrentHashMap<UUID, LockEntry> scheduleLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, WebmReaderState> webmReaderStates = new ConcurrentHashMap<>();
    private final Set<UUID> activeMergeSchedules = ConcurrentHashMap.newKeySet();
    private final ThreadLocal<Map<Path, SegmentMediaInfo>> probedSegmentCache = new ThreadLocal<>();

    private static final class WebmReaderState {
        private final AtomicInteger activeReaders = new AtomicInteger(0);
        private final Set<Path> deferredDeletePaths = ConcurrentHashMap.newKeySet();
    }

    private WebmReaderState getOrCreateWebmReaderState(UUID scheduleId) {
        return webmReaderStates.computeIfAbsent(scheduleId, id -> new WebmReaderState());
    }

    protected Path acquireWebmReaderForPath(UUID scheduleId, Path webmPath) {
        Path normalized = webmPath.toAbsolutePath().normalize();
        while (true) {
            WebmReaderState state = getOrCreateWebmReaderState(scheduleId);
            synchronized (state) {
                if (webmReaderStates.get(scheduleId) != state) {
                    continue;
                }
                if (!Files.isRegularFile(normalized)) {
                    webmReaderStates.computeIfPresent(scheduleId, (id, current) ->
                            (current == state && current.activeReaders.get() <= 0 && current.deferredDeletePaths.isEmpty())
                                    ? null
                                    : current);
                    return null;
                }
                state.activeReaders.incrementAndGet();
                return normalized;
            }
        }
    }

    boolean hasWebmReaderState(UUID scheduleId) {
        return webmReaderStates.containsKey(scheduleId);
    }

    boolean hasScheduleLock(UUID scheduleId) {
        return scheduleLocks.containsKey(scheduleId);
    }

    private void releaseWebmReader(UUID scheduleId) {
        WebmReaderState state = webmReaderStates.get(scheduleId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            int remaining = state.activeReaders.decrementAndGet();
            if (remaining <= 0) {
                if (remaining < 0) {
                    state.activeReaders.set(0);
                }
                if (!state.deferredDeletePaths.isEmpty()) {
                    for (Path pending : List.copyOf(state.deferredDeletePaths)) {
                        try {
                            Files.deleteIfExists(pending);
                        } catch (IOException ex) {
                            log.debug("Failed deleting deferred WebM {}: {}", pending, ex.getMessage());
                        }
                    }
                    state.deferredDeletePaths.clear();
                }
                webmReaderStates.computeIfPresent(scheduleId, (id, current) ->
                        (current == state && current.activeReaders.get() <= 0 && current.deferredDeletePaths.isEmpty())
                                ? null
                                : current);
            }
        }
    }

    private void deleteOrDeferWebm(UUID scheduleId, Path webmPath) throws IOException {
        Path normalized = webmPath.toAbsolutePath().normalize();
        while (true) {
            WebmReaderState state = getOrCreateWebmReaderState(scheduleId);
            synchronized (state) {
                if (webmReaderStates.get(scheduleId) != state) {
                    continue;
                }
                if (state.activeReaders.get() > 0) {
                    state.deferredDeletePaths.add(normalized);
                    return;
                }
                state.deferredDeletePaths.remove(normalized);
                Files.deleteIfExists(normalized);
                webmReaderStates.computeIfPresent(scheduleId, (id, current) ->
                        (current == state && current.activeReaders.get() <= 0 && current.deferredDeletePaths.isEmpty())
                                ? null
                                : current);
                return;
            }
        }
    }

    private final class WebmTrackingResource extends FileSystemResource {
        private final UUID scheduleId;
        private final Path webmPath;

        private WebmTrackingResource(UUID scheduleId, Path webmPath) {
            super(webmPath);
            this.scheduleId = scheduleId;
            this.webmPath = webmPath.toAbsolutePath().normalize();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            Path acquired = acquireWebmReaderForPath(scheduleId, webmPath);
            if (acquired == null) {
                Path promotedMp4 = deriveMp4Sibling(webmPath);
                if (promotedMp4.startsWith(recordingRoot) && Files.isRegularFile(promotedMp4)) {
                    return Files.newInputStream(promotedMp4);
                }
                return super.getInputStream();
            }
            try {
                InputStream delegate = Files.newInputStream(acquired);
                return new FilterInputStream(delegate) {
                    private final AtomicBoolean closed = new AtomicBoolean(false);

                    @Override
                    public void close() throws IOException {
                        try {
                            super.close();
                        } finally {
                            if (closed.compareAndSet(false, true)) {
                                releaseWebmReader(scheduleId);
                            }
                        }
                    }
                };
            } catch (IOException | RuntimeException ex) {
                releaseWebmReader(scheduleId);
                throw ex;
            }
        }
    }

    private LockEntry acquireScheduleLock(UUID scheduleId) {
        while (true) {
            LockEntry entry = scheduleLocks.compute(scheduleId, (id, existing) -> {
                LockEntry target = existing != null ? existing : new LockEntry();
                target.refs.incrementAndGet();
                return target;
            });
            entry.lock.lock();
            if (scheduleLocks.get(scheduleId) == entry) {
                return entry;
            }
            entry.lock.unlock();
            releaseScheduleLockRef(scheduleId, entry);
        }
    }

    private void releaseScheduleLock(UUID scheduleId, LockEntry entry) {
        try {
            entry.lock.unlock();
        } finally {
            releaseScheduleLockRef(scheduleId, entry);
        }
    }

    private void releaseScheduleLockRef(UUID scheduleId, LockEntry entry) {
        scheduleLocks.computeIfPresent(scheduleId, (id, current) -> {
            if (current == entry && current.refs.decrementAndGet() <= 0) {
                return null;
            }
            return current;
        });
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (txTemplate != null) {
            return txTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    public InterviewRecordingResponse finalizeRecording(
            UUID scheduleId,
            Integer durationSeconds,
            UserPrincipal actor) {
        LockEntry lockEntry = acquireScheduleLock(scheduleId);
        List<Path> segments;
        Path tmpDir = resolveScheduleTmpDir(scheduleId);
        InterviewSchedule schedule;
        try {
            schedule = requireCompanyHrSchedule(scheduleId, actor, true);
            if (schedule.getRecordingStatus() == InterviewRecordingStatus.PROCESSING
                    && (!asyncFinalize || activeMergeSchedules.contains(scheduleId))) {
                return new InterviewRecordingResponse(
                        schedule.getId(),
                        InterviewRecordingStatus.PROCESSING,
                        schedule.getRecordingDurationSeconds(),
                        schedule.getRecordingSizeBytes(),
                        schedule.getRecordedAt(),
                        0);
            }
            try {
                segments = listSegmentFiles(tmpDir);
            } catch (IOException ex) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc danh sách đoạn ghi hình");
            }
            if (segments.isEmpty()) {
                if (schedule.getRecordingStatus() == InterviewRecordingStatus.PROCESSING) {
                    Path existingFile = resolveExistingRecordingFile(schedule.getRecordingPath());
                    InterviewRecordingStatus recoveredStatus = existingFile != null
                            ? InterviewRecordingStatus.READY
                            : InterviewRecordingStatus.FAILED;
                    final InterviewSchedule staleSchedule = schedule;
                    runInTx(() -> {
                        staleSchedule.setRecordingStatus(recoveredStatus);
                        return scheduleRepository.save(staleSchedule);
                    });
                }
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Chưa có đoạn ghi hình nào được tải lên để tổng hợp",
                        "NO_RECORDING_SEGMENTS");
            }

            final InterviewSchedule targetSchedule = schedule;
            schedule = runInTx(() -> {
                targetSchedule.setRecordingStatus(InterviewRecordingStatus.PROCESSING);
                targetSchedule.setRecordingActive(false);
                return scheduleRepository.save(targetSchedule);
            });
        } finally {
            releaseScheduleLock(scheduleId, lockEntry);
        }

        if (asyncFinalize) {
            submitAsyncMerge(scheduleId, tmpDir, segments, durationSeconds);
            return new InterviewRecordingResponse(
                    schedule.getId(),
                    InterviewRecordingStatus.PROCESSING,
                    schedule.getRecordingDurationSeconds(),
                    schedule.getRecordingSizeBytes(),
                    schedule.getRecordedAt(),
                    segments.size());
        }

        return executeFinalizeMerge(scheduleId, tmpDir, segments, durationSeconds);
    }

    private void submitAsyncMerge(
            UUID scheduleId,
            Path tmpDir,
            List<Path> segments,
            Integer durationSeconds) {
        List<Path> snapshot = List.copyOf(segments);
        activeMergeSchedules.add(scheduleId);
        try {
            mergeExecutor.submit(() -> {
                try {
                    executeFinalizeMerge(scheduleId, tmpDir, snapshot, durationSeconds);
                } catch (Throwable ex) {
                    log.error("Async recording finalize failed for schedule {}: {}", scheduleId, ex.getMessage());
                } finally {
                    activeMergeSchedules.remove(scheduleId);
                }
            });
        } catch (RuntimeException submitEx) {
            activeMergeSchedules.remove(scheduleId);
            throw submitEx;
        }
    }

    private InterviewRecordingResponse executeFinalizeMerge(
            UUID scheduleId,
            Path tmpDir,
            List<Path> segments,
            Integer durationSeconds) {
        LockEntry lockEntry = acquireScheduleLock(scheduleId);
        InterviewSchedule schedule = null;
        Path existingFile = null;
        try {
            schedule = scheduleRepository.findWithDetailsById(scheduleId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
            existingFile = resolveExistingRecordingFile(schedule.getRecordingPath());
            Files.createDirectories(recordingRoot);
            List<Path> inputsToMerge = new ArrayList<>();
            if (existingFile != null) {
                inputsToMerge.add(existingFile);
            }
            inputsToMerge.addAll(segments);

            Path finalOutput = mergeSegments(scheduleId, 1, tmpDir, inputsToMerge);
            if (existingFile != null && !existingFile.equals(finalOutput)) {
                if (existingFile.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webm")) {
                    deleteOrDeferWebm(scheduleId, existingFile);
                } else {
                    Files.deleteIfExists(existingFile);
                }
            }
            long sizeBytes = Files.size(finalOutput);
            Instant now = Instant.now(clock);

            Integer totalDuration = null;
            if (durationSeconds != null && durationSeconds >= 0) {
                int prior = (existingFile != null && schedule.getRecordingDurationSeconds() != null)
                        ? Math.max(0, schedule.getRecordingDurationSeconds())
                        : 0;
                totalDuration = prior + durationSeconds;
            } else if (existingFile != null) {
                totalDuration = schedule.getRecordingDurationSeconds();
            }

            Integer probedDuration = probeVideoDurationSeconds(finalOutput);
            if (probedDuration != null && probedDuration > 0) {
                totalDuration = probedDuration;
            }

            UUID savedVersionId = null;
            if (recordingRepository != null) {
                List<InterviewRecording> existingVersions = recordingRepository
                        .findBySchedule_IdOrderByVersionNoDesc(scheduleId);
                InterviewRecording singleRecording = existingVersions.stream()
                        .filter(v -> v.getVersionNo() == 1)
                        .findFirst()
                        .orElseGet(() -> existingVersions.isEmpty() ? new InterviewRecording() : existingVersions.get(0));

                List<InterviewRecording> extras = existingVersions.stream()
                        .filter(v -> singleRecording.getId() == null || !v.getId().equals(singleRecording.getId()))
                        .toList();
                if (!extras.isEmpty()) {
                    recordingRepository.deleteAll(extras);
                    recordingRepository.flush();
                }

                singleRecording.setSchedule(schedule);
                singleRecording.setVersionNo(1);
                singleRecording.setFilePath(finalOutput.toString());
                singleRecording.setDurationSeconds(totalDuration);
                singleRecording.setSizeBytes(sizeBytes);
                singleRecording.setRecordedAt(now);
                savedVersionId = recordingRepository.save(singleRecording).getId();
            }

            schedule.setRecordingPath(finalOutput.toString());
            schedule.setRecordingStatus(InterviewRecordingStatus.READY);
            schedule.setRecordingSizeBytes(sizeBytes);
            schedule.setRecordedAt(now);
            if (totalDuration != null) {
                schedule.setRecordingDurationSeconds(totalDuration);
            }
            schedule = scheduleRepository.save(schedule);

            for (Path processedSeg : segments) {
                Files.deleteIfExists(processedSeg);
            }
            Files.deleteIfExists(tmpDir.resolve("ffmpeg-merge.log"));
            try (Stream<Path> remaining = Files.list(tmpDir)) {
                if (remaining.findAny().isEmpty()) {
                    Files.deleteIfExists(tmpDir);
                }
            } catch (IOException ignored) {
                // Keep tmpDir if new segments arrived concurrently
            }

            notifyHrRecordingOutcome(schedule, true);

            if (asyncFinalize && finalOutput.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webm")) {
                scheduleBackgroundMp4Conversion(scheduleId, savedVersionId, finalOutput);
            }

            return new InterviewRecordingResponse(
                    schedule.getId(),
                    schedule.getRecordingStatus(),
                    schedule.getRecordingDurationSeconds(),
                    schedule.getRecordingSizeBytes(),
                    schedule.getRecordedAt(),
                    segments.size());
        } catch (ApiException ex) {
            if (schedule != null) {
                InterviewRecordingStatus fallbackStatus = (existingFile != null && Files.exists(existingFile))
                        ? InterviewRecordingStatus.READY
                        : InterviewRecordingStatus.FAILED;
                schedule.setRecordingStatus(fallbackStatus);
                scheduleRepository.save(schedule);
                if (fallbackStatus == InterviewRecordingStatus.FAILED) {
                    notifyHrRecordingOutcome(schedule, false);
                }
            }
            throw ex;
        } catch (Exception ex) {
            if (schedule != null) {
                InterviewRecordingStatus fallbackStatus = (existingFile != null && Files.exists(existingFile))
                        ? InterviewRecordingStatus.READY
                        : InterviewRecordingStatus.FAILED;
                schedule.setRecordingStatus(fallbackStatus);
                scheduleRepository.save(schedule);
                if (fallbackStatus == InterviewRecordingStatus.FAILED) {
                    notifyHrRecordingOutcome(schedule, false);
                }
            }
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể tổng hợp video phỏng vấn");
        } finally {
            activeMergeSchedules.remove(scheduleId);
            releaseScheduleLock(scheduleId, lockEntry);
        }
    }

    private void notifyHrRecordingOutcome(InterviewSchedule schedule, boolean success) {
        if (notificationClient == null || schedule == null || schedule.getRound() == null
                || schedule.getRound().getRecruitment() == null) {
            return;
        }
        try {
            var round = schedule.getRound();
            var recruitment = round.getRecruitment();
            List<UUID> hrIds = round.getInvitedByUserId() != null
                    ? List.of(round.getInvitedByUserId())
                    : (authHrClient != null && recruitment.getCompany_id() != null
                            ? authHrClient.findActiveHrUserIdsByCompany(recruitment.getCompany_id())
                            : List.of());
            if (hrIds == null || hrIds.isEmpty()) return;
            String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
            String title = success
                    ? "Video ghi hình phỏng vấn đã sẵn sàng"
                    : "Tổng hợp video ghi hình phỏng vấn thất bại";
            String body = success
                    ? "Bản ghi hình cho " + roundLabel + " đã được xử lý xong. Bạn có thể xem lại hoặc tải xuống ngay."
                    : "Không thể tổng hợp video ghi hình cho " + roundLabel + ". Vui lòng kiểm tra lại tại Lịch phỏng vấn.";
            Map<String, String> meta = Map.of(
                    "kind", success ? "INTERVIEW_RECORDING_READY" : "INTERVIEW_RECORDING_FAILED",
                    "scheduleId", schedule.getId().toString(),
                    "roundId", round.getId().toString());
            for (UUID hrId : hrIds) {
                if (hrId == null) continue;
                notificationClient.sendNotification(
                        hrId,
                        "HR",
                        "INTERVIEW_SCHEDULED",
                        title,
                        body,
                        "/hr/interviews",
                        meta,
                        "recording-" + (success ? "ready" : "failed") + ":" + schedule.getId() + ":" + hrId);
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo trạng thái video ghi hình (scheduleId={}): {}", schedule.getId(), ex.getMessage());
        }
    }

    private Path resolveExistingRecordingFile(String recordingPath) {
        if (!StringUtils.hasText(recordingPath)) {
            return null;
        }
        Path candidate = Path.of(recordingPath).toAbsolutePath().normalize();
        if (candidate.startsWith(recordingRoot) && Files.isRegularFile(candidate)) {
            return candidate;
        }
        return null;
    }

    @Transactional(readOnly = true)
    public List<InterviewRecordingVersionResponse> listRecordings(UUID scheduleId, UserPrincipal actor) {
        InterviewSchedule schedule = requireCompanyHrSchedule(scheduleId, actor);
        if (recordingRepository != null) {
            List<InterviewRecording> versions = recordingRepository.findBySchedule_IdOrderByVersionNoDesc(scheduleId);
            if (!versions.isEmpty()) {
                return versions.stream().map(InterviewRecordingVersionResponse::from).toList();
            }
        }
        if (schedule.getRecordingStatus() == InterviewRecordingStatus.READY
                && StringUtils.hasText(schedule.getRecordingPath())) {
            return List.of(new InterviewRecordingVersionResponse(
                    schedule.getId(),
                    schedule.getId(),
                    1,
                    schedule.getRecordingDurationSeconds(),
                    schedule.getRecordingSizeBytes(),
                    schedule.getRecordedAt()));
        }
        return List.of();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> issueStreamToken(UUID scheduleId, UserPrincipal actor) {
        InterviewSchedule schedule = requireCompanyHrSchedule(scheduleId, actor);
        if (tokenService == null) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Token service unavailable");
        }
        UUID companyId = schedule.getRound().getRecruitment().getCompany_id();
        String token = tokenService.issueRecordingStreamToken(scheduleId, companyId, actor.id());
        return Map.of("streamToken", token, "expiresInSeconds", 900);
    }

    public ResponseEntity<?> streamRecording(
            UUID scheduleId,
            UserPrincipal actor,
            HttpHeaders requestHeaders,
            boolean download) {
        return streamRecording(scheduleId, actor, null, null, requestHeaders, download);
    }

    public ResponseEntity<?> streamRecording(
            UUID scheduleId,
            UserPrincipal actor,
            String streamToken,
            UUID recordingId,
            HttpHeaders requestHeaders,
            boolean download) {
        InterviewSchedule schedule = runInTx(() -> authorizeRecordingStream(scheduleId, actor, streamToken));

        String initialTargetPath = schedule.getRecordingPath();
        UUID targetVersionId = null;
        if (recordingId != null && recordingRepository != null) {
            var versionOpt = recordingRepository.findById(recordingId);
            if (versionOpt.isPresent() && versionOpt.get().getSchedule().getId().equals(scheduleId)) {
                targetVersionId = versionOpt.get().getId();
                initialTargetPath = versionOpt.get().getFilePath();
            }
        }
        final String resolvedTargetPath = initialTargetPath;
        final UUID finalVersionId = targetVersionId;

        if (!StringUtils.hasText(resolvedTargetPath)
                && schedule.getRecordingStatus() != InterviewRecordingStatus.READY) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Chưa có video ghi hình cho buổi phỏng vấn này");
        }
        if (!StringUtils.hasText(resolvedTargetPath)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Chưa có video ghi hình cho buổi phỏng vấn này");
        }

        Path filePath = Path.of(resolvedTargetPath).toAbsolutePath().normalize();
        if (!filePath.startsWith(recordingRoot) || !Files.isRegularFile(filePath)) {
            // Check if background MP4 conversion already promoted .webm -> .mp4
            if (resolvedTargetPath.toLowerCase(Locale.ROOT).endsWith(".webm")) {
                Path promotedMp4 = deriveMp4Sibling(filePath);
                if (promotedMp4.startsWith(recordingRoot) && Files.isRegularFile(promotedMp4)) {
                    filePath = promotedMp4;
                }
            }
            if (!filePath.startsWith(recordingRoot) || !Files.isRegularFile(filePath)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Tệp video ghi hình không tồn tại trên máy chủ");
            }
        }

        if (download && filePath.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webm")) {
            filePath = resolveMp4ForDownload(scheduleId, finalVersionId, filePath);
        }

        if (download) {
            runInTx(() -> {
                Instant now = Instant.now(clock);
                if (finalVersionId != null && recordingRepository != null) {
                    recordingRepository.findById(finalVersionId).ifPresent(ver -> {
                        if (ver.getDownloadedAt() == null) {
                            ver.setDownloadedAt(now);
                            recordingRepository.save(ver);
                        }
                    });
                }
                scheduleRepository.findById(scheduleId).ifPresent(fresh -> {
                    if (fresh.getDownloadedAt() == null
                            && (finalVersionId == null || resolvedTargetPath.equals(fresh.getRecordingPath())
                            || deriveMp4Sibling(Path.of(resolvedTargetPath)).toString().equals(fresh.getRecordingPath()))) {
                        fresh.setDownloadedAt(now);
                        scheduleRepository.save(fresh);
                    }
                });
                return null;
            });
        }

        String ext = filePath.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webm") ? "webm" : "mp4";
        MediaType mediaType = "webm".equals(ext)
                ? MediaType.parseMediaType("video/webm")
                : MediaType.parseMediaType("video/mp4");
        String downloadFilename = "rikkei-meet-" + scheduleId + "." + ext;
        Resource resource = "webm".equals(ext)
                ? new WebmTrackingResource(scheduleId, filePath)
                : new FileSystemResource(filePath);

        if (download) {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename(downloadFilename, StandardCharsets.UTF_8).build().toString())
                    .body(resource);
        }

        boolean readerHeld = false;
        try {
            List<HttpRange> ranges = requestHeaders != null ? requestHeaders.getRange() : List.of();
            if (ranges.isEmpty()) {
                long contentLength;
                try {
                    contentLength = resource.contentLength();
                } catch (IOException ex) {
                    if ("webm".equals(ext)) {
                        Path promotedMp4 = deriveMp4Sibling(filePath);
                        if (promotedMp4.startsWith(recordingRoot) && Files.isRegularFile(promotedMp4)) {
                            filePath = promotedMp4;
                            mediaType = MediaType.parseMediaType("video/mp4");
                            resource = new FileSystemResource(promotedMp4);
                            contentLength = resource.contentLength();
                        } else {
                            throw new ApiException(HttpStatus.NOT_FOUND, "Tệp video ghi hình không tồn tại trên máy chủ");
                        }
                    } else {
                        throw ex;
                    }
                }
                return ResponseEntity.ok()
                        .contentType(mediaType)
                        .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                        .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                        .header(HttpHeaders.PRAGMA, "no-cache")
                        .contentLength(contentLength)
                        .body(resource);
            }
            Path targetReadPath = filePath;
            if ("webm".equals(ext)) {
                Path acquiredPath = acquireWebmReaderForPath(scheduleId, filePath);
                if (acquiredPath != null) {
                    readerHeld = true;
                    targetReadPath = acquiredPath;
                } else {
                    Path promotedMp4 = deriveMp4Sibling(filePath);
                    if (promotedMp4.startsWith(recordingRoot) && Files.isRegularFile(promotedMp4)) {
                        targetReadPath = promotedMp4;
                        filePath = promotedMp4;
                        mediaType = MediaType.parseMediaType("video/mp4");
                    } else {
                        throw new ApiException(HttpStatus.NOT_FOUND, "Tệp video ghi hình không tồn tại trên máy chủ");
                    }
                }
            }
            long contentLength = Files.size(targetReadPath);
            HttpRange range = ranges.get(0);
            long start = range.getRangeStart(contentLength);
            long end = range.getRangeEnd(contentLength);
            if (start < 0 || start >= contentLength || end < start) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        .header(HttpHeaders.CONTENT_RANGE, "bytes */" + contentLength)
                        .build();
            }
            int regionLength = (int) Math.min(CHUNK_SIZE, end - start + 1);
            long rangeEnd = start + regionLength - 1;
            byte[] chunk = new byte[regionLength];
            try (RandomAccessFile raf = new RandomAccessFile(targetReadPath.toFile(), "r")) {
                raf.seek(start);
                raf.readFully(chunk);
            }
            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                    .contentType(mediaType)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + rangeEnd + "/" + contentLength)
                    .contentLength(regionLength)
                    .body(chunk);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE).build();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc luồng video ghi hình");
        } finally {
            if (readerHeld) {
                releaseWebmReader(scheduleId);
            }
        }
    }

    private static Path deriveMp4Sibling(Path webmFile) {
        String filename = webmFile.getFileName().toString();
        String base = filename.toLowerCase(Locale.ROOT).endsWith(".webm")
                ? filename.substring(0, filename.length() - 5)
                : filename;
        return webmFile.resolveSibling(base + ".mp4").normalize();
    }

    private Path resolveMp4ForDownload(UUID scheduleId, UUID versionId, Path webmFile) {
        Path normalizedWebm = webmFile.toAbsolutePath().normalize();
        Path mp4Sibling = deriveMp4Sibling(normalizedWebm);
        if (Files.isRegularFile(mp4Sibling)) {
            try {
                if (Files.size(mp4Sibling) > 0) {
                    return mp4Sibling;
                }
            } catch (IOException ignored) {
                // Fall through to conversion
            }
        }
        CompletableFuture<Path> future = scheduleBackgroundMp4Conversion(scheduleId, versionId, normalizedWebm);
        try {
            Path converted = future.get(MP4_DOWNLOAD_WAIT_SECONDS, TimeUnit.SECONDS);
            if (converted != null && Files.isRegularFile(converted) && Files.size(converted) > 0) {
                return converted;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.info("MP4 download conversion still in progress for schedule {}, serving WebM without blocking: {}",
                    scheduleId, ex.getMessage());
        }
        return Files.isRegularFile(mp4Sibling) ? mp4Sibling : normalizedWebm;
    }

    private CompletableFuture<Path> scheduleBackgroundMp4Conversion(UUID scheduleId, UUID versionId, Path webmFile) {
        Path normalizedWebm = webmFile.toAbsolutePath().normalize();
        return pendingMp4Conversions.computeIfAbsent(normalizedWebm, key -> {
            CompletableFuture<Path> future = new CompletableFuture<>();
            try {
                mp4ConvertExecutor.submit(() -> {
                    Path mp4Target = deriveMp4Sibling(normalizedWebm);
                    String baseName = mp4Target.getFileName().toString();
                    String stem = baseName.substring(0, baseName.length() - 4);
                    Path mp4Temp = mp4Target.resolveSibling(stem + ".converting.mp4").normalize();
                    try {
                        if (!Files.isRegularFile(mp4Target) || Files.size(mp4Target) == 0) {
                            if (!Files.isRegularFile(normalizedWebm) || Files.size(normalizedWebm) == 0) {
                                future.complete(normalizedWebm);
                                return;
                            }
                            convertWebmToMp4(normalizedWebm, mp4Temp);
                            if (!Files.isRegularFile(mp4Temp) || Files.size(mp4Temp) == 0) {
                                Files.deleteIfExists(mp4Temp);
                                future.complete(normalizedWebm);
                                return;
                            }
                        }

                        LockEntry lockEntry = acquireScheduleLock(scheduleId);
                        try {
                            if (Files.isRegularFile(mp4Temp)) {
                                Files.move(mp4Temp, mp4Target, StandardCopyOption.REPLACE_EXISTING);
                            }
                            long mp4Size = Files.isRegularFile(mp4Target) ? Files.size(mp4Target) : 0L;
                            if (mp4Size > 0) {
                                boolean replaced = promoteRecordingPathToMp4(
                                        scheduleId, versionId, normalizedWebm, mp4Target, mp4Size);
                                if (replaced) {
                                    deleteOrDeferWebm(scheduleId, normalizedWebm);
                                }
                                future.complete(mp4Target);
                                return;
                            }
                            future.complete(normalizedWebm);
                        } finally {
                            releaseScheduleLock(scheduleId, lockEntry);
                        }
                    } catch (Exception ex) {
                        try {
                            Files.deleteIfExists(mp4Temp);
                        } catch (IOException ignored) {
                            // ignore
                        }
                        log.warn("Background WebM->MP4 conversion failed for schedule {}: {}", scheduleId, ex.getMessage());
                        future.complete(normalizedWebm);
                    } finally {
                        pendingMp4Conversions.remove(normalizedWebm, future);
                    }
                });
            } catch (RuntimeException submitEx) {
                pendingMp4Conversions.remove(normalizedWebm, future);
                future.complete(normalizedWebm);
            }
            return future;
        });
    }

    private boolean promoteRecordingPathToMp4(
            UUID scheduleId,
            UUID versionId,
            Path sourceWebm,
            Path mp4Target,
            long mp4Size) {
        return Boolean.TRUE.equals(runInTx(() -> {
            boolean updatedAny = false;
            if (versionId != null && recordingRepository != null) {
                var verOpt = recordingRepository.findById(versionId);
                if (verOpt.isPresent()) {
                    InterviewRecording ver = verOpt.get();
                    if (ver.getFilePath() != null
                            && Path.of(ver.getFilePath()).toAbsolutePath().normalize().equals(sourceWebm)) {
                        ver.setFilePath(mp4Target.toString());
                        ver.setSizeBytes(mp4Size);
                        recordingRepository.save(ver);
                        updatedAny = true;
                    }
                }
            }
            var schedOpt = scheduleRepository.findById(scheduleId);
            if (schedOpt.isPresent()) {
                InterviewSchedule fresh = schedOpt.get();
                if (fresh.getRecordingPath() != null
                        && Path.of(fresh.getRecordingPath()).toAbsolutePath().normalize().equals(sourceWebm)) {
                    fresh.setRecordingPath(mp4Target.toString());
                    fresh.setRecordingSizeBytes(mp4Size);
                    scheduleRepository.save(fresh);
                    updatedAny = true;
                }
            }
            return updatedAny;
        }));
    }

    protected void convertWebmToMp4(Path webmFile, Path mp4Output) throws IOException, InterruptedException {
        String ffmpegBin = resolveFfmpegExecutable();
        String ffprobeBin = resolveFfprobeExecutable();
        SegmentMediaInfo info = probeSegmentInfo(ffprobeBin, webmFile);
        Path tmpDir = recordingRoot.resolve("tmp").resolve("mp4-" + UUID.randomUUID()).normalize();
        Files.createDirectories(tmpDir);
        try {
            transcodeNormalizedSegment(ffmpegBin, tmpDir, webmFile, mp4Output, true, info);
        } finally {
            deleteDirectoryQuietly(tmpDir);
        }
    }

    protected record SegmentMediaInfo(
            boolean probeExecuted,
            boolean hasVideo,
            String videoCodec,
            int width,
            int height,
            boolean hasAudio,
            String audioCodec,
            int sampleRate,
            int channels) {

        static SegmentMediaInfo unprobed(boolean likelyNonEmpty) {
            return new SegmentMediaInfo(false, likelyNonEmpty, "", 0, 0, true, "", 0, 0);
        }

        static SegmentMediaInfo invalid() {
            return new SegmentMediaInfo(true, false, "", 0, 0, false, "", 0, 0);
        }
    }

    protected Path mergeSegments(UUID scheduleId, int versionNo, Path tmpDir, List<Path> segments) throws IOException {
        String baseName = versionNo <= 1 ? scheduleId.toString() : scheduleId + "-v" + versionNo;
        Map<Path, SegmentMediaInfo> probedMap = new HashMap<>();
        Path fastWebm = tryFastWebmMerge(scheduleId, baseName, tmpDir, segments, probedMap);
        if (fastWebm != null) {
            return fastWebm;
        }

        Path mp4Output = recordingRoot.resolve(baseName + ".mp4").normalize();
        boolean overwritesInput = segments.stream()
                .map(p -> p.toAbsolutePath().normalize())
                .anyMatch(p -> p.equals(mp4Output));
        Path ffmpegTarget = overwritesInput
                ? recordingRoot.resolve(baseName + ".merging.mp4").normalize()
                : mp4Output;
        try {
            probedSegmentCache.set(probedMap);
            try {
                runFfmpegMerge(tmpDir, segments, ffmpegTarget);
            } finally {
                probedSegmentCache.remove();
            }
            if (overwritesInput) {
                Files.move(ffmpegTarget, mp4Output, StandardCopyOption.REPLACE_EXISTING);
            }
            return mp4Output;
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            if (overwritesInput) {
                Files.deleteIfExists(ffmpegTarget);
            }
            log.warn("FFmpeg merge failed for schedule {}: {}", scheduleId, ex.getMessage());
            if (segments.size() == 1) {
                Path webmFallback = recordingRoot.resolve(baseName + ".webm").normalize();
                Files.copy(segments.get(0), webmFallback, StandardCopyOption.REPLACE_EXISTING);
                return webmFallback;
            }
            String errMsg = ex.getMessage() != null && ex.getMessage().contains("Cannot run program")
                    ? "Máy chủ chưa cài đặt FFmpeg để ghép nhiều đoạn video phỏng vấn"
                    : "Không thể xử lý ghép video phỏng vấn trên máy chủ";
            String errCode = ex.getMessage() != null && ex.getMessage().contains("Cannot run program")
                    ? "FFMPEG_UNAVAILABLE"
                    : "VIDEO_MERGE_FAILED";
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, errMsg, errCode);
        }
    }

    private Path tryFastWebmMerge(
            UUID scheduleId,
            String baseName,
            Path tmpDir,
            List<Path> segments,
            Map<Path, SegmentMediaInfo> probedMap) throws IOException {
        if (segments == null || segments.isEmpty()) {
            return null;
        }
        String ffprobeBin = resolveFfprobeExecutable();
        List<Path> validWebmSegments = new ArrayList<>();
        for (Path seg : segments) {
            SegmentMediaInfo info = probeSegmentInfo(ffprobeBin, seg);
            probedMap.put(seg, info);
            if (!info.probeExecuted()) {
                // ffprobe unavailable or unverified: defer cleanly to runFfmpegMerge (preserves test overrides)
                return null;
            }
            if (info.hasVideo()) {
                validWebmSegments.add(seg);
            }
        }
        if (validWebmSegments.isEmpty() || !areSegmentsWebmStreamCopyCompatible(validWebmSegments, probedMap)) {
            log.info("Skipping fast WebM stream copy for schedule {} (segments={}, valid={})",
                    scheduleId, segments.size(), validWebmSegments.size());
            return null;
        }

        String ffmpegBin = resolveFfmpegExecutable();
        Files.createDirectories(tmpDir);
        Path webmOutput = recordingRoot.resolve(baseName + ".webm").normalize();
        boolean overwritesInput = validWebmSegments.stream()
                .map(p -> p.toAbsolutePath().normalize())
                .anyMatch(p -> p.equals(webmOutput));
        Path ffmpegTarget = overwritesInput
                ? recordingRoot.resolve(baseName + ".merging.webm").normalize()
                : webmOutput;
        Path concatList = tmpDir.resolve("concat-webm-list.txt");
        long startedAt = System.nanoTime();
        try {
            if (validWebmSegments.size() == 1) {
                List<String> remuxCommand = List.of(
                        ffmpegBin,
                        "-nostdin",
                        "-y",
                        "-protocol_whitelist", "file",
                        "-fflags", "+genpts",
                        "-f", "matroska,webm",
                        "-i", validWebmSegments.get(0).toAbsolutePath().toString(),
                        "-avoid_negative_ts", "make_zero",
                        "-c", "copy",
                        ffmpegTarget.toAbsolutePath().toString());
                executeFfmpegCommand(remuxCommand, tmpDir.resolve("ffmpeg-merge.log"), ffmpegTarget);
            } else {
                writeConcatListFile(concatList, validWebmSegments);
                List<String> concatCommand = List.of(
                        ffmpegBin,
                        "-nostdin",
                        "-y",
                        "-protocol_whitelist", "file",
                        "-fflags", "+genpts",
                        "-f", "concat",
                        "-safe", "0",
                        "-i", concatList.toAbsolutePath().toString(),
                        "-avoid_negative_ts", "make_zero",
                        "-max_muxing_queue_size", "1024",
                        "-c", "copy",
                        ffmpegTarget.toAbsolutePath().toString());
                try {
                    executeFfmpegCommand(concatCommand, tmpDir.resolve("ffmpeg-merge.log"), ffmpegTarget);
                } catch (IOException directConcatEx) {
                    if (directConcatEx.getMessage() != null
                            && directConcatEx.getMessage().contains("Cannot run program")) {
                        throw directConcatEx;
                    }
                    Files.deleteIfExists(ffmpegTarget);
                    log.info("Direct WebM concat failed for schedule {}, trying per-segment stream-copy stabilization: {}",
                            scheduleId, directConcatEx.getMessage());
                    runPerSegmentStreamCopyConcat(ffmpegBin, tmpDir, validWebmSegments, ffmpegTarget);
                }
            }

            SegmentMediaInfo outInfo = probeSegmentInfo(ffprobeBin, ffmpegTarget);
            if (!Files.isRegularFile(ffmpegTarget) || Files.size(ffmpegTarget) <= 0
                    || (outInfo.probeExecuted() && !outInfo.hasVideo())) {
                Files.deleteIfExists(ffmpegTarget);
                return null;
            }
            if (overwritesInput) {
                Files.move(ffmpegTarget, webmOutput, StandardCopyOption.REPLACE_EXISTING);
            }
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            log.info("Fast stream-copy WebM merge succeeded for schedule {} ({} segment(s), {} ms)",
                    scheduleId, validWebmSegments.size(), elapsedMs);
            return webmOutput;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            Files.deleteIfExists(ffmpegTarget);
            return null;
        } catch (IOException ex) {
            Files.deleteIfExists(ffmpegTarget);
            if (ex.getMessage() != null && ex.getMessage().contains("Cannot run program")) {
                throw new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Máy chủ chưa cài đặt FFmpeg để ghép nhiều đoạn video phỏng vấn",
                        "FFMPEG_UNAVAILABLE");
            }
            log.warn("Fast WebM stream-copy merge failed for schedule {}, falling back to MP4 transcode: {}",
                    scheduleId, ex.getMessage());
            return null;
        } finally {
            Files.deleteIfExists(concatList);
        }
    }

    private void runPerSegmentStreamCopyConcat(
            String ffmpegBin,
            Path tmpDir,
            List<Path> validWebmSegments,
            Path outputWebm) throws IOException, InterruptedException {
        List<Path> stabilized = new ArrayList<>();
        Path stabilizedList = tmpDir.resolve("concat-webm-stabilized.txt");
        try {
            for (int i = 0; i < validWebmSegments.size(); i++) {
                Path seg = validWebmSegments.get(i);
                Path partFile = tmpDir.resolve(String.format("copy-norm-%05d.webm", i)).normalize();
                try {
                    List<String> remuxCmd = List.of(
                            ffmpegBin,
                            "-nostdin",
                            "-y",
                            "-protocol_whitelist", "file",
                            "-fflags", "+genpts",
                            "-f", "matroska,webm",
                            "-i", seg.toAbsolutePath().toString(),
                            "-avoid_negative_ts", "make_zero",
                            "-c", "copy",
                            partFile.toAbsolutePath().toString());
                    executeFfmpegCommand(remuxCmd, tmpDir.resolve("ffmpeg-merge.log"), partFile);
                    if (Files.isRegularFile(partFile) && Files.size(partFile) > 0) {
                        stabilized.add(partFile);
                    }
                } catch (IOException segEx) {
                    if (segEx.getMessage() != null && segEx.getMessage().contains("Cannot run program")) {
                        throw segEx;
                    }
                    Files.deleteIfExists(partFile);
                    log.warn("Skipping unreadable WebM segment {} during stream-copy stabilization: {}",
                            seg.getFileName(), segEx.getMessage());
                }
            }
            if (stabilized.isEmpty()) {
                throw new IOException("No valid WebM segments remained after stream-copy stabilization");
            }
            if (stabilized.size() == 1) {
                Files.move(stabilized.get(0), outputWebm, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            writeConcatListFile(stabilizedList, stabilized);
            List<String> concatCmd = List.of(
                    ffmpegBin,
                    "-nostdin",
                    "-y",
                    "-protocol_whitelist", "file",
                    "-fflags", "+genpts",
                    "-f", "concat",
                    "-safe", "0",
                    "-i", stabilizedList.toAbsolutePath().toString(),
                    "-avoid_negative_ts", "make_zero",
                    "-max_muxing_queue_size", "1024",
                    "-c", "copy",
                    outputWebm.toAbsolutePath().toString());
            executeFfmpegCommand(concatCmd, tmpDir.resolve("ffmpeg-merge.log"), outputWebm);
        } finally {
            Files.deleteIfExists(stabilizedList);
            for (Path part : stabilized) {
                Files.deleteIfExists(part);
            }
        }
    }

    static boolean areSegmentsWebmStreamCopyCompatible(
            List<Path> segments,
            Map<Path, SegmentMediaInfo> probedMap) {
        if (segments == null || segments.isEmpty()) {
            return false;
        }
        SegmentMediaInfo baseline = null;
        for (Path seg : segments) {
            String name = seg.getFileName() != null ? seg.getFileName().toString().toLowerCase(Locale.ROOT) : "";
            if (!name.endsWith(".webm")) {
                return false;
            }
            SegmentMediaInfo info = probedMap.get(seg);
            if (info == null || !info.probeExecuted() || !info.hasVideo()) {
                return false;
            }
            if (!WEBM_VIDEO_CODECS.contains(info.videoCodec()) || info.width() <= 0 || info.height() <= 0) {
                return false;
            }
            if (info.hasAudio() && !WEBM_AUDIO_CODECS.contains(info.audioCodec())) {
                return false;
            }
            if (baseline == null) {
                baseline = info;
                continue;
            }
            if (!baseline.videoCodec().equals(info.videoCodec())
                    || baseline.width() != info.width()
                    || baseline.height() != info.height()
                    || baseline.hasAudio() != info.hasAudio()) {
                return false;
            }
            if (baseline.hasAudio()) {
                if (!baseline.audioCodec().equals(info.audioCodec())) {
                    return false;
                }
                if (baseline.sampleRate() > 0 && info.sampleRate() > 0
                        && baseline.sampleRate() != info.sampleRate()) {
                    return false;
                }
                if (baseline.channels() > 0 && info.channels() > 0
                        && baseline.channels() != info.channels()) {
                    return false;
                }
            }
        }
        return baseline != null;
    }

    private String resolveFfmpegExecutable() {
        if (StringUtils.hasText(ffmpegPath) && !"ffmpeg".equalsIgnoreCase(ffmpegPath.trim())) {
            return ffmpegPath;
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (StringUtils.hasText(localAppData)) {
            Path wingetLink = Path.of(localAppData, "Microsoft", "WinGet", "Links", "ffmpeg.exe");
            if (Files.isRegularFile(wingetLink)) {
                return wingetLink.toAbsolutePath().toString();
            }
            Path wingetPackages = Path.of(localAppData, "Microsoft", "WinGet", "Packages");
            if (Files.isDirectory(wingetPackages)) {
                try (Stream<Path> walk = Files.walk(wingetPackages, 4)) {
                    var found = walk
                            .filter(Files::isRegularFile)
                            .filter(p -> "ffmpeg.exe".equalsIgnoreCase(p.getFileName().toString()))
                            .findFirst();
                    if (found.isPresent()) {
                        return found.get().toAbsolutePath().toString();
                    }
                } catch (IOException ignored) {
                    // Fallback to default ffmpegPath
                }
            }
        }
        Path systemFfmpeg = Path.of("C:\\ffmpeg\\bin\\ffmpeg.exe");
        if (Files.isRegularFile(systemFfmpeg)) {
            return systemFfmpeg.toAbsolutePath().toString();
        }
        return ffmpegPath;
    }

    private String resolveFfprobeExecutable() {
        String ffmpegBin = resolveFfmpegExecutable();
        if (ffmpegBin.endsWith("ffmpeg.exe")) {
            Path probe = Path.of(ffmpegBin.substring(0, ffmpegBin.length() - "ffmpeg.exe".length()) + "ffprobe.exe");
            if (Files.isRegularFile(probe)) {
                return probe.toAbsolutePath().toString();
            }
        } else if (ffmpegBin.endsWith("ffmpeg")) {
            Path probe = Path.of(ffmpegBin.substring(0, ffmpegBin.length() - "ffmpeg".length()) + "ffprobe");
            if (Files.isRegularFile(probe)) {
                return probe.toAbsolutePath().toString();
            }
        }
        return "ffprobe";
    }

    private SegmentMediaInfo probeSegmentInfo(String ffprobeBin, Path videoFile) {
        try {
            if (!Files.isRegularFile(videoFile) || Files.size(videoFile) == 0) {
                return SegmentMediaInfo.invalid();
            }
        } catch (IOException ex) {
            return SegmentMediaInfo.invalid();
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    ffprobeBin,
                    "-v", "error",
                    "-protocol_whitelist", "file",
                    "-f", "matroska,webm",
                    "-show_entries", "stream=codec_type,codec_name,width,height,sample_rate,channels",
                    "-of", "compact=p=0:nk=0",
                    videoFile.toAbsolutePath().toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            boolean finished = process.waitFor(10, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return SegmentMediaInfo.unprobed(true);
            }
            if (process.exitValue() != 0) {
                return SegmentMediaInfo.invalid();
            }
            return parseCompactStreamProbeOutput(output);
        } catch (Exception ignored) {
            // If ffprobe is not installed separately, let ffmpeg inspect the file directly
            return SegmentMediaInfo.unprobed(true);
        }
    }

    static SegmentMediaInfo parseCompactStreamProbeOutput(String output) {
        if (!StringUtils.hasText(output)) {
            return SegmentMediaInfo.invalid();
        }
        boolean hasVideo = false;
        String videoCodec = "";
        int width = 0;
        int height = 0;
        boolean hasAudio = false;
        String audioCodec = "";
        int sampleRate = 0;
        int channels = 0;

        for (String rawLine : output.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            String streamType = "";
            String codecName = "";
            int streamWidth = 0;
            int streamHeight = 0;
            int streamSampleRate = 0;
            int streamChannels = 0;
            for (String token : line.split("\\|")) {
                int eq = token.indexOf('=');
                if (eq <= 0 || eq >= token.length() - 1) {
                    continue;
                }
                String key = token.substring(0, eq).trim();
                String val = token.substring(eq + 1).trim();
                switch (key) {
                    case "codec_type" -> streamType = val.toLowerCase(Locale.ROOT);
                    case "codec_name" -> codecName = val.toLowerCase(Locale.ROOT);
                    case "width" -> streamWidth = parsePositiveInt(val);
                    case "height" -> streamHeight = parsePositiveInt(val);
                    case "sample_rate" -> streamSampleRate = parsePositiveInt(val);
                    case "channels" -> streamChannels = parsePositiveInt(val);
                    default -> { }
                }
            }
            if ("video".equals(streamType) && !hasVideo) {
                hasVideo = true;
                videoCodec = codecName;
                width = streamWidth;
                height = streamHeight;
            } else if ("audio".equals(streamType) && !hasAudio) {
                hasAudio = true;
                audioCodec = codecName;
                sampleRate = streamSampleRate;
                channels = streamChannels;
            }
        }
        if (!hasVideo) {
            return SegmentMediaInfo.invalid();
        }
        return new SegmentMediaInfo(true, true, videoCodec, width, height, hasAudio, audioCodec, sampleRate, channels);
    }

    private static int parsePositiveInt(String raw) {
        try {
            int parsed = Integer.parseInt(raw);
            return parsed > 0 ? parsed : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private Integer probeVideoDurationSeconds(Path videoFile) {
        try {
            if (!Files.isRegularFile(videoFile) || Files.size(videoFile) == 0) {
                return null;
            }
        } catch (IOException ex) {
            return null;
        }
        String ffprobeBin = resolveFfprobeExecutable();
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    ffprobeBin,
                    "-v", "error",
                    "-show_entries", "format=duration",
                    "-of", "default=noprint_wrappers=1:nokey=1",
                    videoFile.toAbsolutePath().toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            boolean finished = process.waitFor(10, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return null;
            }
            if (process.exitValue() != 0 || !StringUtils.hasText(output) || "N/A".equalsIgnoreCase(output)) {
                return null;
            }
            double seconds = Double.parseDouble(output);
            if (Double.isFinite(seconds) && seconds >= 0) {
                return (int) Math.round(seconds);
            }
            return null;
        } catch (Exception ignored) {
            return null;
        }
    }

    protected void runFfmpegMerge(Path tmpDir, List<Path> segments, Path outputMp4)
            throws IOException, InterruptedException {
        Map<Path, SegmentMediaInfo> cached = probedSegmentCache.get();
        runFfmpegMerge(tmpDir, segments, outputMp4, cached != null ? cached : Map.of());
    }

    private void runFfmpegMerge(
            Path tmpDir,
            List<Path> segments,
            Path outputMp4,
            Map<Path, SegmentMediaInfo> preProbed)
            throws IOException, InterruptedException {
        String ffmpegBin = resolveFfmpegExecutable();
        String ffprobeBin = resolveFfprobeExecutable();
        Files.createDirectories(tmpDir);

        List<Path> validSegments = new ArrayList<>();
        Map<Path, SegmentMediaInfo> segmentInfos = new HashMap<>(preProbed);
        for (Path seg : segments) {
            SegmentMediaInfo info = segmentInfos.computeIfAbsent(seg, p -> probeSegmentInfo(ffprobeBin, p));
            if (info.hasVideo()) {
                validSegments.add(seg);
            } else {
                log.warn("Skipping invalid/empty video segment without video stream: {}", seg.getFileName());
            }
        }
        if (validSegments.isEmpty()) {
            throw new IOException("No valid video stream found in uploaded recording segments");
        }

        if (validSegments.size() == 1) {
            Path single = validSegments.get(0);
            transcodeNormalizedSegment(ffmpegBin, tmpDir, single, outputMp4, true, segmentInfos.get(single));
            return;
        }

        // Fallback path when segments cannot be stream-copied: normalize sequentially with bounded memory,
        // then losslessly concatenate the normalized MP4 parts via ffmpeg concat demuxer.
        List<Path> normalizedParts = new ArrayList<>();
        try {
            for (int i = 0; i < validSegments.size(); i++) {
                Path seg = validSegments.get(i);
                Path partFile = tmpDir.resolve(String.format("norm-%05d.mp4", i)).normalize();
                try {
                    transcodeNormalizedSegment(ffmpegBin, tmpDir, seg, partFile, false, segmentInfos.get(seg));
                    if (Files.isRegularFile(partFile) && Files.size(partFile) > 0) {
                        normalizedParts.add(partFile);
                    }
                } catch (IOException segEx) {
                    if (segEx.getMessage() != null && segEx.getMessage().contains("Cannot run program")) {
                        throw segEx;
                    }
                    log.warn("Skipping corrupted segment {} during sequential normalization: {}",
                            seg.getFileName(), segEx.getMessage());
                }
            }
            if (normalizedParts.isEmpty()) {
                throw new IOException("All recording segments failed normalization");
            }
            if (normalizedParts.size() == 1) {
                Files.move(normalizedParts.get(0), outputMp4, StandardCopyOption.REPLACE_EXISTING);
                runFaststartRemux(ffmpegBin, tmpDir, outputMp4);
                return;
            }

            Path concatList = tmpDir.resolve("concat-list.txt");
            writeConcatListFile(concatList, normalizedParts);

            List<String> concatCommand = List.of(
                    ffmpegBin,
                    "-nostdin",
                    "-y",
                    "-protocol_whitelist", "file",
                    "-f", "concat",
                    "-safe", "0",
                    "-i", concatList.toAbsolutePath().toString(),
                    "-c", "copy",
                    "-movflags", "+faststart",
                    outputMp4.toAbsolutePath().toString());
            executeFfmpegCommand(concatCommand, tmpDir.resolve("ffmpeg-merge.log"), outputMp4);
        } finally {
            Files.deleteIfExists(tmpDir.resolve("concat-list.txt"));
            for (Path part : normalizedParts) {
                Files.deleteIfExists(part);
            }
        }
    }

    private static void writeConcatListFile(Path concatList, List<Path> files) throws IOException {
        StringBuilder listContent = new StringBuilder();
        for (Path part : files) {
            String normalizedPath = part.toAbsolutePath().toString().replace('\\', '/').replace("'", "'\\''");
            listContent.append("file '").append(normalizedPath).append("'\n");
        }
        Files.writeString(concatList, listContent.toString(), StandardCharsets.UTF_8);
    }

    private void transcodeNormalizedSegment(
            String ffmpegBin,
            Path tmpDir,
            Path inputSeg,
            Path outputFile,
            boolean faststart,
            SegmentMediaInfo info) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(ffmpegBin);
        command.add("-nostdin");
        command.add("-y");
        command.add("-protocol_whitelist");
        command.add("file,lavfi");
        command.add("-f");
        command.add("matroska,webm");
        command.add("-i");
        command.add(inputSeg.toAbsolutePath().toString());
        boolean hasAudio = info == null || info.hasAudio();
        if (!hasAudio) {
            command.add("-f");
            command.add("lavfi");
            command.add("-i");
            command.add("anullsrc=r=48000:cl=stereo");
        }
        boolean alreadyTargetResolution = info != null && info.width() == 1280 && info.height() == 720;
        command.add("-vf");
        command.add(alreadyTargetResolution
                ? "setsar=1,fps=25,format=yuv420p"
                : "scale=1280:720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=25,format=yuv420p");
        command.add("-af");
        command.add("aresample=async=1:first_pts=0,aformat=sample_fmts=fltp:sample_rates=48000:channel_layouts=stereo");
        command.add("-map");
        command.add("0:v:0");
        command.add("-map");
        command.add(hasAudio ? "0:a:0" : "1:a:0");
        if (!hasAudio) {
            command.add("-shortest");
        }
        command.addAll(List.of(
                "-c:v", "libx264",
                "-pix_fmt", "yuv420p",
                "-preset", "ultrafast",
                "-tune", "zerolatency",
                "-crf", "28",
                "-threads", String.valueOf(Math.max(1, ffmpegThreads)),
                "-c:a", "aac",
                "-ac", "2",
                "-ar", "48000",
                "-b:a", "96k"));
        if (faststart) {
            command.add("-movflags");
            command.add("+faststart");
        }
        command.add(outputFile.toAbsolutePath().toString());
        executeFfmpegCommand(command, tmpDir.resolve("ffmpeg-merge.log"), outputFile);
    }

    private void runFaststartRemux(String ffmpegBin, Path tmpDir, Path mp4File)
            throws IOException, InterruptedException {
        Path tempFaststart = tmpDir.resolve("faststart.mp4");
        List<String> command = List.of(
                ffmpegBin,
                "-nostdin",
                "-y",
                "-i", mp4File.toAbsolutePath().toString(),
                "-c", "copy",
                "-movflags", "+faststart",
                tempFaststart.toAbsolutePath().toString());
        executeFfmpegCommand(command, tmpDir.resolve("ffmpeg-merge.log"), tempFaststart);
        Files.move(tempFaststart, mp4File, StandardCopyOption.REPLACE_EXISTING);
    }

    protected void executeFfmpegCommand(List<String> command, Path logFile, Path expectedOutput)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        pb.redirectOutput(logFile.toFile());
        Process process = pb.start();
        boolean finished = process.waitFor(FFMPEG_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            throw new IOException("FFmpeg timed out while merging interview recording");
        }
        if (process.exitValue() != 0 || !Files.isRegularFile(expectedOutput)) {
            String output = "";
            if (Files.isRegularFile(logFile)) {
                String raw = Files.readString(logFile, StandardCharsets.UTF_8);
                output = raw.length() > 4000 ? raw.substring(raw.length() - 4000) : raw;
            }
            throw new IOException("FFmpeg failed (exit=" + process.exitValue() + "): " + output);
        }
    }

    private InterviewSchedule authorizeRecordingStream(UUID scheduleId, UserPrincipal actor, String streamToken) {
        if (actor != null) {
            return requireCompanyHrSchedule(scheduleId, actor);
        }
        if (tokenService != null && StringUtils.hasText(streamToken)) {
            try {
                var payload = tokenService.parseRecordingStreamToken(streamToken);
                InterviewSchedule schedule = scheduleRepository.findWithDetailsById(scheduleId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
                UUID companyId = schedule.getRound().getRecruitment().getCompany_id();
                if (scheduleId.equals(payload.scheduleId()) && companyId.equals(payload.companyId())) {
                    return schedule;
                }
            } catch (Exception ex) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Liên kết phát video không hợp lệ hoặc đã hết hạn");
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ HR thuộc doanh nghiệp mới có quyền truy cập video phỏng vấn");
    }

    private InterviewSchedule requireCompanyHrSchedule(UUID scheduleId, UserPrincipal actor) {
        return requireCompanyHrSchedule(scheduleId, actor, false);
    }

    private InterviewSchedule requireCompanyHrSchedule(
            UUID scheduleId,
            UserPrincipal actor,
            boolean rejectClosedJob) {
        if (actor == null || !"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ HR thuộc doanh nghiệp mới có quyền truy cập video phỏng vấn");
        }
        InterviewSchedule schedule = scheduleRepository.findWithDetailsById(scheduleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
        UUID companyId = schedule.getRound().getRecruitment().getCompany_id();
        if (!actor.companyId().equals(companyId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập video phỏng vấn của công ty khác");
        }
        if (jobServiceClient != null && schedule.getRound().getRecruitment().getJob_id() != null) {
            UUID jobId = schedule.getRound().getRecruitment().getJob_id();
            JobServiceClient.JobDetails job = rejectClosedJob
                    ? jobServiceClient.getJobInternal(jobId)
                    : JobServiceClient.getJobInternalFailOpen(jobServiceClient, jobId);
            if (job != null) {
                JobServiceClient.verifyHrCanAccessJob(job, actor);
            }
            if (rejectClosedJob) {
                JobServiceClient.ensureJobNotClosed(job);
            }
        }
        return schedule;
    }

    static boolean hasEbmlMagicBytes(MultipartFile file) {
        if (file == null) {
            return false;
        }
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(4);
            return header.length == 4
                    && (header[0] & 0xFF) == 0x1A
                    && (header[1] & 0xFF) == 0x45
                    && (header[2] & 0xFF) == 0xDF
                    && (header[3] & 0xFF) == 0xA3;
        } catch (IOException ex) {
            return false;
        }
    }

    private Path resolveScheduleTmpDir(UUID scheduleId) {
        return recordingRoot.resolve("tmp").resolve(scheduleId.toString()).normalize();
    }

    private List<Path> listSegmentFiles(Path tmpDir) throws IOException {
        if (!Files.isDirectory(tmpDir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(tmpDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith("segment-")
                            && p.getFileName().toString().endsWith(".webm"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
    }

    private void deleteDirectoryQuietly(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
        } catch (IOException | UncheckedIOException ex) {
            log.debug("Could not clean temporary recording directory {}: {}", dir, ex.getMessage());
        }
    }
}
