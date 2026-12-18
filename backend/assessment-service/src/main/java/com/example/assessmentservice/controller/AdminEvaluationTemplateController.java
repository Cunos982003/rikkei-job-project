package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.EvaluationCriteriaDto;
import com.example.assessmentservice.dto.EvaluationTemplateDto;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.service.AdminEvaluationTemplateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping({"/api/v1/admin/evaluation-templates", "/api/v1/staff/evaluation-templates"})
@RequiredArgsConstructor
public class AdminEvaluationTemplateController {

    private final AdminEvaluationTemplateService adminEvaluationTemplateService;

    public record TemplateCreateRequest(
            @NotBlank String name,
            String description,
            String position,
            String context,
            String batchId,
            String batchName,
            Boolean active
    ) {
        public TemplateCreateRequest(String name, String description) {
            this(name, description, null, "INTERNSHIP", null, null, true);
        }

        public TemplateCreateRequest(String name, String description, String position, String context, Boolean active) {
            this(name, description, position, context, null, null, active);
        }
    }

    public record TemplateUpdateRequest(
            @NotBlank String name,
            String description,
            String position,
            String context,
            String batchId,
            String batchName,
            Boolean active
    ) {
        public TemplateUpdateRequest(String name, String description) {
            this(name, description, null, null, null, null, null);
        }

        public TemplateUpdateRequest(String name, String description, String position, String context, Boolean active) {
            this(name, description, position, context, null, null, active);
        }
    }

    public record CloneTemplateToBatchRequest(
            @NotBlank String batchId,
            String batchName,
            String name
    ) {}

    public record TemplateActiveRequest(
            @NotNull Boolean active
    ) {}

    public record CriteriaCreateRequest(
            @NotNull UUID skillId,
            @NotNull BigDecimal weight,
            @NotNull Short minScore,
            Boolean required,
            String category,
            String description
    ) {
        public CriteriaCreateRequest(UUID skillId, BigDecimal weight, Short minScore, Boolean required) {
            this(skillId, weight, minScore, required, null, null);
        }
    }

    public record CriteriaUpdateRequest(
            @NotNull BigDecimal weight,
            @NotNull Short minScore,
            Boolean required,
            String category,
            String description
    ) {
        public CriteriaUpdateRequest(BigDecimal weight, Short minScore, Boolean required) {
            this(weight, minScore, required, null, null);
        }
    }

    private record Actor(UUID userId, boolean isAdmin) {}

