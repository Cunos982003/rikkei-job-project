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
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/evaluation-templates")
@RequiredArgsConstructor
public class AdminEvaluationTemplateController {

    private final AdminEvaluationTemplateService adminEvaluationTemplateService;

    public record TemplateCreateRequest(
            @NotBlank String name,
            String description
    ) {}

    public record TemplateUpdateRequest(
            @NotBlank String name,
            String description
    ) {}

    public record CriteriaCreateRequest(
            @NotNull UUID skillId,
            @NotNull BigDecimal weight,
            @NotNull Short minScore,
            Boolean required
    ) {}

    public record CriteriaUpdateRequest(
            @NotNull BigDecimal weight,
            @NotNull Short minScore,
            Boolean required
    ) {}

    @GetMapping
    public ResponseEntity<ApiResponse<List<EvaluationTemplateDto>>> getAllTemplates(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {

        requireAdmin(adminId, role);
        List<EvaluationTemplateDto> templates = adminEvaluationTemplateService.getAllTemplates().stream()
                .map(EvaluationTemplateDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách mẫu phiếu thành công", templates));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> getTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID id) {

        requireAdmin(adminId, role);
        EvaluationTemplate template = adminEvaluationTemplateService.getTemplateWithCriteria(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> createTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @Valid @RequestBody TemplateCreateRequest request) {

        requireAdmin(adminId, role);
        EvaluationTemplate template = adminEvaluationTemplateService.createTemplate(request.name(), request.description(), adminId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<EvaluationTemplateDto>> updateTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID id,
            @Valid @RequestBody TemplateUpdateRequest request) {

        requireAdmin(adminId, role);
        EvaluationTemplate template = adminEvaluationTemplateService.updateTemplate(id, request.name(), request.description(), adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật mẫu phiếu thành công", EvaluationTemplateDto.from(template)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteTemplate(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID id) {

        requireAdmin(adminId, role);
        adminEvaluationTemplateService.deleteTemplate(id, adminId);
        return ResponseEntity.ok(ApiResponse.success("Xóa mẫu phiếu thành công", null));
    }

    @PostMapping("/{templateId}/criteria")
    public ResponseEntity<ApiResponse<EvaluationCriteriaDto>> addCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID templateId,
            @Valid @RequestBody CriteriaCreateRequest request) {

        requireAdmin(adminId, role);
        EvaluationCriteria criteria = adminEvaluationTemplateService.addCriteria(
                templateId, request.skillId(), request.weight(), request.minScore(), request.required(), adminId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Thêm tiêu chí thành công", EvaluationCriteriaDto.from(criteria)));
    }

    @PutMapping("/{templateId}/criteria/{criteriaId}")
    public ResponseEntity<ApiResponse<EvaluationCriteriaDto>> updateCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID templateId,
            @PathVariable UUID criteriaId,
            @Valid @RequestBody CriteriaUpdateRequest request) {

        requireAdmin(adminId, role);
        EvaluationCriteria criteria = adminEvaluationTemplateService.updateCriteria(
                templateId, criteriaId, request.weight(), request.minScore(), request.required(), adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật tiêu chí thành công", EvaluationCriteriaDto.from(criteria)));
    }

    @DeleteMapping("/{templateId}/criteria/{criteriaId}")
    public ResponseEntity<ApiResponse<Void>> deleteCriteria(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID templateId,
            @PathVariable UUID criteriaId) {

        requireAdmin(adminId, role);
        adminEvaluationTemplateService.deleteCriteria(templateId, criteriaId, adminId);
        return ResponseEntity.ok(ApiResponse.success("Xóa tiêu chí thành công", null));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được quản lý mẫu phiếu");
        }
    }
}
