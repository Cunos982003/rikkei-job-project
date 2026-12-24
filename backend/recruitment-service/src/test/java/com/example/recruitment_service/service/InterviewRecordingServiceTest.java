package com.example.recruitment_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

        MockMultipartFile seg0 = new MockMultipartFile("file", "s0.webm", "video/webm", "PART1-".getBytes());
        MockMultipartFile seg1 = new MockMultipartFile("file", "s1.webm", "video/webm", "PART2".getBytes());

        InterviewRecordingResponse up0 = recordingService.uploadSegment(schedule.getId(), 0, seg0, hrActor);
        InterviewRecordingResponse up1 = recordingService.uploadSegment(schedule.getId(), 1, seg1, hrActor);

        assertThat(up0.recordingStatus()).isEqualTo(InterviewRecordingStatus.RECORDING);
        assertThat(up1.uploadedSegmentsCount()).isEqualTo(2);

        InterviewRecordingResponse finalized = recordingService.finalizeRecording(schedule.getId(), 125, hrActor);
        assertThat(finalized.recordingStatus()).isEqualTo(InterviewRecordingStatus.READY);
        assertThat(finalized.recordingDurationSeconds()).isEqualTo(125);
        assertThat(finalized.recordingSizeBytes()).isEqualTo(11L);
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

        MockMultipartFile seg = new MockMultipartFile("file", "s0.webm", "video/webm", "abc".getBytes());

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
}
