package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.service.CVService;
import com.example.profileservice.service.FileOwnershipService;
import com.example.profileservice.service.FileUploadService;
import com.example.profileservice.service.MagicBytesValidator;
import com.example.profileservice.service.MinioFileUploadService;
import com.example.profileservice.service.ProfileVisibilityService;
import com.example.profileservice.service.SignedFileUrlService;
import com.example.profileservice.service.UploadLimitSettingsClient;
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

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;
    private final MinioFileUploadService minioFileUploadService;
    private UploadLimitSettingsClient uploadLimitSettingsClient;

    @Autowired(required = false)
    public void setUploadLimitSettingsClient(UploadLimitSettingsClient uploadLimitSettingsClient) {
        this.uploadLimitSettingsClient = uploadLimitSettingsClient;
    }
    private final CVService cvService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private ProfileVisibilityService profileVisibilityService;

    @Autowired(required = false)
    private SignedFileUrlService signedFileUrlService;

    @Autowired(required = false)
    private FileOwnershipService fileOwnershipService;

    public record FileUploadResponse(String url, String signedUrl) {
        public FileUploadResponse(String url) {
            this(url, null);
        }
    }

    @Operation(summary = "Tải lên tệp")
    @PostMapping
    public ResponseEntity<ApiResponse<FileUploadResponse>> upload(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "category", required = false) String category,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Thiếu tệp tải lên"));
        }
        boolean isAvatar = "avatar".equalsIgnoreCase(category != null ? category.trim() : null);
        String url;
        MagicBytesValidator.FileType detected;
        long sizeBytes;
        try {
            byte[] bytes = file.getBytes();
            sizeBytes = bytes.length;
            detected = MagicBytesValidator.detect(bytes).orElse(null);
            if (detected == null) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận PDF, JPG, PNG"));
            }
            long maxAvatarBytes = uploadLimitSettingsClient != null
                    ? uploadLimitSettingsClient.getMaxAvatarSizeBytes()
                    : MinioFileUploadService.MAX_AVATAR_BYTES;
            long maxCertBytes = uploadLimitSettingsClient != null
                    ? uploadLimitSettingsClient.getMaxCertificateSizeBytes()
                    : FileUploadService.MAX_SIZE_BYTES;
            if (detected == MagicBytesValidator.FileType.JPG || detected == MagicBytesValidator.FileType.PNG) {
                url = isAvatar
                        ? minioFileUploadService.store(file, maxAvatarBytes)
                        : minioFileUploadService.store(file, maxCertBytes);
            } else if (isAvatar) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Ảnh đại diện chỉ chấp nhận định dạng JPG hoặc PNG"));
            } else {
                url = fileUploadService.store(file, maxCertBytes);
            }
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Không thể đọc nội dung tệp tải lên"));
        }
        UUID uploaderId = resolveUserId(userIdHeader);
        if (uploaderId != null) {
            String mimeType = switch (detected) {
                case JPG -> "image/jpeg";
                case PNG -> "image/png";
                case PDF -> "application/pdf";
            };
            String purpose = isAvatar ? "AVATAR" : "CERTIFICATE";
            if (fileOwnershipService != null) {
                fileOwnershipService.recordUploadedFile(
                        uploaderId, url, file.getOriginalFilename(), mimeType, sizeBytes, purpose);
            } else if (jdbcTemplate != null) {
                try {
                    String safeName = file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank()
                            ? file.getOriginalFilename().trim()
                            : url;
                    if (safeName.length() > 255) {
                        safeName = safeName.substring(safeName.length() - 255);
                    }
                    jdbcTemplate.update(
                            "INSERT INTO files (user_id, filename, content_type, size_bytes, storage_path, purpose) "
                                    + "VALUES (?, ?, ?, ?, ?, ?)",
                            uploaderId, safeName, mimeType, Math.max(1L, sizeBytes), url, purpose);
                } catch (Exception ignored) {
                }
            }
        }
        String signedUrl = signedFileUrlService != null
                ? signedFileUrlService.createSignedUrl(url, SignedFileUrlService.DEFAULT_TTL_SECONDS)
                : null;
        return ResponseEntity.ok(ApiResponse.success("Tải tệp lên thành công", new FileUploadResponse(url, signedUrl)));
    }

    @Operation(summary = "Lấy thông tin sign tệp URL")
    @GetMapping("/sign")
    public ResponseEntity<ApiResponse<FileUploadResponse>> signFileUrl(
            @RequestParam("path") String path,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        if (path == null || path.isBlank() || path.contains("..")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Đường dẫn tệp không hợp lệ"));
        }
        String cleanName = path.trim();
        if (cleanName.startsWith("/api/v1/files/")) {
            cleanName = cleanName.substring("/api/v1/files/".length());
        } else if (cleanName.startsWith("/files/")) {
            cleanName = cleanName.substring("/files/".length());
        }
        if (cleanName.startsWith("minio/cvs/") && cleanName.endsWith(".pdf")) {
            UUID userId = resolveUserId(userIdHeader);
            String cvIdStr = cleanName.substring("minio/cvs/".length(), cleanName.length() - 4);
            try {
                if (!cvService.canAccessCVPdf(userId, UUID.fromString(cvIdStr))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập tệp này"));
                }
            } catch (IllegalArgumentException e) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Mã CV không hợp lệ"));
            }
        } else if (cleanName.startsWith("minio/")) {
            String minioObject = cleanName.substring("minio/".length());
            if (minioObject.isBlank() || minioObject.contains("/") || !canAccessCertificateFile(minioObject, userIdHeader, roleHeader)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập tệp này"));
            }
        } else if (cleanName.contains("/") || !canAccessCertificateFile(cleanName, userIdHeader, roleHeader)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập tệp này"));
        }
        String signed = signedFileUrlService != null
                ? signedFileUrlService.createSignedUrl(cleanName, SignedFileUrlService.DEFAULT_TTL_SECONDS)
                : "/api/v1/files/" + cleanName;
        return ResponseEntity.ok(ApiResponse.success("Tạo liên kết tải tệp thành công", new FileUploadResponse(signed)));
    }

    @Operation(summary = "Tải xuống tệp")
    @GetMapping("/{storedName}")
    public ResponseEntity<Resource> download(
            @PathVariable String storedName,
            @RequestParam(value = "exp", required = false) Long exp,
            @RequestParam(value = "sig", required = false) String sig,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        if (storedName == null || storedName.contains("..")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        boolean validSigned = signedFileUrlService != null
                && signedFileUrlService.isValidSignature(storedName, exp, sig);
        if (!validSigned && !canAccessCertificateFile(storedName, userIdHeader, roleHeader)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Path path = fileUploadService.resolve(storedName);
        var builder = ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff");
        if (storedName.endsWith(".pdf")) {
            builder = builder.header("Content-Disposition", "attachment; filename=\"" + storedName + "\"");
        }
        return builder
                .contentType(mediaTypeFor(storedName))
                .body(new FileSystemResource(path));
    }

    private boolean canAccessCertificateFile(String storedName, Object userIdHeader, String roleHeader) {
        if (jdbcTemplate == null || storedName == null || storedName.isBlank()) {
            return false;
        }
        String localUrl = "/api/v1/files/" + storedName;
        String minioUrl = "/api/v1/files/minio/" + storedName;
        String suffixPattern = "%/" + escapeSqlLike(storedName);

        UUID requesterId = resolveUserId(userIdHeader);
        String role = resolveRole(roleHeader);
        boolean isPrivileged = "ADMIN".equals(role) || "STAFF".equals(role);

        List<UUID> uploadedOwners = queryOwnerIdsQuietly(
                "SELECT user_id FROM files WHERE storage_path = ? OR storage_path = ? OR storage_path LIKE ? ESCAPE '\\'",
                localUrl, minioUrl, suffixPattern);

        List<UUID> certOwners = intersectWithUploadedOwners(queryOwnerIds(
                "SELECT user_id FROM certificates WHERE file_url = ? OR file_url = ? OR file_url LIKE ? ESCAPE '\\'",
                localUrl, minioUrl, suffixPattern), uploadedOwners);
        if (certOwners == null) {
            return false;
        }
        if (!certOwners.isEmpty()) {
            return hasProfileAccess(certOwners, requesterId, role, isPrivileged, false);
        }

        List<UUID> avatarOwners = intersectWithUploadedOwners(queryOwnerIds(
                "SELECT user_id FROM candidate_profiles WHERE avatar_url = ? OR avatar_url = ? OR avatar_url LIKE ? ESCAPE '\\'",
                localUrl, minioUrl, suffixPattern), uploadedOwners);
        if (avatarOwners == null) {
            return false;
        }
        if (!avatarOwners.isEmpty() && hasProfileAccess(avatarOwners, requesterId, role, isPrivileged, true)) {
            return true;
        }

        String jsonLocalPattern = "%" + escapeSqlLike(localUrl) + "%";
        String jsonMinioPattern = "%" + escapeSqlLike(minioUrl) + "%";
        if (isPrivileged || requesterId != null) {
            List<UUID> cvAvatarOwners = intersectWithUploadedOwners(queryPairOwners(
                    "SELECT user_id FROM cvs WHERE CAST(header_json AS VARCHAR) LIKE ? ESCAPE '\\' "
                            + "OR CAST(header_json AS VARCHAR) LIKE ? ESCAPE '\\'",
                    jsonLocalPattern, jsonMinioPattern), uploadedOwners);
            if (cvAvatarOwners != null && !cvAvatarOwners.isEmpty()
                    && hasProfileAccess(cvAvatarOwners, requesterId, role, isPrivileged, false)) {
                return true;
            }
        } else {
            List<UUID> publicCvAvatarOwners = intersectWithUploadedOwners(queryPairOwners(
                    "SELECT user_id FROM cvs WHERE is_public = true AND "
                            + "(CAST(header_json AS VARCHAR) LIKE ? ESCAPE '\\' "
                            + "OR CAST(header_json AS VARCHAR) LIKE ? ESCAPE '\\')",
                    jsonLocalPattern, jsonMinioPattern), uploadedOwners);
            if (publicCvAvatarOwners != null && !publicCvAvatarOwners.isEmpty()
                    && hasProfileAccess(publicCvAvatarOwners, null, role, false, true)) {
                return true;
            }
        }

        List<UUID> visibleMediaOwners = intersectWithUploadedOwners(queryOwnerIds(
                "SELECT p.user_id FROM portfolio_media m JOIN portfolio_projects p ON m.project_id = p.id "
                        + "WHERE p.visible = true AND (m.url = ? OR m.url = ? OR m.url LIKE ? ESCAPE '\\')",
                localUrl, minioUrl, suffixPattern), uploadedOwners);
        if (visibleMediaOwners == null) {
            return false;
        }
        if (!visibleMediaOwners.isEmpty() && hasProfileAccess(visibleMediaOwners, requesterId, role, isPrivileged, true)) {
            return true;
        }

        if (isPrivileged || requesterId != null) {
            List<UUID> hiddenMediaOwners = intersectWithUploadedOwners(queryOwnerIds(
                    "SELECT p.user_id FROM portfolio_media m JOIN portfolio_projects p ON m.project_id = p.id "
                            + "WHERE p.visible = false AND (m.url = ? OR m.url = ? OR m.url LIKE ? ESCAPE '\\')",
                    localUrl, minioUrl, suffixPattern), uploadedOwners);
            if (hiddenMediaOwners != null && !hiddenMediaOwners.isEmpty()) {
                if (isPrivileged) {
                    return true;
                }
                for (UUID ownerId : hiddenMediaOwners) {
                    if (requesterId.equals(ownerId)) {
                        return true;
                    }
                }
            }
            if (uploadedOwners != null && !uploadedOwners.isEmpty()) {
                if (isPrivileged) {
                    return true;
                }
                return uploadedOwners.contains(requesterId);
            }
        }
        return false;
    }

    private List<UUID> queryOwnerIdsQuietly(String sql, String localUrl, String minioUrl, String suffixPattern) {
        try {
            List<UUID> ids = jdbcTemplate.queryForList(sql, UUID.class, localUrl, minioUrl, suffixPattern);
            return ids != null ? ids : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static List<UUID> intersectWithUploadedOwners(List<UUID> assetOwners, List<UUID> uploadedOwners) {
        if (assetOwners == null || uploadedOwners == null || uploadedOwners.isEmpty()) {
            return assetOwners;
        }
        return assetOwners.stream().filter(uploadedOwners::contains).toList();
    }

    private List<UUID> queryOwnerIds(String sql, String localUrl, String minioUrl, String suffixPattern) {
        try {
            List<UUID> ids = jdbcTemplate.queryForList(sql, UUID.class, localUrl, minioUrl, suffixPattern);
            return ids != null ? ids : List.of();
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<UUID> queryPairOwners(String sql, String firstPattern, String secondPattern) {
        try {
            List<UUID> ids = jdbcTemplate.queryForList(sql, UUID.class, firstPattern, secondPattern);
            return ids != null ? ids : List.of();
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean hasProfileAccess(
            List<UUID> ownerIds,
            UUID requesterId,
            String role,
            boolean isPrivileged,
            boolean allowAnonymousPublic) {
        if (ownerIds == null || ownerIds.isEmpty()) {
            return false;
        }
        if (isPrivileged) {
            return true;
        }
        for (UUID ownerId : ownerIds) {
            if (ownerId == null) {
                continue;
            }
            if (requesterId != null && requesterId.equals(ownerId)) {
                return true;
            }
            if (requesterId == null) {
                if (allowAnonymousPublic && isOwnerProfilePublic(ownerId)) {
                    return true;
                }
                continue;
            }
            if (profileVisibilityService != null && profileVisibilityService.canViewProfile(requesterId, ownerId, role)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOwnerProfilePublic(UUID ownerId) {
        if (profileVisibilityService != null && profileVisibilityService.isPublicProfile(ownerId)) {
            return true;
        }
        if (jdbcTemplate == null || ownerId == null) {
            return false;
        }
        try {
            List<String> vis = jdbcTemplate.queryForList(
                    "SELECT visibility FROM candidate_profiles WHERE user_id = ?",
                    String.class,
                    ownerId);
            return vis != null && vis.stream().anyMatch(v -> "PUBLIC".equalsIgnoreCase(v));
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String escapeSqlLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    @Operation(summary = "Tải xuống từ minio")
    @GetMapping("/minio/{storedName:.+}")
    public ResponseEntity<Resource> downloadFromMinio(
            @PathVariable String storedName,
            @RequestParam(value = "exp", required = false) Long exp,
            @RequestParam(value = "sig", required = false) String sig,
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        if (storedName == null || storedName.contains("..")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        boolean validSigned = signedFileUrlService != null
                && signedFileUrlService.isValidSignature("minio/" + storedName, exp, sig);
        // Check authorization for CV PDFs (stored as "cvs/{uuid}.pdf")
        if (!validSigned && storedName.startsWith("cvs/") && storedName.endsWith(".pdf")) {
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
        } else if (!validSigned && (storedName.contains("/") || !canAccessCertificateFile(storedName, userIdHeader, roleHeader))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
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
