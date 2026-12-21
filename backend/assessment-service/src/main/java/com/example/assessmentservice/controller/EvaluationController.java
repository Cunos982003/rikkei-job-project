package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.EvaluationTemplateDto;
import com.example.assessmentservice.dto.MentorEvaluationDto.*;
import com.example.assessmentservice.service.MentorEvaluationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Mentor Evaluations (DG-01)", description = "API khung đánh giá năng lực và phiếu đánh giá của mentor")
public class EvaluationController {

    private final MentorEvaluationService mentorEvaluationService;

    @GetMapping("/evaluation-templates")
    @Operation(
            summary = "Lấy danh sách mẫu phiếu đánh giá đang hoạt động",
            description = "Lọc theo vị trí (position), bối cảnh (context: INTERNSHIP | INTERVIEW) và đợt thực tập (batchId), trả kèm danh sách tiêu chí và kỹ năng"
    )
    public ResponseEntity<ApiResponse<List<EvaluationTemplateDto>>> getEvaluationTemplates(
            @Parameter(description = "Vị trí công việc (VD: Java Backend)")
            @RequestParam(required = false) String position,
            @Parameter(description = "Bối cảnh đánh giá: INTERNSHIP hoặc INTERVIEW")
            @RequestParam(required = false) String context,
            @Parameter(description = "Mã đợt thực tập IOC (VD: IOC-2026-B1)")
            @RequestParam(required = false) String batchId,
            @Parameter(description = "Có kèm các mẫu chuẩn chung chưa gắn đợt hay không (mặc định true)")
            @RequestParam(required = false, defaultValue = "true") boolean includeGlobal) {
        List<EvaluationTemplateDto> templates = mentorEvaluationService.getTemplates(position, context, batchId, includeGlobal);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách mẫu phiếu đánh giá thành công", templates));
    }

    @GetMapping("/evaluations/{id}")
    @Operation(
            summary = "Lấy chi tiết phiếu đánh giá của mentor",
            description = "Mentor xem lại chi tiết điểm và nhận xét của phiếu mình tạo (DRAFT hoặc SUBMITTED); trả về 404 nếu không phải phiếu của mentor"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy chi tiết phiếu thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy phiếu của mentor")
    })
    public ResponseEntity<ApiResponse<EvaluationDetailResponse>> getEvaluationById(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @PathVariable UUID id) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorOrStaff(mentorId, roleHeader);
        EvaluationDetailResponse detail = mentorEvaluationService.getEvaluationById(mentorId, id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết phiếu đánh giá thành công", detail));
    }

    @PostMapping("/evaluations")
    @Operation(
            summary = "Tạo phiếu đánh giá nháp (DRAFT)",
            description = "Mentor tạo phiếu đánh giá mới cho ứng viên theo mẫu phiếu đã chọn"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tạo phiếu đánh giá thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy mẫu phiếu")
    })
    public ResponseEntity<ApiResponse<EvaluationDetailResponse>> createEvaluation(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @Valid @RequestBody CreateEvaluationRequest request) {
        UUID mentorId = resolveUserId(userIdHeader);
        String role = requireMentorOrStaff(mentorId, roleHeader);
        EvaluationDetailResponse created = mentorEvaluationService.createEvaluation(mentorId, emailHeader, role, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo phiếu đánh giá nháp thành công", created));
    }

    @PutMapping("/evaluations/{id}")
    @Operation(
            summary = "Cập nhật phiếu đánh giá nháp (DRAFT)",
            description = "Chỉ mentor tạo phiếu mới được sửa khi phiếu còn ở trạng thái DRAFT; trả về 409 nếu đã SUBMITTED, 404 nếu không phải phiếu của mentor"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy phiếu của mentor"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Phiếu đã gửi (SUBMITTED), không thể sửa")
    })
    public ResponseEntity<ApiResponse<EvaluationDetailResponse>> updateEvaluation(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateEvaluationRequest request) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorOrStaff(mentorId, roleHeader);
        EvaluationDetailResponse updated = mentorEvaluationService.updateEvaluation(mentorId, id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật phiếu đánh giá thành công", updated));
    }

    @PostMapping("/evaluations/{id}/submit")
    @Operation(
            summary = "Gửi (submit) phiếu đánh giá",
            description = "Kiểm tra đủ điểm tất cả tiêu chí (thiếu trả về 400), khóa phiếu sang SUBMITTED, tạo skill_evidences (MENTOR, verified=true) và gọi recomputeSkills (HS-01)"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Gửi phiếu thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Thiếu điểm một hoặc nhiều tiêu chí"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy phiếu của mentor"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Phiếu đã được gửi trước đó")
    })
    public ResponseEntity<ApiResponse<EvaluationDetailResponse>> submitEvaluation(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @PathVariable UUID id) {
        UUID mentorId = resolveUserId(userIdHeader);
        String role = requireMentorOrStaff(mentorId, roleHeader);
        EvaluationDetailResponse submitted = mentorEvaluationService.submitEvaluation(mentorId, emailHeader, role, id);
        return ResponseEntity.ok(ApiResponse.success("Gửi phiếu đánh giá thành công", submitted));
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
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String requireMentorOrStaff(UUID userId, String roleHeader) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String role = resolveRole(roleHeader);
        if (role.isBlank() || (!"MENTOR".equals(role) && !"STAFF".equals(role) && !"ADMIN".equals(role))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Mentor/Staff/Admin mới có quyền thực hiện đánh giá");
        }
        return role;
    }

    private String resolveRole(String roleHeader) {
        if (roleHeader != null && !roleHeader.isBlank()) {
            return roleHeader.trim().toUpperCase().replace("ROLE_", "");
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            return auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .findFirst()
                    .map(a -> a.toUpperCase().replace("ROLE_", ""))
                    .orElse("");
        }
        return "";
    }
}
