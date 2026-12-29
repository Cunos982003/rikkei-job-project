package com.example.recruitment_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import com.example.recruitment_service.dto.InterviewRecordingResponse;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.security.UserPrincipal;

class InterviewRecordingServiceTest {
    private static final Instant FIXED_NOW = Instant.parse("2026-12-03T03:00:00Z");
    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID HR_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1");

    @TempDir
    Path tempDir;

    private InterviewScheduleRepository scheduleRepository;
    private InterviewRecordingService recordingService;
    private UserPrincipal hrActor;

    @BeforeEach
    void setUp() {
        scheduleRepository = mock(InterviewScheduleRepository.class);
        hrActor = new UserPrincipal(HR_ID, "HR", COMPANY_ID, "hr@rikkei.vn");
        recordingService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void runFfmpegMerge(Path tmpDir, List<Path> segments, Path outputMp4) throws IOException {
                StringBuilder merged = new StringBuilder();
                for (Path seg : segments) {
                    merged.append(Files.readString(seg, StandardCharsets.UTF_8));
                }
                Files.writeString(outputMp4, merged.toString(), StandardCharsets.UTF_8);
            }
        };
    }

    @Test
    void uploadFinalizeAndStreamRecording_mergesSegmentsAndSupportsHttpRange() {
        InterviewSchedule schedule = sampleSchedule();
        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile seg0 = new MockMultipartFile("file", "s0.webm", "video/webm", webmPayload("PART1-"));
        MockMultipartFile seg1 = new MockMultipartFile("file", "s1.webm", "video/webm", "PART2".getBytes());

        InterviewRecordingResponse up0 = recordingService.uploadSegment(schedule.getId(), 0, seg0, hrActor);
        InterviewRecordingResponse up1 = recordingService.uploadSegment(schedule.getId(), 1, seg1, hrActor);

        assertThat(up0.recordingStatus()).isEqualTo(InterviewRecordingStatus.RECORDING);
        assertThat(up1.uploadedSegmentsCount()).isEqualTo(2);

        InterviewRecordingResponse finalized = recordingService.finalizeRecording(schedule.getId(), 125, hrActor);
        assertThat(finalized.recordingStatus()).isEqualTo(InterviewRecordingStatus.READY);
        assertThat(finalized.recordingDurationSeconds()).isEqualTo(125);
        assertThat(finalized.recordingSizeBytes()).isEqualTo(15L);
        assertThat(Files.exists(tempDir.resolve(schedule.getId() + ".mp4"))).isTrue();
        assertThat(Files.exists(tempDir.resolve("tmp").resolve(schedule.getId().toString()))).isFalse();

        HttpHeaders rangeHeaders = new HttpHeaders();
        rangeHeaders.add(HttpHeaders.RANGE, "bytes=0-4");
        ResponseEntity<?> partial = recordingService.streamRecording(schedule.getId(), hrActor, rangeHeaders, false);
        assertThat(partial.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);

        ResponseEntity<?> downloadRes = recordingService.streamRecording(schedule.getId(), hrActor, new HttpHeaders(), true);
        assertThat(downloadRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloadRes.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment");
    }

    @Test
    void forbidsOtherCompanyHrFromUploadingOrStreamingRecording() {
        InterviewSchedule schedule = sampleSchedule();
        UserPrincipal otherHr = new UserPrincipal(UUID.randomUUID(), "HR", UUID.randomUUID(), "other@corp.vn");
        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));

        MockMultipartFile seg = new MockMultipartFile("file", "s0.webm", "video/webm", webmPayload("abc"));

        assertThatThrownBy(() -> recordingService.uploadSegment(schedule.getId(), 0, seg, otherHr))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThatThrownBy(() -> recordingService.streamRecording(schedule.getId(), otherHr, new HttpHeaders(), false))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void mergeSegmentsDistinguishesFfmpegFailureFromMissingBinary() {
        InterviewRecordingService failingService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void runFfmpegMerge(Path tmpDir, List<Path> segments, Path outputMp4) throws IOException {
                throw new IOException("FFmpeg failed (exit=1): Invalid data found when processing input");
            }
        };

        UUID scheduleId = UUID.randomUUID();
        Path tmpDir = tempDir.resolve("tmp").resolve(scheduleId.toString());
        assertThatThrownBy(() -> failingService.mergeSegments(
                        scheduleId,
                        1,
                        tmpDir,
                        List.of(tmpDir.resolve("s0.webm"), tmpDir.resolve("s1.webm"))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("VIDEO_MERGE_FAILED");
    }

    @Test
    void runFfmpegMergeRejectsEmptyZeroByteSegments() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        Path tmpDir = tempDir.resolve("tmp").resolve(scheduleId.toString());
        Files.createDirectories(tmpDir);
        Path emptySeg = Files.write(tmpDir.resolve("segment-00000.webm"), new byte[0]);

        InterviewRecordingService realMergeService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> realMergeService.runFfmpegMerge(
                        tmpDir,
                        List.of(emptySeg),
                        tempDir.resolve(scheduleId + ".mp4")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No valid video stream");
    }

    @Test
    void parsesCompactStreamProbeAndChecksWebmStreamCopyCompatibility() {
        String probeOut = """
                codec_name=vp8|codec_type=video|width=1280|height=720
                codec_name=opus|codec_type=audio|sample_rate=48000|channels=2
                """;
        var info = InterviewRecordingService.parseCompactStreamProbeOutput(probeOut);
        assertThat(info.probeExecuted()).isTrue();
        assertThat(info.hasVideo()).isTrue();
        assertThat(info.videoCodec()).isEqualTo("vp8");
        assertThat(info.width()).isEqualTo(1280);
        assertThat(info.height()).isEqualTo(720);
        assertThat(info.hasAudio()).isTrue();
        assertThat(info.audioCodec()).isEqualTo("opus");
        assertThat(info.sampleRate()).isEqualTo(48000);
        assertThat(info.channels()).isEqualTo(2);

        Path seg0 = tempDir.resolve("segment-00000.webm");
        Path seg1 = tempDir.resolve("segment-00001.webm");
        Path mp4Seg = tempDir.resolve("existing.mp4");
        var diffResInfo = new InterviewRecordingService.SegmentMediaInfo(
                true, true, "vp8", 640, 480, true, "opus", 48000, 2);
        var zeroRateOpusInfo = new InterviewRecordingService.SegmentMediaInfo(
                true, true, "vp8", 1280, 720, true, "opus", 0, 0);

        assertThat(InterviewRecordingService.areSegmentsWebmStreamCopyCompatible(
                List.of(seg0, seg1),
                Map.of(seg0, info, seg1, info))).isTrue();
        assertThat(InterviewRecordingService.areSegmentsWebmStreamCopyCompatible(
                List.of(seg0, seg1),
                Map.of(seg0, zeroRateOpusInfo, seg1, info))).isTrue();
        assertThat(InterviewRecordingService.areSegmentsWebmStreamCopyCompatible(
                List.of(seg0, seg1),
                Map.of(seg0, info, seg1, diffResInfo))).isFalse();
        assertThat(InterviewRecordingService.areSegmentsWebmStreamCopyCompatible(
                List.of(mp4Seg, seg1),
                Map.of(mp4Seg, info, seg1, info))).isFalse();
    }

    @Test
    void mergeSegmentsUsesFastWebmStreamCopyWhenHomogeneousWebmSegmentsAvailable() throws Exception {
        Assumptions.assumeTrue(isFfmpegAvailable(), "ffmpeg not available in test environment");

        UUID scheduleId = UUID.randomUUID();
        Path tmpDir = tempDir.resolve("tmp").resolve(scheduleId.toString());
        Files.createDirectories(tmpDir);
        Path seg0 = tmpDir.resolve("segment-00000.webm");
        Path seg1 = tmpDir.resolve("segment-00001.webm");
        generateTinyWebm(seg0);
        generateTinyWebm(seg1);

        InterviewRecordingService realMergeService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        Path merged = realMergeService.mergeSegments(scheduleId, 1, tmpDir, List.of(seg0, seg1));
        assertThat(merged.getFileName().toString()).isEqualTo(scheduleId + ".webm");
        assertThat(Files.isRegularFile(merged)).isTrue();
        assertThat(Files.size(merged)).isGreaterThan(0L);
    }

    @Test
    void streamRecordingWithDownloadConvertsReadyWebmToMp4AndPromotesSchedulePath() throws Exception {
        InterviewSchedule schedule = sampleSchedule();
        Path webmPath = Files.writeString(
                tempDir.resolve(schedule.getId() + ".webm"),
                "WEBM-CONTENT",
                StandardCharsets.UTF_8);
        schedule.setRecordingStatus(InterviewRecordingStatus.READY);
        schedule.setRecordingPath(webmPath.toString());
        schedule.setRecordingSizeBytes(Files.size(webmPath));

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewRecordingService convertStubService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void convertWebmToMp4(Path webmFile, Path mp4Output) throws IOException {
                Files.writeString(mp4Output, "CONVERTED-MP4-BYTES", StandardCharsets.UTF_8);
            }
        };

        // Playback stream (download=false) keeps serving WebM instantly without waiting
        ResponseEntity<?> playbackRes = convertStubService.streamRecording(
                schedule.getId(), hrActor, new HttpHeaders(), false);
        assertThat(playbackRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(playbackRes.getHeaders().getContentType().toString()).isEqualTo("video/webm");

        // Download (download=true) converts WebM -> MP4, promotes schedule path, and serves .mp4
        ResponseEntity<?> downloadRes = convertStubService.streamRecording(
                schedule.getId(), hrActor, new HttpHeaders(), true);
        assertThat(downloadRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloadRes.getHeaders().getContentType().toString()).isEqualTo("video/mp4");
        assertThat(downloadRes.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("rikkei-meet-" + schedule.getId() + ".mp4");
        assertThat(schedule.getRecordingPath()).endsWith(schedule.getId() + ".mp4");
        assertThat(Files.exists(tempDir.resolve(schedule.getId() + ".mp4"))).isTrue();
        assertThat(Files.exists(webmPath)).isFalse();
    }

    @Test
    void uploadSegment_throwsConflictAndDoesNotRevertProcessingDuringAutoFinalizeRace() throws Exception {
        InterviewSchedule staleReadSnapshot = sampleSchedule();
        staleReadSnapshot.setRecordingStatus(InterviewRecordingStatus.RECORDING);
        staleReadSnapshot.getSlot().setEndAt(FIXED_NOW.minusSeconds(3600));
        UUID scheduleId = staleReadSnapshot.getId();

        InterviewSchedule dbSchedule = sampleSchedule();
        dbSchedule.setId(scheduleId);
        dbSchedule.setRecordingStatus(InterviewRecordingStatus.RECORDING);
        dbSchedule.getSlot().setEndAt(FIXED_NOW.minusSeconds(3600));

        Path tmpDir = tempDir.resolve("tmp").resolve(scheduleId.toString());
        Files.createDirectories(tmpDir);
        Files.write(tmpDir.resolve("segment-00000.webm"), webmPayload("SEG0"));

        CountDownLatch autoFinalizeInSave = new CountDownLatch(1);
        CountDownLatch allowAutoFinalizeFinish = new CountDownLatch(1);
        CountDownLatch uploadReadStaleSnapshot = new CountDownLatch(1);

        // Dùng stubOnly() để tránh Mockito ghi invocation đồng thời từ 3 luồng gây lỗi/treo trên CI
        InterviewScheduleRepository raceRepo = mock(
                InterviewScheduleRepository.class,
                org.mockito.Mockito.withSettings().stubOnly());
        when(raceRepo.findStaleRecordingSchedules(any())).thenReturn(List.of(dbSchedule));
        when(raceRepo.findWithDetailsById(scheduleId)).thenAnswer(inv -> {
            uploadReadStaleSnapshot.countDown();
            return Optional.of(staleReadSnapshot);
        });
        when(raceRepo.findById(scheduleId)).thenReturn(Optional.of(dbSchedule));
        when(raceRepo.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule saved = inv.getArgument(0);
            if (saved.getRecordingStatus() == InterviewRecordingStatus.PROCESSING) {
                autoFinalizeInSave.countDown();
                allowAutoFinalizeFinish.await(15, TimeUnit.SECONDS);
            }
            return saved;
        });

        CountDownLatch mergeFinish = new CountDownLatch(1);
        InterviewRecordingService raceService = new InterviewRecordingService(
                raceRepo,
                null,
                null,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void runFfmpegMerge(Path dir, List<Path> segments, Path outputMp4) throws IOException {
                try {
                    if (!mergeFinish.await(15, TimeUnit.SECONDS)) {
                        return;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                }
                Files.writeString(outputMp4, "MERGED", StandardCharsets.UTF_8);
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> autoFuture = pool.submit(raceService::autoFinalizeAbandonedRecordings);
            assertThat(autoFinalizeInSave.await(15, TimeUnit.SECONDS)).isTrue();

            MockMultipartFile seg1 = new MockMultipartFile("file", "s1.webm", "video/webm", "SEG1".getBytes());
            Future<Throwable> uploadFuture = pool.submit(() -> {
                try {
                    raceService.uploadSegment(scheduleId, 1, seg1, hrActor);
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });

            // Đợi uploadSegment đọc snapshot stale (RECORDING) rồi tiến tới lock trong lúc autoFinalize đang save PROCESSING
            assertThat(uploadReadStaleSnapshot.await(15, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(50);
            allowAutoFinalizeFinish.countDown();
            autoFuture.get(15, TimeUnit.SECONDS);

            Throwable uploadErr = uploadFuture.get(15, TimeUnit.SECONDS);
            assertThat(uploadErr)
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
            assertThat(dbSchedule.getRecordingStatus()).isEqualTo(InterviewRecordingStatus.PROCESSING);
            assertThat(Files.exists(tmpDir.resolve("segment-00001.webm"))).isFalse();
        } finally {
            allowAutoFinalizeFinish.countDown();
            mergeFinish.countDown();
            raceService.shutdownAndAwaitExecutorsForTest();
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void scheduleBackgroundMp4Conversion_defersWebmDeletionUntilActiveStreamReadersClose() throws Exception {
        InterviewSchedule schedule = sampleSchedule();
        Path webmPath = Files.writeString(
                tempDir.resolve(schedule.getId() + ".webm"),
                "WEBM-STREAM-CONTENT",
                StandardCharsets.UTF_8);
        schedule.setRecordingStatus(InterviewRecordingStatus.READY);
        schedule.setRecordingPath(webmPath.toString());
        schedule.setRecordingSizeBytes(Files.size(webmPath));

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewRecordingService convertStubService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void convertWebmToMp4(Path webmFile, Path mp4Output) throws IOException {
                Files.writeString(mp4Output, "CONVERTED-MP4-BYTES", StandardCharsets.UTF_8);
            }
        };

        ResponseEntity<?> playbackRes = convertStubService.streamRecording(
                schedule.getId(), hrActor, new HttpHeaders(), false);
        assertThat(playbackRes.getBody()).isInstanceOf(Resource.class);

        try (InputStream activeStream = ((Resource) playbackRes.getBody()).getInputStream()) {
            ResponseEntity<?> downloadRes = convertStubService.streamRecording(
                    schedule.getId(), hrActor, new HttpHeaders(), true);
            assertThat(downloadRes.getHeaders().getContentType().toString()).isEqualTo("video/mp4");
            assertThat(Files.exists(tempDir.resolve(schedule.getId() + ".mp4"))).isTrue();
            assertThat(schedule.getRecordingPath()).endsWith(schedule.getId() + ".mp4");

            // Must NOT delete .webm while active reader stream is still open
            assertThat(Files.exists(webmPath)).isTrue();
            assertThat(new String(activeStream.readAllBytes(), StandardCharsets.UTF_8))
                    .isEqualTo("WEBM-STREAM-CONTENT");
        }

        // Once active reader stream closes, deferred .webm cleanup executes
        assertThat(Files.exists(webmPath)).isFalse();
    }

    @Test
    void scheduleBackgroundMp4Conversion_keepsWebmUntilLastConcurrentReaderCloses() throws Exception {
        InterviewSchedule schedule = sampleSchedule();
        Path webmPath = Files.writeString(
                tempDir.resolve(schedule.getId() + ".webm"),
                "WEBM-MULTI-READER",
                StandardCharsets.UTF_8);
        schedule.setRecordingStatus(InterviewRecordingStatus.READY);
        schedule.setRecordingPath(webmPath.toString());
        schedule.setRecordingSizeBytes(Files.size(webmPath));

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewRecordingService convertStubService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void convertWebmToMp4(Path webmFile, Path mp4Output) throws IOException {
                Files.writeString(mp4Output, "CONVERTED-MP4-BYTES", StandardCharsets.UTF_8);
            }
        };

        ResponseEntity<?> res1 = convertStubService.streamRecording(schedule.getId(), hrActor, new HttpHeaders(), false);
        ResponseEntity<?> res2 = convertStubService.streamRecording(schedule.getId(), hrActor, new HttpHeaders(), false);

        try (InputStream stream1 = ((Resource) res1.getBody()).getInputStream()) {
            try (InputStream stream2 = ((Resource) res2.getBody()).getInputStream()) {
                convertStubService.streamRecording(schedule.getId(), hrActor, new HttpHeaders(), true);
                assertThat(Files.exists(webmPath)).isTrue();
            }
            // stream2 closed, stream1 still open -> .webm must still exist
            assertThat(Files.exists(webmPath)).isTrue();
        }
        // Last reader closed -> deferred .webm cleanup completes
        assertThat(Files.exists(webmPath)).isFalse();
    }

    @Test
    void transcodeNormalizedSegment_capsFfmpegThreadsToConfiguredValue() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        Path tmpDir = tempDir.resolve("tmp").resolve(scheduleId.toString());
        Files.createDirectories(tmpDir);
        Path seg0 = Files.writeString(tmpDir.resolve("segment-00000.webm"), "FAKE-WEBM", StandardCharsets.UTF_8);
        Path outMp4 = tempDir.resolve(scheduleId + ".mp4");

        AtomicReference<List<String>> capturedCommand = new AtomicReference<>();
        InterviewRecordingService captureService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected void executeFfmpegCommand(List<String> command, Path logFile, Path expectedOutput)
                    throws IOException {
                capturedCommand.set(new ArrayList<>(command));
                Files.writeString(expectedOutput, "OUT-MP4", StandardCharsets.UTF_8);
            }
        };

        captureService.convertWebmToMp4(seg0, outMp4);

        List<String> cmd = capturedCommand.get();
        assertThat(cmd).isNotNull();
        int threadsIdx = cmd.indexOf("-threads");
        assertThat(threadsIdx).isGreaterThanOrEqualTo(0);
        assertThat(cmd.get(threadsIdx + 1)).isEqualTo("1");

        captureService.setFfmpegThreads(0);
        captureService.convertWebmToMp4(seg0, outMp4);
        assertThat(capturedCommand.get().get(capturedCommand.get().indexOf("-threads") + 1)).isEqualTo("1");

        captureService.setFfmpegThreads(2);
        captureService.convertWebmToMp4(seg0, outMp4);
        assertThat(capturedCommand.get().get(capturedCommand.get().indexOf("-threads") + 1)).isEqualTo("2");
    }

    @Test
    void executeFinalizeMerge_releasesScheduleLockWhenScheduleNotFound() throws Exception {
        InterviewSchedule schedule = sampleSchedule();
        UUID scheduleId = schedule.getId();
        when(scheduleRepository.findWithDetailsById(scheduleId))
                .thenReturn(Optional.of(schedule), Optional.of(schedule), Optional.empty());
        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile seg0 = new MockMultipartFile("file", "s0.webm", "video/webm", webmPayload("PART1"));
        recordingService.uploadSegment(scheduleId, 0, seg0, hrActor);

        assertThatThrownBy(() -> recordingService.finalizeRecording(scheduleId, 10, hrActor))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);

        when(scheduleRepository.findWithDetailsById(scheduleId)).thenReturn(Optional.of(schedule));
        MockMultipartFile seg1 = new MockMultipartFile("file", "s1.webm", "video/webm", "PART2".getBytes());

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> future = pool.submit(() -> {
                try {
                    recordingService.uploadSegment(scheduleId, 1, seg1, hrActor);
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });
            Throwable err = future.get(2, TimeUnit.SECONDS);
            assertThat(err)
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getStatus())
                    .isEqualTo(HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
        }
        assertThat(recordingService.hasScheduleLock(scheduleId)).isFalse();
    }

    @Test
    void streamRecording_rangeFallsBackCleanlyToPromotedMp4AndEvictsReaderState() throws Exception {
        InterviewSchedule schedule = sampleSchedule();
        UUID scheduleId = schedule.getId();
        Path webmPath = Files.writeString(
                tempDir.resolve(scheduleId + ".webm"),
                "012345678901234567890123456789",
                StandardCharsets.UTF_8);
        Path mp4Path = tempDir.resolve(scheduleId + ".mp4");
        schedule.setRecordingStatus(InterviewRecordingStatus.READY);
        schedule.setRecordingPath(webmPath.toString());
        schedule.setRecordingSizeBytes(Files.size(webmPath));

        when(scheduleRepository.findWithDetailsById(scheduleId)).thenReturn(Optional.of(schedule));

        InterviewRecordingService raceService = new InterviewRecordingService(
                scheduleRepository,
                tempDir.toString(),
                "ffmpeg",
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)) {
            @Override
            protected Path acquireWebmReaderForPath(UUID id, Path path) {
                try {
                    Files.writeString(mp4Path, "MP4-DATA!", StandardCharsets.UTF_8);
                    Files.deleteIfExists(webmPath);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
                return super.acquireWebmReaderForPath(id, path);
            }
        };

        HttpHeaders rangeHeaders = new HttpHeaders();
        rangeHeaders.add(HttpHeaders.RANGE, "bytes=0-3");
        ResponseEntity<?> res = raceService.streamRecording(scheduleId, hrActor, rangeHeaders, false);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(res.getHeaders().getContentType().toString()).isEqualTo("video/mp4");
        assertThat(res.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 0-3/9");
        assertThat(new String((byte[]) res.getBody(), StandardCharsets.UTF_8)).isEqualTo("MP4-");
        assertThat(raceService.hasWebmReaderState(scheduleId)).isFalse();

        // Out-of-range relative to promoted MP4 (9 bytes) returns 416 rather than 500 EOFException
        Files.writeString(webmPath, "012345678901234567890123456789", StandardCharsets.UTF_8);
        HttpHeaders outOfRangeHeaders = new HttpHeaders();
        outOfRangeHeaders.add(HttpHeaders.RANGE, "bytes=15-25");
        ResponseEntity<?> outOfRangeRes = raceService.streamRecording(scheduleId, hrActor, outOfRangeHeaders, false);
        assertThat(outOfRangeRes.getStatusCode()).isEqualTo(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
        assertThat(outOfRangeRes.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes */9");
        assertThat(raceService.hasWebmReaderState(scheduleId)).isFalse();
    }

    private static boolean isFfmpegAvailable() {
        try {
            Process p = new ProcessBuilder("ffmpeg", "-version").start();
            return p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void generateTinyWebm(Path target) throws Exception {
        Process p = new ProcessBuilder(
                "ffmpeg", "-nostdin", "-y",
                "-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=1",
                "-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo",
                "-t", "1",
                "-c:v", "libvpx", "-b:v", "200k",
                "-c:a", "libopus",
                target.toAbsolutePath().toString())
                .redirectErrorStream(true)
                .start();
        Assumptions.assumeTrue(p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0,
                "ffmpeg failed to synthesize test webm");
    }

    private InterviewSchedule sampleSchedule() {
        Recruitment rec = new Recruitment();
        rec.setId(UUID.randomUUID());
        rec.setCompany_id(COMPANY_ID);
        rec.setUser_id(UUID.randomUUID());

        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setRecruitment(rec);

        InterviewSlot slot = new InterviewSlot();
        slot.setId(UUID.randomUUID());
        slot.setRound(round);
        slot.setStartAt(FIXED_NOW);
        slot.setEndAt(FIXED_NOW.plusSeconds(3600));

        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setMeetUrl("/interviews/room/" + schedule.getId());
        schedule.setStatus(InterviewScheduleStatus.DONE);
        return schedule;
    }

    @Test
    void closedJobBlocksUploadAndFinalizeButAllowsReadAndList() {
        InterviewSchedule schedule = sampleSchedule();
        UUID jobId = UUID.randomUUID();
        schedule.getRound().getRecruitment().setJob_id(jobId);

        JobServiceClient jobClient = mock(JobServiceClient.class);
        when(jobClient.getJobInternal(jobId))
                .thenReturn(new JobServiceClient.JobDetails("CLOSED", FIXED_NOW, COMPANY_ID, List.of()));
        recordingService.setJobServiceClient(jobClient);

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        MockMultipartFile seg = new MockMultipartFile("file", "s0.webm", "video/webm", webmPayload("PART1"));

        assertThatThrownBy(() -> recordingService.uploadSegment(schedule.getId(), 0, seg, hrActor))
                .isInstanceOf(ApiException.class)
                .extracting("status", "code")
                .containsExactly(HttpStatus.CONFLICT, "JOB_CLOSED");

        assertThatThrownBy(() -> recordingService.finalizeRecording(schedule.getId(), 60, hrActor))
                .isInstanceOf(ApiException.class)
                .extracting("status", "code")
                .containsExactly(HttpStatus.CONFLICT, "JOB_CLOSED");

        assertThat(recordingService.getRecordingStatus(schedule.getId(), hrActor).scheduleId())
                .isEqualTo(schedule.getId());
        assertThat(recordingService.listRecordings(schedule.getId(), hrActor)).isEmpty();
    }

    @Test
    void uploadSegmentRejectsInvalidMagicBytesAndFailsClosedWhenJobServiceUnavailable() {
        InterviewSchedule schedule = sampleSchedule();
        UUID jobId = UUID.randomUUID();
        schedule.getRound().getRecruitment().setJob_id(jobId);

        JobServiceClient jobClient = mock(JobServiceClient.class);
        when(jobClient.getJobInternal(jobId))
                .thenReturn(new JobServiceClient.JobDetails("APPROVED", FIXED_NOW.plusSeconds(3600), COMPANY_ID, List.of()));
        recordingService.setJobServiceClient(jobClient);
        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));

        MockMultipartFile maliciousHtml = new MockMultipartFile(
                "file", "evil.webm", "video/webm", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> recordingService.uploadSegment(schedule.getId(), 0, maliciousHtml, hrActor))
                .isInstanceOf(ApiException.class)
                .extracting("status", "code")
                .containsExactly(HttpStatus.BAD_REQUEST, "INVALID_RECORDING_FORMAT");

        when(jobClient.getJobInternal(jobId))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Unavailable", "SERVICE_UNAVAILABLE"));

        MockMultipartFile validHeader = new MockMultipartFile("file", "s0.webm", "video/webm", webmPayload("PART1"));
        assertThatThrownBy(() -> recordingService.uploadSegment(schedule.getId(), 0, validHeader, hrActor))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static byte[] webmPayload(String tail) {
        byte[] suffix = tail.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[4 + suffix.length];
        out[0] = 0x1A;
        out[1] = 0x45;
        out[2] = (byte) 0xDF;
        out[3] = (byte) 0xA3;
        System.arraycopy(suffix, 0, out, 4, suffix.length);
        return out;
    }
}