    @Operation(summary = "Lấy tất cả mẫu")
    @GetMapping
    public ResponseEntity<ApiResponse<List<EvaluationTemplateDto>>> getAllTemplates(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @RequestParam(required = false) String batchId,
            @RequestParam(required = false, defaultValue = "false") boolean globalOnly) {

        requireAdminOrStaff(headerUserId, headerRole);
        List<EvaluationTemplateDto> templates = adminEvaluationTemplateService.getAllTemplates(batchId, globalOnly).stream()
                .map(EvaluationTemplateDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách mẫu phiếu thành công", templates));
    }

    @Operation(summary = "Lấy mẫu")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> getTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID id) {

        requireAdminOrStaff(headerUserId, headerRole);
        EvaluationTemplate template = adminEvaluationTemplateService.getTemplateWithCriteria(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @Operation(summary = "Tạo mới mẫu")
    @PostMapping
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> createTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @Valid @RequestBody TemplateCreateRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationTemplate template = adminEvaluationTemplateService.createTemplate(
                request.name(),
                request.description(),
                request.position(),
                request.context(),
                request.batchId(),
                request.batchName(),
                request.active(),
                actor.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @Operation(summary = "Cập nhật mẫu")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> updateTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID id,
            @Valid @RequestBody TemplateUpdateRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationTemplate template = adminEvaluationTemplateService.updateTemplate(
                id,
                request.name(),
                request.description(),
                request.position(),
                request.context(),
                request.batchId(),
                request.batchName(),
                request.active(),
                actor.userId());
        return ResponseEntity.ok(ApiResponse.success("Cập nhật mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @Operation(summary = "Tạo mới / gửi clone mẫu tới hàng loạt")
    @PostMapping("/{id}/clone-to-batch")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> cloneTemplateToBatch(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID id,
            @Valid @RequestBody CloneTemplateToBatchRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationTemplate cloned = adminEvaluationTemplateService.cloneTemplateToBatch(
                id,
                request.batchId(),
                request.batchName(),
                request.name(),
                actor.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Đã sao chép mẫu đánh giá sang đợt thực tập", EvaluationTemplateDto.from(cloned)));
    }

    @Operation(summary = "Bật/tắt mẫu đang hoạt động")
    @PatchMapping("/{id}/active")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> toggleTemplateActive(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID id,
            @Valid @RequestBody TemplateActiveRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationTemplate template = adminEvaluationTemplateService.setTemplateActive(id, Boolean.TRUE.equals(request.active()), actor.userId());
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trạng thái mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @Operation(summary = "Xóa mẫu")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID id) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        adminEvaluationTemplateService.deleteTemplate(id, actor.userId(), actor.isAdmin());
        return ResponseEntity.ok(ApiResponse.success("Xóa mẫu phiếu thành công", null));
    }

    @Operation(summary = "Thêm tiêu chí")
    @PostMapping("/{templateId}/criteria")
    public ResponseEntity<ApiResponse<EvaluationCriteriaDto>> addCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID templateId,
            @Valid @RequestBody CriteriaCreateRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationCriteria criteria = adminEvaluationTemplateService.addCriteria(
                templateId,
                request.skillId(),
                request.category(),
                request.description(),
                request.weight(),
                request.minScore(),
                request.required(),
                actor.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Thêm tiêu chí thành công", EvaluationCriteriaDto.from(criteria)));
    }

    @Operation(summary = "Cập nhật tiêu chí")
    @PutMapping("/{templateId}/criteria/{criteriaId}")
    public ResponseEntity<ApiResponse<EvaluationCriteriaDto>> updateCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID templateId,
            @PathVariable UUID criteriaId,
            @Valid @RequestBody CriteriaUpdateRequest request) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        EvaluationCriteria criteria = adminEvaluationTemplateService.updateCriteria(
                templateId,
                criteriaId,
                request.category(),
                request.description(),
                request.weight(),
                request.minScore(),
                request.required(),
                actor.userId());
        return ResponseEntity.ok(ApiResponse.success("Cập nhật tiêu chí thành công", EvaluationCriteriaDto.from(criteria)));
    }

    @Operation(summary = "Xóa tiêu chí")
    @DeleteMapping("/{templateId}/criteria/{criteriaId}")
    public ResponseEntity<ApiResponse<Void>> deleteCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable UUID templateId,
            @PathVariable UUID criteriaId) {

        Actor actor = requireAdminOrStaff(headerUserId, headerRole);
        adminEvaluationTemplateService.deleteCriteria(templateId, criteriaId, actor.userId());
        return ResponseEntity.ok(ApiResponse.success("Xóa tiêu chí thành công", null));
    }

    private Actor requireAdminOrStaff(UUID headerUserId, String headerRole) {
        UUID resolvedId = resolveUserId(headerUserId);
        if (resolvedId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String normalizedRole = resolveRole(headerRole);
        boolean isAdmin = "ADMIN".equals(normalizedRole);
        boolean isStaff = "STAFF".equals(normalizedRole);
        if (!isAdmin && !isStaff) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN hoặc STAFF mới được quản lý mẫu phiếu đánh giá");
        }
        return new Actor(resolvedId, isAdmin);
    }

    private UUID resolveUserId(UUID headerUserId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            try {
                return UUID.fromString(auth.getName().trim());
            } catch (Exception ignored) {
                // fallback to header if principal is not UUID
            }
        }
        return headerUserId;
    }

    private String resolveRole(String headerRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()) {
            for (GrantedAuthority authority : auth.getAuthorities()) {
                String val = authority.getAuthority();
                if (val != null && !val.isBlank()) {
                    String clean = val.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
                    if ("ADMIN".equals(clean) || "STAFF".equals(clean)) {
                        return clean;
                    }
                }
            }
            String first = auth.getAuthorities().iterator().next().getAuthority();
            if (first != null && !first.isBlank()) {
                return first.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
            }
        }
        return headerRole == null ? "" : headerRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
    }
}
