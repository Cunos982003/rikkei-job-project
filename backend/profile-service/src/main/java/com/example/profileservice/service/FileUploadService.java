package com.example.profileservice.service;

import com.example.profileservice.exception.InvalidFileException;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class FileUploadService {

    public static final long MAX_SIZE_BYTES = 5L * 1024 * 1024;
    public static final String URL_PREFIX = "/api/v1/files/";

    private static final Logger log = LoggerFactory.getLogger(FileUploadService.class);

    private final Path uploadDir;
    private final FileUploadMetrics fileUploadMetrics;

    public FileUploadService(@Value("${app.upload.dir:uploads}") String uploadDir) {
        this(uploadDir, null);
    }

    @Autowired
    public FileUploadService(
            @Value("${app.upload.dir:uploads}") String uploadDir,
            @Autowired(required = false) FileUploadMetrics fileUploadMetrics) {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.fileUploadMetrics = fileUploadMetrics;
    }

    /**
     * Validates the upload and writes it under a generated name.
     *
     * @return the URL the stored file is reachable at
     */
    public String store(MultipartFile file) {
        return store(file, MAX_SIZE_BYTES);
    }

    public String store(MultipartFile file, long maxSizeBytes) {
        Timer.Sample sample = fileUploadMetrics != null ? fileUploadMetrics.startTimer() : null;
        try {
            if (file == null || file.isEmpty()) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Tệp tải lên rỗng");
            }
            long effectiveMax = maxSizeBytes > 0 ? maxSizeBytes : MAX_SIZE_BYTES;
            if (file.getSize() > effectiveMax) {
                recordUploadError(FileUploadMetrics.REASON_SIZE_EXCEEDED);
                long maxMb = Math.max(1L, effectiveMax / (1024L * 1024L));
                throw new InvalidFileException("Tệp vượt quá dung lượng cho phép (tối đa " + maxMb + "MB)");
            }

            byte[] content;
            try {
                content = file.getBytes();
            } catch (IOException e) {
                recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                throw new InvalidFileException("Không thể đọc nội dung tệp tải lên");
            }

            com.example.profileservice.service.MagicBytesValidator.FileType type = com.example.profileservice.service.MagicBytesValidator.detect(content)
                    .orElseThrow(() -> {
                        recordUploadError(FileUploadMetrics.REASON_INVALID_FORMAT);
                        return new InvalidFileException(
                                "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận PDF, JPG, PNG");
                    });

            String fileId = UUID.randomUUID().toString();
            String storedName = fileId + "." + type.extension();
            try {
                Files.createDirectories(uploadDir);
                Files.write(uploadDir.resolve(storedName), content);
            } catch (IOException e) {
                throw new InvalidFileException("Không thể lưu tệp tải lên");
            }

            log.info("File uploaded [fileId={}, sizeBytes={}, fileType={}]",
                    fileId, content.length, type.extension());
            return URL_PREFIX + storedName;
        } finally {
            if (fileUploadMetrics != null) {
                fileUploadMetrics.stopTimer(sample);
            }
        }
    }

    private void recordUploadError(String reason) {
        if (fileUploadMetrics != null) {
            fileUploadMetrics.incrementError(reason);
        }
    }

    public Path resolve(String storedName) {
        if (storedName == null || !storedName.matches("[0-9a-fA-F-]{36}\\.(pdf|jpg|png)")) {
            throw new InvalidFileException("Tên tệp không hợp lệ");
        }
        Path resolved = uploadDir.resolve(storedName).normalize();
        if (!resolved.startsWith(uploadDir) || !Files.exists(resolved)) {
            throw new InvalidFileException("Không tìm thấy tệp");
        }
        return resolved;
    }
}
