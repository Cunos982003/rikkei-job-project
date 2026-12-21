package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.service.InternshipSyncService;
import com.example.profileservice.service.ProfileVisibilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
@Tag(name = "Internships (TT-01)", description = "API đồng bộ và tra cứu lịch sử thực tập IOC của ứng viên")
public class InternshipController {

    private final InternshipSyncService internshipSyncService;
    private final ProfileVisibilityService visibility;

    @org.springframework.beans.factory.annotation.Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken = "";

    private boolean isValidInternalToken(String providedToken) {
        return internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && java.security.MessageDigest.isEqual(
                        internalServiceToken.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        providedToken.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @GetMapping("/me/internships")
    @Operation(
            summary = "Đồng bộ và lấy danh sách thực tập IOC của tôi",
            description = "Đọc dữ liệu thực tập từ lms-pm/external_records, upsert internships/tasks, tạo dự án Portfolio (source=IOC), cập nhật skill_evidences và gọi recomputeSkills (HS-01)"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy danh sách thực tập thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập")
    })
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> syncAndGet(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        internshipSyncService.syncUserInternships(userId);
        List<Map<String, Object>> result = internshipSyncService.getInternshipsWithTasks(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }

    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getUserInternships(
            UUID userId,
            UUID requesterId) {
        return getUserInternships(userId, requesterId, null, null);
    }

    @GetMapping("/{userId}/internships")
    @Operation(
            summary = "Lấy danh sách thực tập IOC theo userId ứng viên",
            description = "Ứng viên xem lịch sử của chính mình (tự đồng bộ mới nhất); HR/Staff xem khi được phép truy cập hồ sơ"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy danh sách thực tập thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy hồ sơ hoặc không có quyền xem")
    })
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getUserInternships(
            @Parameter(description = "UUID của ứng viên")
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String internalToken) {
        boolean internalCall = isValidInternalToken(internalToken);
        if (!internalCall) {
            if (requesterId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
            }
            boolean allowed = (requesterRole != null && !requesterRole.isBlank())
                    ? visibility.canViewProfile(requesterId, userId, requesterRole)
                    : visibility.canViewProfile(requesterId, userId);
            if (!allowed) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
            }
            if (requesterId.equals(userId)) {
                internshipSyncService.syncUserInternships(userId);
            }
        }
        List<Map<String, Object>> result = internshipSyncService.getInternshipsWithTasks(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }

    public ResponseEntity<ApiResponse<Map<String, Object>>> getUserInternshipDetail(
            UUID userId,
            UUID id,
            UUID requesterId) {
        return getUserInternshipDetail(userId, id, requesterId, null, null);
    }

    @GetMapping("/{userId}/internships/{id}")
    @Operation(
            summary = "Lấy chi tiết 1 đợt thực tập IOC theo internshipId",
            description = "Trả về các task đã nghiệm thu, điểm trung bình, biểu đồ số task theo tuần, điểm cuối kỳ và nhận xét mentor (DG-01)"
    )
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUserInternshipDetail(
            @PathVariable UUID userId,
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String internalToken) {
        if (!isValidInternalToken(internalToken)) {
            if (requesterId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
            }
            boolean allowed = (requesterRole != null && !requesterRole.isBlank())
                    ? visibility.canViewProfile(requesterId, userId, requesterRole)
                    : visibility.canViewProfile(requesterId, userId);
            if (!allowed) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
            }
        }
        return internshipSyncService.getInternshipDetail(userId, id)
                .map(detail -> ResponseEntity.ok(ApiResponse.success("Lấy chi tiết thực tập thành công", detail)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy đợt thực tập")));
    }

    @GetMapping("/public/{publicToken}/internships")
    @Operation(
            summary = "Lấy danh sách thực tập IOC của CV công khai (/p/{token})"
    )
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getPublicInternships(
            @PathVariable String publicToken) {
        return internshipSyncService.getPublicInternshipsByToken(publicToken)
                .map(list -> ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập công khai thành công", list)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Hồ sơ không công khai hoặc không tồn tại")));
    }
}
