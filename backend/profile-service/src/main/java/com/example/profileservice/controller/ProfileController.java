package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.CVDto;
import com.example.profileservice.dto.PortfolioProjectDto;
import com.example.profileservice.dto.PublishRequest;
import com.example.profileservice.dto.ReviewHistoryItemDto;
import com.example.profileservice.dto.SelfSkillDto;
import com.example.profileservice.dto.UpdateProfileRequest;
import com.example.profileservice.entity.CV;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.SectionType;
import com.example.profileservice.exception.ResourceNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import com.example.profileservice.dto.MentorEvaluationDto;
import com.example.profileservice.service.CVService;
import com.example.profileservice.service.MentorEvaluationService;
import com.example.profileservice.service.MinioFileUploadService;
import com.example.profileservice.service.PortfolioService;
import com.example.profileservice.service.ProfileCommandService;
import com.example.profileservice.service.SkillProfileService;
import com.example.profileservice.service.VisibilityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/profiles")
@Validated
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileCommandService profileCommandService;
    private final SkillProfileService skillProfileService;
    private final VisibilityService visibilityService;
    private final PortfolioService portfolioService;
    private final CVService cvService;
    private final MinioFileUploadService minioFileUploadService;
    private final com.example.profileservice.service.DataSyncService dataSyncService;
    private final MentorEvaluationService mentorEvaluationService;

    private UUID resolveUserId(Object headerUserId) {
        if (headerUserId instanceof UUID uuid) {
            return uuid;
        }
        if (headerUserId instanceof String str && !str.isBlank()) {
            try {
                return UUID.fromString(str);
            } catch (Exception ignored) {}
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (Exception ignored) {}
        }
        return null;
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CandidateProfile>> getMyProfile(
            @RequestHeader(value = "X-User-Id", required = false) Object userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CandidateProfile profile = profileCommandService.getOrCreateProfile(effectiveUserId);
        try {
            dataSyncService.triggerBackgroundSyncIfStale(effectiveUserId);
        } catch (Exception ignored) {}
        return ResponseEntity.ok(ApiResponse.success("Lấy hồ sơ thành công", profile));
    }

    @PutMapping("/me")
    public ResponseEntity<ApiResponse<CandidateProfile>> updateMyProfile(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestBody UpdateProfileRequest update) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CandidateProfile updated = profileCommandService.updateProfile(effectiveUserId, update);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật hồ sơ thành công", updated));
    }

    @PutMapping("/me/self-skills")
    public ResponseEntity<ApiResponse<Void>> upsertSelfSkills(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestBody List<@Valid SelfSkillDto> skills) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        skillProfileService.upsertSelfSkills(effectiveUserId, skills);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật kỹ năng tự khai thành công", null));
    }

    @PostMapping("/me/publish")
    public ResponseEntity<ApiResponse<CandidateProfile>> publish(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestBody(required = false) PublishRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        boolean consent = request != null && Boolean.TRUE.equals(request.getConsent());
        visibilityService.submitForReview(effectiveUserId, consent);
        CandidateProfile profile = profileCommandService.getOrCreateProfile(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Gửi hồ sơ duyệt thành công", profile));
    }

    @PostMapping("/me/withdraw")
    public ResponseEntity<ApiResponse<CandidateProfile>> withdraw(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        visibilityService.withdraw(effectiveUserId);
        CandidateProfile profile = profileCommandService.getOrCreateProfile(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Rút hồ sơ thành công", profile));
    }

    @GetMapping("/me/review-history")
    public ResponseEntity<ApiResponse<List<ReviewHistoryItemDto>>> reviewHistory(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<ReviewHistoryItemDto> history = visibilityService.getReviewHistory(effectiveUserId).stream()
                .map(ReviewHistoryItemDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy lịch sử duyệt thành công", history));
    }

    // ========== Portfolio Endpoints (HS-03) ==========

    @GetMapping("/me/portfolio")
    public ResponseEntity<ApiResponse<List<PortfolioProjectDto>>> getMyPortfolio(
            @RequestHeader(value = "X-User-Id", required = false) Object userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        try {
            List<PortfolioProjectDto> portfolio = portfolioService.getMyPortfolio(effectiveUserId);
            return ResponseEntity.ok(ApiResponse.success("Lấy portfolio thành công", portfolio));
        } catch (Exception e) {
            return ResponseEntity.ok(ApiResponse.success("Lấy portfolio thành công", java.util.Collections.emptyList()));
        }
    }

    @GetMapping("/{userId}/portfolio")
    public ResponseEntity<ApiResponse<List<PortfolioProjectDto>>> getPublicPortfolio(
            @PathVariable UUID userId) {
        List<PortfolioProjectDto> portfolio = portfolioService.getPublicPortfolio(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy portfolio công khai thành công", portfolio));
    }

    @PostMapping("/me/portfolio")
    public ResponseEntity<ApiResponse<PortfolioProjectDto>> createProject(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody PortfolioProjectDto dto) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        PortfolioProjectDto created = portfolioService.createProject(effectiveUserId, dto);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tạo dự án portfolio thành công", created));
    }

    @PutMapping("/me/portfolio/{projectId}")
    public ResponseEntity<ApiResponse<PortfolioProjectDto>> updateProject(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID projectId,
            @Valid @RequestBody PortfolioProjectDto dto) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        PortfolioProjectDto updated = portfolioService.updateProject(effectiveUserId, projectId, dto);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật dự án portfolio thành công", updated));
    }

    @DeleteMapping("/me/portfolio/{projectId}")
    public ResponseEntity<ApiResponse<Void>> deleteProject(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID projectId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        portfolioService.deleteProject(effectiveUserId, projectId);
        return ResponseEntity.ok(ApiResponse.success("Xóa dự án portfolio thành công", null));
    }

    @PutMapping("/me/portfolio/order")
    public ResponseEntity<ApiResponse<List<PortfolioProjectDto>>> reorderProjects(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody PortfolioProjectDto.ReorderProjectsRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<PortfolioProjectDto> reordered = portfolioService.reorderProjects(effectiveUserId, request.getProjectIds());
        return ResponseEntity.ok(ApiResponse.success("Sắp xếp lại portfolio thành công", reordered));
    }

    @PostMapping("/me/portfolio/{projectId}/media")
    public ResponseEntity<ApiResponse<PortfolioProjectDto.PortfolioMediaDto>> uploadMedia(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID projectId,
            @RequestPart("file") MultipartFile file) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        PortfolioProjectDto.PortfolioMediaDto media = portfolioService.uploadMedia(effectiveUserId, projectId, file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tải lên ảnh portfolio thành công", media));
    }

    @DeleteMapping("/me/portfolio/{projectId}/media/{mediaId}")
    public ResponseEntity<ApiResponse<Void>> deleteMedia(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID projectId,
            @PathVariable UUID mediaId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        portfolioService.deleteMedia(effectiveUserId, projectId, mediaId);
        return ResponseEntity.ok(ApiResponse.success("Xóa ảnh portfolio thành công", null));
    }

    @PutMapping("/me/portfolio/{projectId}/media/order")
    public ResponseEntity<ApiResponse<Void>> reorderMedia(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID projectId,
            @Valid @RequestBody PortfolioProjectDto.ReorderMediaRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        portfolioService.reorderMedia(effectiveUserId, projectId, request.getMediaIds());
        return ResponseEntity.ok(ApiResponse.success("Sắp xếp lại ảnh portfolio thành công", null));
    }

    @GetMapping("/{userId}/evaluations")
    public ResponseEntity<ApiResponse<List<MentorEvaluationDto.EvaluationDetailResponse>>> getCandidateEvaluations(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) Object requesterIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRoleHeader) {
        UUID requesterId = resolveUserId(requesterIdHeader);
        String requesterRole = resolveUserRole(requesterRoleHeader);
        List<MentorEvaluationDto.EvaluationDetailResponse> evaluations =
                mentorEvaluationService.getProfileEvaluations(userId, requesterId, requesterRole);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đánh giá thành công", evaluations));
    }

    @GetMapping("/me/evaluations")
    public ResponseEntity<ApiResponse<List<MentorEvaluationDto.EvaluationDetailResponse>>> getMyEvaluations(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        UUID effectiveUserId = resolveUserId(userIdHeader);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        String role = resolveUserRole(roleHeader);
        List<MentorEvaluationDto.EvaluationDetailResponse> evaluations =
                mentorEvaluationService.getProfileEvaluations(effectiveUserId, effectiveUserId, role);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đánh giá thành công", evaluations));
    }

    private String resolveUserRole(String roleHeader) {
        if (roleHeader != null && !roleHeader.isBlank()) {
            return roleHeader.trim();
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            return auth.getAuthorities().stream()
                    .map(a -> a.getAuthority())
                    .findFirst()
                    .orElse("");
        }
        return "";
    }

    // ========== CV Endpoints (HS-04) ==========

    @GetMapping("/me/cvs")
    public ResponseEntity<ApiResponse<List<CVDto>>> getMyCVs(
            @RequestHeader(value = "X-User-Id", required = false) Object userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<CVDto> cvs = cvService.getMyCVs(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách CV thành công", cvs));
    }

    @GetMapping("/me/cvs/{cvId}")
    public ResponseEntity<ApiResponse<CVDto>> getMyCV(
            @RequestHeader(value = "X-User-Id", required = false) Object userId,
            @PathVariable UUID cvId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CVDto cv = cvService.getMyCV(effectiveUserId, cvId);
        return ResponseEntity.ok(ApiResponse.success("Lấy CV thành công", cv));
    }

    @PostMapping("/me/cvs")
    public ResponseEntity<ApiResponse<CVDto>> createCV(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody CVDto.CreateCVRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CVDto created = cvService.createCV(effectiveUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tạo CV thành công", created));
    }

    @PutMapping("/me/cvs/{cvId}")
    public ResponseEntity<ApiResponse<CVDto>> updateCV(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId,
            @Valid @RequestBody CVDto.UpdateCVRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CVDto updated = cvService.updateCV(effectiveUserId, cvId, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật CV thành công", updated));
    }

    @DeleteMapping("/me/cvs/{cvId}")
    public ResponseEntity<ApiResponse<Void>> deleteCV(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        cvService.deleteCV(effectiveUserId, cvId);
        return ResponseEntity.ok(ApiResponse.success("Xóa CV thành công", null));
    }

    @GetMapping("/me/cvs/{cvId}/sections")
    public ResponseEntity<ApiResponse<List<CVDto.CVSectionDto>>> getCVSections(
            @RequestHeader(value = "X-User-Id", required = false) Object userId,
            @PathVariable UUID cvId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CV cv = cvService.getCVEntity(effectiveUserId, cvId);
        List<CVDto.CVSectionDto> sections = cv.getSections().stream()
                .map(cvService::toSectionDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách sections thành công", sections));
    }

    @PutMapping("/me/cvs/{cvId}/sections")
    public ResponseEntity<ApiResponse<CVDto.CVSectionDto>> upsertSection(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId,
            @Valid @RequestBody CVDto.UpdateCVSectionRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CVDto.CVSectionDto section = cvService.updateCVSection(effectiveUserId, cvId, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật section thành công", section));
    }

    @DeleteMapping("/me/cvs/{cvId}/sections/{sectionType}")
    public ResponseEntity<ApiResponse<Void>> deleteSection(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId,
            @PathVariable SectionType sectionType) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        cvService.deleteCVSection(effectiveUserId, cvId, sectionType);
        return ResponseEntity.ok(ApiResponse.success("Xóa section thành công", null));
    }

    @PutMapping("/me/cvs/{cvId}/sections/order")
    public ResponseEntity<ApiResponse<Void>> reorderSections(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId,
            @Valid @RequestBody CVDto.ReorderCVSectionsRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        cvService.reorderCVSections(effectiveUserId, cvId, request);
        return ResponseEntity.ok(ApiResponse.success("Sắp xếp lại sections thành công", null));
    }

    @GetMapping("/me/cvs/{cvId}/preview")
    public ResponseEntity<ApiResponse<CVDto.CVPreviewResponse>> getCVPreview(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        CVDto.CVPreviewResponse preview = cvService.getCVPreview(effectiveUserId, cvId);
        return ResponseEntity.ok(ApiResponse.success("Lấy xem trước CV thành công", preview));
    }

    @PostMapping("/me/cvs/{cvId}/generate-pdf")
    public ResponseEntity<ApiResponse<CVDto.GeneratePDFResponse>> generatePDF(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID cvId,
            @RequestParam(value = "baseUrl", required = false) String baseUrl,
            HttpServletRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        try {
            CVDto.GeneratePDFResponse response = cvService.generatePDF(effectiveUserId, cvId, resolveBaseUrl(baseUrl, request));
            return ResponseEntity.ok(ApiResponse.success("Tạo PDF thành công", response));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi tạo PDF: " + e.getMessage()));
        }
    }

    // Public access without auth
    @GetMapping("/public/{publicToken}")
    public ResponseEntity<ApiResponse<CVDto>> getPublicCV(
            @PathVariable String publicToken) {
        CVDto cv = cvService.getCVByPublicToken(publicToken)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ không công khai"));
        return ResponseEntity.ok(ApiResponse.success("Lấy CV công khai thành công", cv));
    }

    @GetMapping("/public/{publicToken}/preview")
    public ResponseEntity<ApiResponse<CVDto.CVPreviewResponse>> getPublicCVPreview(
            @PathVariable String publicToken) {
        if (!cvService.existsByPublicToken(publicToken)) {
            throw new ResourceNotFoundException("CV không tồn tại");
        }

        CVDto.CVPreviewResponse preview = cvService.getPublicCVPreviewOptional(publicToken)
                .orElseThrow(() -> new AccessDeniedException("Hồ sơ không công khai"));

        return ResponseEntity.ok(ApiResponse.success("Lấy xem trước CV công khai thành công", preview));
    }

    @GetMapping("/public/{publicToken}/pdf")
    public ResponseEntity<org.springframework.core.io.Resource> downloadPublicPdf(
            @PathVariable String publicToken,
            @RequestParam(value = "inline", defaultValue = "false") boolean inline,
            @RequestParam(value = "baseUrl", required = false) String baseUrl,
            HttpServletRequest request) {
        CVDto cv = cvService.getCVByPublicToken(publicToken)
                .orElseThrow(() -> new ResourceNotFoundException("CV không tồn tại hoặc không công khai"));
        try {
            byte[] pdfBytes = cvService.getOrGeneratePublicPdfBytes(publicToken, resolveBaseUrl(baseUrl, request));
            return buildPdfResponse(pdfBytes, cv.getTitle(), inline);
        } catch (IOException e) {
            throw new IllegalStateException("Không thể tạo file PDF: " + e.getMessage(), e);
        }
    }

    @GetMapping("/me/cvs/{cvId}/pdf")
    public ResponseEntity<org.springframework.core.io.Resource> downloadPrivatePdf(
            @RequestHeader(value = "X-User-Id", required = false) Object userId,
            @PathVariable UUID cvId,
            @RequestParam(value = "inline", defaultValue = "false") boolean inline,
            @RequestParam(value = "baseUrl", required = false) String baseUrl,
            HttpServletRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(null);
        }
        CVDto cv = cvService.getMyCV(effectiveUserId, cvId);
        try {
            byte[] pdfBytes = cvService.getOrGeneratePrivatePdfBytes(effectiveUserId, cvId, resolveBaseUrl(baseUrl, request));
            return buildPdfResponse(pdfBytes, cv.getTitle(), inline);
        } catch (IOException e) {
            throw new IllegalStateException("Không thể tạo file PDF: " + e.getMessage(), e);
        }
    }

    private ResponseEntity<org.springframework.core.io.Resource> buildPdfResponse(byte[] pdfBytes, String title, boolean inline) {
        String safeTitle = (title != null && !title.isBlank()) ? title.replaceAll("[\\\\/:*?\"<>|]", "_") : "CV";
        ContentDisposition disposition = ContentDisposition.builder(inline ? "inline" : "attachment")
                .filename(safeTitle + ".pdf", StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(pdfBytes.length)
                .body(new ByteArrayResource(pdfBytes));
    }

    private String resolveBaseUrl(String baseUrlParam, HttpServletRequest request) {
        if (baseUrlParam != null && !baseUrlParam.isBlank()) {
            return baseUrlParam.trim();
        }
        if (request != null) {
            String origin = request.getHeader("Origin");
            if (origin != null && !origin.isBlank()) {
                return origin.trim();
            }
            String referer = request.getHeader("Referer");
            if (referer != null && (referer.startsWith("http://") || referer.startsWith("https://"))) {
                try {
                    java.net.URI uri = java.net.URI.create(referer);
                    int port = uri.getPort();
                    return uri.getScheme() + "://" + uri.getHost() + (port > 0 ? ":" + port : "");
                } catch (Exception ignored) {}
            }
        }
        return null;
    }
}
