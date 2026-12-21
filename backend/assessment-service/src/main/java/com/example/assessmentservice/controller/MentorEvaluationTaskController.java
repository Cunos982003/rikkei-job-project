package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.MentorEvaluationDto.EvaluationDetailResponse;
import com.example.assessmentservice.dto.MentorJdEvaluationDtos.*;
import com.example.assessmentservice.dto.MentorTaskDto.*;
import com.example.assessmentservice.security.JwtTokenProvider;
import com.example.assessmentservice.service.MentorEvaluationService;
import com.example.assessmentservice.service.MentorJdEvaluationService;
import com.example.assessmentservice.service.MentorTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/mentor")
@RequiredArgsConstructor
@Tag(name = "Mentor Tasks (DG-04)", description = "API danh sách ứng viên/vòng phỏng vấn cần mentor đánh giá và tóm tắt năng lực ứng viên")
public class MentorEvaluationTaskController {

    private final MentorTaskService mentorTaskService;

    @Autowired(required = false)
    private MentorEvaluationService mentorEvaluationService;

    @Autowired(required = false)
    private MentorJdEvaluationService mentorJdEvaluationService;

    @Autowired(required = false)
    private JwtTokenProvider jwtTokenProvider;

    @GetMapping("/evaluation-tasks")
    @Operation(
            summary = "Lấy danh sách phiếu cần đánh giá của mentor",
            description = "Trả danh sách thực tập sinh IOC (theo internships.mentor_email) hoặc vòng phỏng vấn (theo interview_rounds.interviewer_email) kèm trạng thái PENDING/DRAFT/SUBMITTED và bộ lọc đợt"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy danh sách thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "context không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền Mentor")
    })
    public ResponseEntity<ApiResponse<MentorEvaluationTasksResponse>> getEvaluationTasks(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @Parameter(description = "Bối cảnh: INTERNSHIP hoặc INTERVIEW")
            @RequestParam(required = false) String context,
            @Parameter(description = "Mã đợt thực tập để lọc (chỉ áp dụng với INTERNSHIP)")
            @RequestParam(required = false) String batchId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        MentorEvaluationTasksResponse response = mentorTaskService.getEvaluationTasks(mentorId, mentorEmail, context, batchId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách cần đánh giá thành công", response));
    }

    @GetMapping("/students")
    @Operation(
            summary = "Lấy danh sách thực tập sinh IOC của mentor",
            description = "Hiển thị các thực tập sinh thuộc đợt do mentor phụ trách kèm tiến độ task nghiệm thu và trạng thái phiếu đánh giá"
    )
    public ResponseEntity<ApiResponse<List<MentorStudentItemDto>>> getMentorStudents(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        List<MentorStudentItemDto> students = mentorTaskService.getMentorStudents(mentorId, mentorEmail);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập sinh thành công", students));
    }

    @GetMapping("/candidates/{userId}/summary")
    @Operation(
            summary = "Lấy tóm tắt kỹ năng và task thực tập của ứng viên",
            description = "Cung cấp tóm tắt kỹ năng hiện có và task thực tập đã nghiệm thu để mentor tham chiếu khi chấm điểm"
    )
    public ResponseEntity<ApiResponse<CandidateEvaluationSummaryDto>> getCandidateSummary(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @PathVariable UUID userId,
            @RequestParam(required = false) String batchId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        if (mentorJdEvaluationService != null) {
            mentorJdEvaluationService.enforceMentorAssignmentAccess(
                    mentorId, resolveMentorEmail(emailHeader), resolveRole(roleHeader), userId);
        }
        CandidateEvaluationSummaryDto summary = mentorTaskService.getCandidateSummary(userId, batchId);
        return ResponseEntity.ok(ApiResponse.success("Lấy tóm tắt ứng viên thành công", summary));
    }

    @GetMapping("/students/{userId}/evaluations")
    @Operation(
            summary = "Lấy lịch sử phiếu đánh giá của mentor đối với một thực tập sinh",
            description = "Trả danh sách tất cả phiếu đánh giá (DRAFT và SUBMITTED) của mentor cho học viên theo thứ tự mới nhất"
    )
    public ResponseEntity<ApiResponse<List<EvaluationDetailResponse>>> getStudentEvaluations(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @PathVariable UUID userId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        List<EvaluationDetailResponse> evaluations = mentorEvaluationService != null
                ? mentorEvaluationService.getMentorStudentEvaluations(mentorId, userId)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("Lấy lịch sử đánh giá học viên thành công", evaluations));
    }

    @GetMapping("/assigned-jds")
    @Operation(
            summary = "Bước 1: Lấy danh sách Đợt thực tập IOC & JD được phân công cho Mentor hiện tại",
            description = "Phân nhóm các đợt thực tập IOC trước để Mentor lọc đợt và chọn JD cần đánh giá"
    )
    public ResponseEntity<ApiResponse<MentorAssignedJdsResponse>> getAssignedJds(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @RequestParam(required = false) String batchId,
            @RequestParam(required = false) String keyword) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        String role = resolveRole(roleHeader);
        MentorAssignedJdsResponse res = mentorJdEvaluationService != null
                ? mentorJdEvaluationService.getAssignedJds(mentorId, mentorEmail, role, batchId, keyword)
                : new MentorAssignedJdsResponse(List.of(), List.of());
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đợt thực tập và JD được phân công thành công", res));
    }

    @GetMapping("/assigned-jds/{jobId}/candidates")
    @Operation(
            summary = "Bước 2: Lấy danh sách ứng viên đang tham gia JD (thuộc phạm vi Mentor phụ trách)",
            description = "Trả danh sách ứng viên đã được phân công trong JD đã chọn kèm trạng thái đánh giá theo JD"
    )
    public ResponseEntity<ApiResponse<List<JdAssignedCandidateItemDto>>> getAssignedCandidatesForJd(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @PathVariable UUID jobId,
            @RequestParam(required = false) String batchId,
            @RequestParam(required = false) String keyword) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        String role = resolveRole(roleHeader);
        List<JdAssignedCandidateItemDto> items = mentorJdEvaluationService != null
                ? mentorJdEvaluationService.getAssignedCandidatesForJd(mentorId, mentorEmail, role, jobId, batchId, keyword)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên trong JD thành công", items));
    }

    @GetMapping("/assigned-candidates")
    @Operation(
            summary = "Bước 1: Lấy danh sách ứng viên được phân công cho Mentor hiện tại",
            description = "Hợp nhất danh sách ứng viên được assign từ IOC thực tập và các JD nội bộ (Private)"
    )
    public ResponseEntity<ApiResponse<List<AssignedCandidateItemDto>>> getAssignedCandidates(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String batchId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        List<AssignedCandidateItemDto> items = mentorJdEvaluationService != null
                ? mentorJdEvaluationService.getAssignedCandidates(mentorId, mentorEmail, keyword, batchId)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên được phân công thành công", items));
    }

    @GetMapping("/assigned-candidates/{userId}/jds")
    @Operation(
            summary = "Bước 2: Lấy danh sách JD ứng viên đang tham gia (tham chiếu đợt thực tập IOC)",
            description = "Chỉ cho phép Mentor xem JD của ứng viên nằm trong danh sách được assign"
    )
    public ResponseEntity<ApiResponse<List<CandidateJobEvaluationOptionDto>>> getCandidateJds(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @PathVariable UUID userId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        String role = resolveRole(roleHeader);
        List<CandidateJobEvaluationOptionDto> jds = mentorJdEvaluationService != null
                ? mentorJdEvaluationService.getCandidateJdsForMentor(mentorId, mentorEmail, role, userId)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách JD của ứng viên thành công", jds));
    }

    @GetMapping("/jds/{jobId}/evaluation-context")
    @Operation(
            summary = "Bước 3: Lấy danh sách kỹ năng của JD và tóm tắt đợt thực tập IOC để Mentor chấm điểm",
            description = "Trả danh sách job_skills đã ánh xạ catalog skills, điểm hiện tại của ứng viên, task IOC đã nghiệm thu và bản nháp (nếu có)"
    )
    public ResponseEntity<ApiResponse<JdEvaluationContextResponse>> getJdEvaluationContext(
            @RequestHeader(value = "X-User-Id", required = false) Object userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String emailHeader,
            @PathVariable UUID jobId,
            @RequestParam UUID userId,
            @RequestParam(required = false) String batchId) {
        UUID mentorId = resolveUserId(userIdHeader);
        requireMentorRole(mentorId, roleHeader);
        String mentorEmail = resolveMentorEmail(emailHeader);
        String role = resolveRole(roleHeader);
        JdEvaluationContextResponse context = mentorJdEvaluationService.getJdEvaluationContext(
                mentorId, mentorEmail, role, jobId, userId, batchId);
        return ResponseEntity.ok(ApiResponse.success("Lấy ngữ cảnh đánh giá theo kỹ năng JD thành công", context));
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

    private void requireMentorRole(UUID userId, String roleHeader) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String role = resolveRole(roleHeader);
        if (role.isBlank() || (!"MENTOR".equals(role) && !"STAFF".equals(role) && !"ADMIN".equals(role))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Mentor/Staff/Admin mới có quyền truy cập");
        }
    }

    private String resolveMentorEmail(String emailHeader) {
        if (StringUtils.hasText(emailHeader)) {
            return emailHeader.trim();
        }
        if (jwtTokenProvider == null) {
            return null;
        }
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getCredentials() instanceof String token && StringUtils.hasText(token)) {
                String email = jwtTokenProvider.getEmail(token);
                return StringUtils.hasText(email) ? email.trim() : null;
            }
        } catch (Exception ignored) {}
        return null;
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
