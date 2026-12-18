package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.service.CVService;
import com.example.profileservice.service.FileUploadService;
import com.example.profileservice.service.MagicBytesValidator;
import com.example.profileservice.service.MinioFileUploadService;
import com.example.profileservice.service.ProfileVisibilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;
    private final MinioFileUploadService minioFileUploadService;
    private final CVService cvService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private ProfileVisibilityService profileVisibilityService;

    public record FileUploadResponse(String url) {}

    @PostMapping
    public ResponseEntity<ApiResponse<FileUploadResponse>> upload(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "category", required = false) String category) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Thiếu tệp tải lên"));
        }
        boolean isAvatar = "avatar".equalsIgnoreCase(category != null ? category.trim() : null);
        String url;
        try {
            byte[] bytes = file.getBytes();
            MagicBytesValidator.FileType detected = MagicBytesValidator.detect(bytes).orElse(null);
            if (detected == null) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận PDF, JPG, PNG"));
            }
            if (detected == MagicBytesValidator.FileType.JPG || detected == MagicBytesValidator.FileType.PNG) {
                url = isAvatar ? minioFileUploadService.storeAvatar(file) : minioFileUploadService.store(file);
            } else if (isAvatar) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Ảnh đại diện chỉ chấp nhận định dạng JPG hoặc PNG"));
            } else {
                url = fileUploadService.store(file);
            }
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Không thể đọc nội dung tệp tải lên"));
        }
        return ResponseEntity.ok(ApiResponse.success("Tải tệp lên thành công", new FileUploadResponse(url)));
    }

    @GetMapping("/{storedName}")
    public ResponseEntity<Resource> download(
            @PathVariable String storedName,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        if (storedName == null || storedName.contains("..")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        Path path = fileUploadService.resolve(storedName);
        if (!canAccessCertificateFile(storedName, userIdHeader, roleHeader)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .contentType(mediaTypeFor(storedName))
                .body(new FileSystemResource(path));
    }

    private boolean canAccessCertificateFile(String storedName, Object userIdHeader, String roleHeader) {
        if (jdbcTemplate == null) {
            return true;
        }
        List<UUID> ownerIds;
        try {
            ownerIds = jdbcTemplate.queryForList(
                    "SELECT user_id FROM certificates WHERE file_url LIKE ?",
                    UUID.class,
                    "%" + storedName);
        } catch (Exception ignored) {
            return true;
        }
        if (ownerIds == null || ownerIds.isEmpty()) {
            return true;
        }
        UUID requesterId = resolveUserId(userIdHeader);
        String role = resolveRole(roleHeader);
        if ("ADMIN".equals(role) || "STAFF".equals(role) || "HR".equals(role) || "MENTOR".equals(role)) {
            return true;
        }
        for (UUID ownerId : ownerIds) {
            if (requesterId != null && requesterId.equals(ownerId)) {
                return true;
            }
            if (profileVisibilityService != null && profileVisibilityService.canViewProfile(requesterId, ownerId, role)) {
                return true;
            }
        }
        return false;
    }

    @GetMapping("/minio/{storedName:.+}")
    public ResponseEntity<Resource> downloadFromMinio(
            @PathVariable String storedName,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader) {
        if (storedName == null || storedName.contains("..")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        // Check authorization for CV PDFs (stored as "cvs/{uuid}.pdf")
        if (storedName.startsWith("cvs/") && storedName.endsWith(".pdf")) {
            UUID userId = resolveUserId(userIdHeader);
            String cvIdStr = storedName.substring(4, storedName.length() - 4); // Remove "cvs/" and ".pdf"
            UUID cvId;
            try {
                cvId = UUID.fromString(cvIdStr);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
            }

            // Check if user has access to this CV PDF
            if (!cvService.canAccessCVPdf(userId, cvId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
        }

        InputStream inputStream = minioFileUploadService.getObject("/files/" + storedName);
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .contentType(mediaTypeFor(storedName))
                .body(new InputStreamResource(inputStream));
    }

    private UUID resolveUserId(Object headerUserId) {
        if (headerUserId instanceof UUID uuid) {
            return uuid;
        }
        if (headerUserId instanceof String str && !str.isBlank()) {
            try {
                return UUID.fromString(str.trim());
            } catch (Exception ignored) {}
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String resolveRole(String roleHeader) {
        if (roleHeader != null && !roleHeader.isBlank()) {
            return roleHeader.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getAuthorities() != null) {
            return auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(a -> a != null && !a.isBlank() && !"ROLE_ANONYMOUS".equals(a))
                    .map(a -> a.trim().toUpperCase(Locale.ROOT).replace("ROLE_", ""))
                    .findFirst()
                    .orElse("");
        }
        return "";
    }

    private static MediaType mediaTypeFor(String storedName) {
        if (storedName.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (storedName.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        return MediaType.IMAGE_JPEG;
    }
}
