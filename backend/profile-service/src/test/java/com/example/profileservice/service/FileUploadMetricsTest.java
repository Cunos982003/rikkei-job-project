package com.example.profileservice.service;

import com.example.profileservice.exception.InvalidFileException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.minio.MinioClient;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileUploadMetricsTest {

    @TempDir
    Path uploadDir;

    private static byte[] pngOfSize(int size) {
        byte[] content = new byte[size];
        System.arraycopy(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A},
                0, content, 0, 8);
        return content;
    }

    @Test
    void recordsTimerAndHistogramOnSuccessfulUpload() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FileUploadMetrics metrics = new FileUploadMetrics(registry);
        MinioClient minioClient = mock(MinioClient.class);
        when(minioClient.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        MinioFileUploadService service = new MinioFileUploadService(
                minioClient, "rikkei-bucket", uploadDir.toString(), metrics);
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", pngOfSize(1024));

        String url = service.store(file);

        assertThat(url).startsWith("/api/v1/files/minio/").endsWith(".png");
        Timer timer = registry.find("file_upload_seconds").timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
        assertThat(timer.takeSnapshot().histogramCounts()).isNotEmpty();
    }

    @Test
    void incrementsSizeExceededCounterWhenFileTooLarge() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FileUploadMetrics metrics = new FileUploadMetrics(registry);
        MinioClient minioClient = mock(MinioClient.class);

        MinioFileUploadService service = new MinioFileUploadService(
                minioClient, "rikkei-bucket", uploadDir.toString(), metrics);
        MockMultipartFile oversized = new MockMultipartFile(
                "file", "huge.png", "image/png", pngOfSize(6 * 1024 * 1024));

        assertThatThrownBy(() -> service.store(oversized))
                .isInstanceOf(InvalidFileException.class);

        Counter counter = registry.find("file_upload_errors_total")
                .tag("reason", FileUploadMetrics.REASON_SIZE_EXCEEDED)
                .counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void incrementsInvalidFormatCounterWhenUnsupportedType() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FileUploadMetrics metrics = new FileUploadMetrics(registry);
        MinioClient minioClient = mock(MinioClient.class);

        MinioFileUploadService service = new MinioFileUploadService(
                minioClient, "rikkei-bucket", uploadDir.toString(), metrics);
        MockMultipartFile invalid = new MockMultipartFile(
                "file", "script.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.store(invalid))
                .isInstanceOf(InvalidFileException.class);

        Counter counter = registry.find("file_upload_errors_total")
                .tag("reason", FileUploadMetrics.REASON_INVALID_FORMAT)
                .counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void incrementsMinioErrorCounterWhenMinioPutFails() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FileUploadMetrics metrics = new FileUploadMetrics(registry);
        MinioClient minioClient = mock(MinioClient.class);
        when(minioClient.putObject(any(PutObjectArgs.class)))
                .thenThrow(new RuntimeException("MinIO unavailable"));

        MinioFileUploadService service = new MinioFileUploadService(
                minioClient, "rikkei-bucket", uploadDir.toString(), metrics);
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", pngOfSize(512));

        String url = service.store(file);

        assertThat(url).startsWith("/api/v1/files/minio/").endsWith(".png");
        Counter counter = registry.find("file_upload_errors_total")
                .tag("reason", FileUploadMetrics.REASON_MINIO_ERROR)
                .counter();
        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void writesReadsAndDeletesLocallyWithoutCallingMinioWhenDisabled() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FileUploadMetrics metrics = new FileUploadMetrics(registry);
        MinioClient minioClient = mock(MinioClient.class);

        MinioFileUploadService service = new MinioFileUploadService(
                minioClient, "rikkei-bucket", uploadDir.toString(), metrics, false);
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", pngOfSize(512));

        String url = service.store(file);
        assertThat(url).startsWith("/api/v1/files/minio/").endsWith(".png");
        try (var stream = service.getObject(url)) {
            assertThat(stream.readAllBytes()).hasSize(512);
        }
        service.delete(url);

        org.mockito.Mockito.verifyNoInteractions(minioClient);
        assertThat(registry.find("file_upload_errors_total")
                .tag("reason", FileUploadMetrics.REASON_MINIO_ERROR)
                .counter()).isNull();
    }
}

