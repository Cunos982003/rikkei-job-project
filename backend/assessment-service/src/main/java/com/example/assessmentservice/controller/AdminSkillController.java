package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.service.AdminSkillService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/skills")
@RequiredArgsConstructor
public class AdminSkillController {

    private final AdminSkillService adminSkillService;

    public record SkillCreateRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String group
    ) {}

    public record SkillUpdateRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String group
    ) {}

    @Operation(summary = "Lấy tất cả kỹ năng")
    @GetMapping
    public ResponseEntity<ApiResponse<List<Skill>>> getAllSkills(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false, defaultValue = "false") boolean includeInactive) {

        requireAdmin(adminId, role);
        List<Skill> skills = adminSkillService.getAllSkills(includeInactive);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách kỹ năng thành công", skills));
    }

    @Operation(summary = "Tạo mới kỹ năng")
    @PostMapping
    public ResponseEntity<ApiResponse<Skill>> createSkill(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @Valid @RequestBody SkillCreateRequest request) {

        requireAdmin(adminId, role);
        Skill skill = adminSkillService.createSkill(request.code(), request.name(), request.group(), adminId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("Tạo kỹ năng thành công", skill));
    }

    @Operation(summary = "Cập nhật kỹ năng")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Skill>> updateSkill(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID id,
            @Valid @RequestBody SkillUpdateRequest request) {

        requireAdmin(adminId, role);
        Skill skill = adminSkillService.updateSkill(id, request.code(), request.name(), request.group(), adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật kỹ năng thành công", skill));
    }

    @Operation(summary = "Vô hiệu hóa kỹ năng")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deactivateSkill(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID id) {

        requireAdmin(adminId, role);
        adminSkillService.deactivateSkill(id, adminId);
        return ResponseEntity.ok(ApiResponse.success("Vô hiệu hóa/Xóa kỹ năng thành công", null));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được quản lý kỹ năng");
        }
    }
}
