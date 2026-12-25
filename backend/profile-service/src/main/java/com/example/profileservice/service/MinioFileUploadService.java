package com.example.profileservice.service;

import com.example.profileservice.exception.InvalidFileException;
import io.micrometer.core.instrument.Timer;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class MinioFileUploadService {

    public static final long MAX_SIZE_BYTES = 5L * 1024 * 1024;
    public static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(MinioFileUploadService.class);

    private final MinioClient minioClient;
    private final String bucket;
    private final Path fallbackUploadDir;
    private final FileUploadMetrics fileUploadMetrics;
    private final boolean minioEnabled;

    public MinioFileUploadService(MinioClient minioClient,
                                  @Value("${app.minio.bucket}") String bucket) {
        this(minioClient, bucket, "uploads", null, true);
    }

    public MinioFileUploadService(MinioClient minioClient,
                                  @Value("${app.minio.bucket}") String bucket,
                                  @Value("${app.upload.dir:uploads}") String uploadDir) {
        this(minioClient, bucket, uploadDir, null, true);
    }

    public MinioFileUploadService(MinioClient minioClient,
                                  @Value("${app.minio.bucket}") String bucket,
                                  @Value("${app.upload.dir:uploads}") String uploadDir,
                                  FileUploadMetrics fileUploadMetrics) {
        this(minioClient, bucket, uploadDir, fileUploadMetrics, true);
    }

    @Autowired
    public MinioFileUploadService(@Autowired(required = false) MinioClient minioClient,
                                  @Value("${app.minio.bucket:portfolio}") String bucket,
                                  @Value("${app.upload.dir:uploads}") String uploadDir,
                                  @Autowired(required = false) FileUploadMetrics fileUploadMetrics,
                                  @Value("${app.minio.enabled:true}") boolean minioEnabled) {
        this.minioClient = minioClient;
        this.bucket = bucket;
        this.fallbackUploadDir = Paths.get(uploadDir != null && !uploadDir.isBlank() ? uploadDir : "uploads")
                .toAbsolutePath().normalize();
        this.fileUploadMetrics = fileUploadMetrics;
        this.minioEnabled = minioEnabled && minioClient != null;
    }

    /**
     * Validates the upload and writes it to MinIO.
     *
     * @return the URL the stored file is reachable at
     */
    public String store(MultipartFile file) {
        return store(file, MAX_SIZE_BYTES);
    }

    public String storeAvatar(MultipartFile file) {
        return store(file, MAX_AVATAR_BYTES);
    }

    public String store(MultipartFile file, long maxSizeBytes) {
        Timer.Sample sample = fileUploadMetrics != null ? fileUploadMetrics.startTimer() : null;
        try {
            if (file == null || file.isEmpty()) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Tệp tải lên rỗng");
            }
            if (file.getSize() > maxSizeBytes) {
                recordUploadError(FileUploadMetrics.REASON_SIZE_EXCEEDED);
                long maxMb = Math.max(1L, maxSizeBytes / (1024L * 1024L));
                throw new InvalidFileException("Tệp vượt quá dung lượng cho phép (tối đa " + maxMb + "MB)");
            }

            byte[] content;
            try {
                content = file.getBytes();
            } catch (Exception e) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Không thể đọc nội dung tệp tải lên");
            }

            MagicBytesValidator.FileType type = MagicBytesValidator.detect(content)
                    .orElseThrow(() -> {
                        recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                        return new InvalidFileException(
                                "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận JPG, PNG");
                    });

            // Only allow images for portfolio media
            if (type != MagicBytesValidator.FileType.JPG && type != MagicBytesValidator.FileType.PNG) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Chỉ chấp nhận JPG, PNG cho ảnh portfolio");
            }

            String fileId = UUID.randomUUID().toString();
            String storedName = fileId + "." + type.extension();
            writeObjectWithFallback(storedName, content, type.contentType());
            log.info("File uploaded [fileId={}, sizeBytes={}, fileType={}]",
                    fileId, content.length, type.extension());

            return "/api/v1/files/minio/" + storedName;
        } finally {
            if (fileUploadMetrics != null) {
                fileUploadMetrics.stopTimer(sample);
            }
        }
    }

    public void delete(String storedName) {
        if (storedName == null) {
            throw new InvalidFileException("Tên tệp không hợp lệ");
        }
        // Remove /files/ prefix if present
        String objectName = storedName.startsWith("/files/") ? storedName.substring(7) : storedName;
        // Remove /api/v1/files/minio/ prefix if present
        objectName = objectName.startsWith("/api/v1/files/minio/") ? objectName.substring(19) : objectName;
        // Remove leading / if present (for URLs like "/uuid.png")
        objectName = objectName.startsWith("/") ? objectName.substring(1) : objectName;

        log.debug("Deleting file from MinIO. Input: {}, After stripping prefixes: {}", storedName, objectName);

        // Validate the object name:
        // - Portfolio images: UUID + .jpg|.png (32-char no hyphens or 36-char with hyphens)
        // - CV PDFs: cvs/ + UUID + (-public)?.pdf (36-char with hyphens)
        boolean isPortfolioImage = objectName.matches("([0-9a-fA-F]{32}|[0-9a-fA-F-]{36})\\.(jpg|png)");
        boolean isCvPdf = objectName.matches("cvs/[0-9a-fA-F-]{36}(-public)?\\.pdf");
        if (!isPortfolioImage && !isCvPdf) {
            log.warn("Invalid filename format: {}", objectName);
            throw new InvalidFileException("Tên tệp không hợp lệ: " + objectName);
        }
        if (minioEnabled) {
            try {
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(bucket)
                                .object(objectName)
                                .build());
            } catch (Exception e) {
                log.warn("MinIO removeObject failed for '{}' ({}), attempting local fallback delete", objectName, e.getMessage());
            }
        }
        try {
            Path localPath = resolveLocalPath(objectName);
            Files.deleteIfExists(localPath);
        } catch (Exception e) {
            log.warn("Local fallback delete failed for '{}': {}", objectName, e.getMessage());
        }
    }

    /**
     * Store a file from InputStream with explicit content type.
     * @param objectName the object name/path in MinIO
     * @param inputStream the file content
     * @param contentType the MIME type
     * @return the URL the stored file is reachable at
     */
    public String store(String objectName, java.io.InputStream inputStream, String contentType) {
        Timer.Sample sample = fileUploadMetrics != null ? fileUploadMetrics.startTimer() : null;
        try {
            if (objectName == null || objectName.isBlank()) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Tên tệp không hợp lệ");
            }
            if (inputStream == null) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Nội dung tệp rỗng");
            }

            byte[] content;
            try {
                content = inputStream.readAllBytes();
            } catch (Exception e) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Không thể đọc nội dung tệp: " + e.getMessage());
            }

            writeObjectWithFallback(objectName, content, contentType);
            log.info("File uploaded [fileId={}, sizeBytes={}, fileType={}]",
                    extractFileId(objectName), content.length, contentType);

            return "/api/v1/files/minio/" + objectName;
        } finally {
            if (fileUploadMetrics != null) {
                fileUploadMetrics.stopTimer(sample);
            }
        }
    }

    /**
     * Get an InputStream for a file stored in MinIO.
     * @param storedName the stored name (e.g., "/files/{uuid}.jpg", "/api/v1/files/minio/{uuid}.jpg", or "cvs/{uuid}.pdf")
     * @return InputStream of the file
     */
    public java.io.InputStream getObject(String storedName) {
        if (storedName == null) {
            throw new InvalidFileException("Tên tệp không hợp lệ");
        }
        // Remove /files/ prefix if present
        String objectName = storedName.startsWith("/files/") ? storedName.substring(7) : storedName;
        // Remove /api/v1/files/minio/ prefix if present
        objectName = objectName.startsWith("/api/v1/files/minio/") ? objectName.substring(19) : objectName;
        // Remove leading / if present (for URLs like "/uuid.png")
        objectName = objectName.startsWith("/") ? objectName.substring(1) : objectName;

        log.debug("Getting file from MinIO. Input: {}, After stripping prefixes: {}", storedName, objectName);

        // Validate the object name:
        // - Portfolio images: UUID + .jpg|.png (32-char no hyphens or 36-char with hyphens)
        // - CV PDFs: cvs/ + UUID + (-public)?.pdf (36-char with hyphens)
        if (!objectName.matches("([0-9a-fA-F]{32}|[0-9a-fA-F-]{36})\\.(jpg|png)") &&
            !objectName.matches("cvs/[0-9a-fA-F-]{36}(-public)?\\.pdf")) {
            log.warn("Invalid filename format: {}", objectName);
            throw new InvalidFileException("Tên tệp không hợp lệ: " + objectName);
        }
        if (minioEnabled) {
            try {
                return minioClient.getObject(
                        GetObjectArgs.builder()
                                .bucket(bucket)
                                .object(objectName)
                                .build());
            } catch (Exception minioEx) {
                try {
                    Path localPath = resolveLocalPath(objectName);
                    if (Files.exists(localPath)) {
                        return Files.newInputStream(localPath);
                    }
                } catch (Exception localEx) {
                    log.warn("Local fallback read failed for '{}': {}", objectName, localEx.getMessage());
                }
                log.error("Failed to get file from MinIO and local fallback: {}", objectName, minioEx);
                throw new InvalidFileException("Không thể đọc tệp: " + minioEx.getMessage());
            }
        }
        try {
            Path localPath = resolveLocalPath(objectName);
            if (Files.exists(localPath)) {
                return Files.newInputStream(localPath);
            }
        } catch (Exception localEx) {
            log.warn("Local read failed for '{}': {}", objectName, localEx.getMessage());
        }
        throw new InvalidFileException("Không tìm thấy tệp: " + objectName);
    }

    private void writeObjectWithFallback(String objectName, byte[] content, String contentType) {
        if (minioEnabled) {
            try {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucket)
                                .object(objectName)
                                .stream(new ByteArrayInputStream(content), content.length, -1)
                                .contentType(contentType)
                                .build());
                return;
            } catch (Exception minioEx) {
                recordUploadError(FileUploadMetrics.REASON_MINIO_ERROR);
                log.warn("MinIO putObject unavailable for '{}' ({}), falling back to local dir '{}'",
                        objectName, minioEx.getMessage(), fallbackUploadDir);
            }
        }
        try {
            Path localPath = resolveLocalPath(objectName);
            if (localPath.getParent() != null) {
                Files.createDirectories(localPath.getParent());
            }
            Files.write(localPath, content);
        } catch (Exception localEx) {
            throw new InvalidFileException("Không thể lưu tệp tải lên: " + localEx.getMessage());
        }
    }

    private void recordUploadError(String reason) {
        if (fileUploadMetrics != null) {
            fileUploadMetrics.incrementError(reason);
        }
    }

    private String extractFileId(String objectName) {
        int slash = objectName.lastIndexOf('/');
        String name = slash >= 0 ? objectName.substring(slash + 1) : objectName;
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private Path resolveLocalPath(String objectName) {
        Path resolved = fallbackUploadDir.resolve(objectName).normalize();
        if (!resolved.startsWith(fallbackUploadDir)) {
            throw new InvalidFileException("Đường dẫn tệp không hợp lệ");
        }
        return resolved;
    }
}