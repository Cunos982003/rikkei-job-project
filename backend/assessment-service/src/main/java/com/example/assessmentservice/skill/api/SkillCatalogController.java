package com.example.assessmentservice.skill.api;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.SkillCatalogResponse;
import com.example.assessmentservice.skill.application.SkillCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
/**
 * Controller cung cấp danh mục kỹ năng chuẩn của hệ thống.
 */
@RestController
@RequestMapping({"/api/v1/skill-catalog", "/api/v1/skills"})
@RequiredArgsConstructor
public class SkillCatalogController {

    private final SkillCatalogService skillCatalogService;

    @Operation(summary = "Lấy kỹ năng")
    @GetMapping
    public ResponseEntity<ApiResponse<List<SkillCatalogResponse>>> getSkills(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestParam(value = "group", required = false) String group,
            @RequestParam(value = "q", required = false) String q) {
        List<SkillCatalogResponse> skills = skillCatalogService.getSkills(group, q);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh mục kỹ năng thành công", skills));
    }
}
