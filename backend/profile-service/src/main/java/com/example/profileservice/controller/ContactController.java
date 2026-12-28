package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.ContactRequestDto;
import com.example.profileservice.dto.ContactAccessLogDto;
import com.example.profileservice.entity.ContactRequest;
import com.example.profileservice.service.ContactAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ContactController {

    private final ContactAccessService contactAccessService;

    private UUID resolveUserId(UUID headerUserId) {
        if (headerUserId != null) return headerUserId;
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            try { return UUID.fromString(auth.getName()); } catch (Exception ignored) {}
        }
        return null;
    }

    // ========== HR Endpoints ==========

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/candidates/{userId}/contact-requests")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<ApiResponse<ContactRequestDto>> createContactRequest(
            @RequestHeader(value = "X-User-Id", required = false) UUID hrId,
            @RequestHeader(value = "X-Company-Id", required = false) UUID headerCompanyId,
            @PathVariable UUID userId,
            @Valid @RequestBody ContactRequestDto.CreateRequest request) {
        UUID effectiveHrId = resolveUserId(hrId);
        if (effectiveHrId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        UUID companyId = getCompanyIdForHr(effectiveHrId, headerCompanyId);

        ContactRequestDto dto = ContactRequestDto.from(
                contactAccessService.requestContactAccess(companyId, effectiveHrId, userId, request.getJobId(), request.getReason())
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Gửi yêu cầu mở liên hệ thành công", dto));
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/candidates/{userId}/contact")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<ApiResponse<ContactAccessService.ContactResponse>> getContact(
            @RequestHeader(value = "X-User-Id", required = false) UUID hrId,
            @RequestHeader(value = "X-Company-Id", required = false) UUID headerCompanyId,
            @PathVariable UUID userId) {
        UUID effectiveHrId = resolveUserId(hrId);
        if (effectiveHrId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        UUID companyId = getCompanyIdForHr(effectiveHrId, headerCompanyId);

        try {
            ContactAccessService.ContactResponse contact = contactAccessService.getContact(companyId, effectiveHrId, userId);
            return ResponseEntity.ok(ApiResponse.success("Lấy thông tin liên hệ thành công", contact));
        } catch (ContactAccessService.ContactAccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "CONTACT_LOCKED"));
        }
    }

    @Operation(summary = "Lấy truy cập nhật ký của tôi")
    @GetMapping("/me/contact-access-logs")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<List<ContactAccessLogDto>>> getMyAccessLogs(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<ContactAccessLogDto> logs = contactAccessService.getMyAccessLogsWithCompanyName(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký xem liên hệ thành công", logs));
    }

    // ========== CANDIDATE Approval Endpoints ==========

    @Operation(summary = "Ứng viên lấy danh sách yêu cầu mở thông tin liên hệ của mình")
    @GetMapping("/me/contact-requests")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<List<ContactRequestDto>>> getMyContactRequests(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestParam(required = false) ContactRequest.ContactRequestStatus status) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<ContactRequestDto> requests = contactAccessService.getContactRequestsForCandidate(effectiveUserId, status);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách yêu cầu mở liên hệ thành công", requests));
    }

    @Operation(summary = "Ứng viên chấp thuận yêu cầu mở thông tin liên hệ")
    @PostMapping("/me/contact-requests/{id}/approve")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<ContactRequestDto>> approveMyContactRequest(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID id) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        ContactRequestDto dto = ContactRequestDto.from(
                contactAccessService.approveRequestByCandidate(id, effectiveUserId)
        );
        return ResponseEntity.ok(ApiResponse.success("Đã chấp thuận mở thông tin liên hệ", dto));
    }

    @Operation(summary = "Ứng viên từ chối yêu cầu mở thông tin liên hệ")
    @PostMapping("/me/contact-requests/{id}/reject")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<ContactRequestDto>> rejectMyContactRequest(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @PathVariable UUID id,
            @RequestBody(required = false) ContactRequestDto.RejectRequest request) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        String reason = request != null ? request.getReason() : null;
        ContactRequestDto dto = ContactRequestDto.from(
                contactAccessService.rejectRequestByCandidate(id, effectiveUserId, reason)
        );
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối yêu cầu mở thông tin liên hệ", dto));
    }

    // ========== STAFF Audit Endpoints (Read-only) ==========

    @Operation(summary = "Cán bộ vận hành tra cứu lịch sử yêu cầu mở liên hệ (chỉ xem)")
    @GetMapping("/staff/contact-requests")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<ContactRequestDto>>> getContactRequests(
            @RequestHeader(value = "X-User-Id", required = false) UUID staffId,
            @RequestParam(required = false) ContactRequest.ContactRequestStatus status) {
        UUID effectiveStaffId = resolveUserId(staffId);
        if (effectiveStaffId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<ContactRequestDto> requests = contactAccessService.getContactRequestDtos(status);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách yêu cầu thành công", requests));
    }

    @Operation(summary = "Lấy Cán bộ truy cập nhật ký")
    @GetMapping("/staff/contact-access-logs")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<ContactAccessLogDto>>> getStaffAccessLogs(
            @RequestHeader(value = "X-User-Id", required = false) UUID staffId,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) OffsetDateTime from,
            @RequestParam(required = false) OffsetDateTime to) {
        UUID effectiveStaffId = resolveUserId(staffId);
        if (effectiveStaffId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        List<ContactAccessLogDto> logs = contactAccessService.getAccessLogsWithCompanyName(companyId, userId, from, to);
        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký xem liên hệ thành công", logs));
    }

    private UUID getCompanyIdForHr(UUID hrId, UUID headerCompanyId) {
        if (headerCompanyId == null) {
            throw new org.springframework.security.access.AccessDeniedException("Tài khoản HR chưa gắn doanh nghiệp");
        }
        return headerCompanyId;
    }
}