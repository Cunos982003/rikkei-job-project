package com.example.jobservice.internalproposal.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.*;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Internal Internship Proposals", description = "API phối hợp Mentor - HR cho đề xuất thực tập nội bộ và JD Private")
public class InternalProposalController {

    private final InternalProposalService proposalService;

    public InternalProposalController(InternalProposalService proposalService) {
        this.proposalService = proposalService;
    }

    @PostMapping("/api/v1/mentor/internal-proposals")
    @PreAuthorize("hasRole('MENTOR')")
    @Operation(summary = "Mentor tạo đề xuất thực tập nội bộ gửi HR")
    public ResponseEntity<ApiResponse<ProposalResponse>> createProposal(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateProposalRequest request) {
        ProposalResponse response = proposalService.createProposal(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi đề xuất thực tập nội bộ thành công", response));
    }

    @GetMapping("/api/v1/mentor/internal-proposals")
    @PreAuthorize("hasRole('MENTOR')")
    @Operation(summary = "Danh sách đề xuất thực tập nội bộ của Mentor")
    public ResponseEntity<ApiResponse<PageResult<ProposalResponse>>> listMentorProposals(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách đề xuất thành công",
                proposalService.listMentorProposals(principal, status, page, size)));
    }

    @GetMapping("/api/v1/hr/internal-proposals")
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Danh sách đề xuất thực tập nội bộ gửi đến công ty của HR")
    public ResponseEntity<ApiResponse<PageResult<ProposalResponse>>> listHrProposals(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách đề xuất thực tập nội bộ thành công",
                proposalService.listHrProposals(principal, status, page, size)));
    }

    @GetMapping("/api/v1/internal-proposals/{id}")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Chi tiết đề xuất thực tập nội bộ kèm danh sách ứng viên và trao đổi")
    public ResponseEntity<ApiResponse<ProposalResponse>> getProposalDetail(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy chi tiết đề xuất thành công",
                proposalService.getProposalDetail(id, principal)));
    }

    @PostMapping("/api/v1/internal-proposals/{id}/messages")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Gửi tin nhắn trao đổi giữa Mentor, HR và Staff trên đề xuất / JD nội bộ")
    public ResponseEntity<ApiResponse<ProposalResponse>> postMessage(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ProposalMessageRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Gửi phản hồi thành công",
                proposalService.postMessage(id, principal, request)));
    }

    @GetMapping("/api/v1/internal-proposals/by-job/{jobId}")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Lấy (hoặc khởi tạo) luồng trao đổi gắn với JD nội bộ theo jobId")
    public ResponseEntity<ApiResponse<ProposalResponse>> getProposalByJob(
            @PathVariable UUID jobId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy thông tin trao đổi JD nội bộ thành công",
                proposalService.getOrCreateProposalByJobId(jobId, principal)));
    }

    @PostMapping("/api/v1/internal-proposals/by-job/{jobId}/messages")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Gửi tin nhắn trao đổi trực tiếp theo jobId của JD nội bộ (Staff ↔ HR ↔ Mentor)")
    public ResponseEntity<ApiResponse<ProposalResponse>> postMessageByJob(
            @PathVariable UUID jobId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ProposalMessageRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Gửi tin nhắn trao đổi thành công",
                proposalService.postMessageByJobId(jobId, principal, request)));
    }

    @PostMapping("/api/v1/hr/internal-proposals/{id}/accept")
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "HR chấp nhận & kích hoạt đề xuất JD Nội bộ do Staff gửi tới")
    public ResponseEntity<ApiResponse<ProposalResponse>> acceptStaffProposal(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã chấp nhận đề xuất và kích hoạt JD Nội bộ thành công",
                proposalService.acceptStaffProposal(id, principal)));
    }

    @PostMapping("/api/v1/hr/internal-proposals/{id}/reject")
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "HR từ chối đề xuất thực tập nội bộ")
    public ResponseEntity<ApiResponse<ProposalResponse>> rejectProposal(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RejectProposalRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã từ chối đề xuất thực tập nội bộ",
                proposalService.rejectProposal(id, principal, request)));
    }

    @PostMapping("/api/v1/hr/internal-proposals/private-jd")
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "HR khởi tạo đề xuất JD Nội bộ gửi Staff chọn Đợt IOC, Giảng viên và Danh sách ứng viên")
    public ResponseEntity<ApiResponse<ProposalResponse>> createHrPrivateJdProposal(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateHrPrivateJdProposalRequest request) {
        ProposalResponse response = proposalService.createHrPrivateJdProposal(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Đã gửi đề xuất JD Nội bộ tới Staff thành công", response));
    }

    @PostMapping("/api/v1/staff/internal-proposals/private-jd")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Staff tạo & gửi đề xuất Đợt IOC, Giảng viên, Ứng viên (tùy chọn kèm JD) tới Công ty và tài khoản HR chỉ định")
    public ResponseEntity<ApiResponse<ProposalResponse>> createStaffPrivateJdProposal(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateStaffPrivateJdProposalRequest request) {
        ProposalResponse response = proposalService.createStaffPrivateJdProposal(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Đã gửi đề xuất thực tập nội bộ tới HR thành công", response));
    }

    @PutMapping("/api/v1/internal-proposals/{id}/staff-review")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Staff cập nhật Đợt IOC, Giảng viên, Ứng viên (hoặc JD) và gửi lại HR xác nhận")
    public ResponseEntity<ApiResponse<ProposalResponse>> reviewProposalByStaff(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody StaffProposalReviewRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật thông tin thực tập và gửi lại HR xác nhận",
                proposalService.reviewProposalByStaff(id, principal, request)));
    }

    @PutMapping("/api/v1/internal-proposals/{id}/hr-review")
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "HR tạo hoặc chỉnh sửa thông tin JD trên đề xuất và gửi lại Staff xác nhận")
    public ResponseEntity<ApiResponse<ProposalResponse>> reviewProposalByHr(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody HrProposalReviewRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật nội dung JD và gửi lại Staff xác nhận",
                proposalService.reviewProposalByHr(id, principal, request)));
    }

    @PostMapping("/api/v1/internal-proposals/{id}/confirm")
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Bên đang giữ lượt xác nhận chốt cuối (không thay đổi thêm) để tạo và kích hoạt JD Nội bộ")
    public ResponseEntity<ApiResponse<ProposalResponse>> confirmProposal(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã xác nhận chốt cuối và kích hoạt JD Nội bộ thành công",
                proposalService.confirmProposal(id, principal)));
    }

    @PostMapping("/api/v1/staff/internal-proposals/{id}/reject")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Staff từ chối đề xuất JD Nội bộ kèm lý do")
    public ResponseEntity<ApiResponse<ProposalResponse>> rejectProposalByStaff(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RejectProposalRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã từ chối đề xuất thực tập nội bộ",
                proposalService.rejectProposalByStaff(id, principal, request)));
    }

    @GetMapping("/api/v1/internal-proposals/discussions")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách luồng trao đổi JD Nội bộ theo tài khoản hiện tại (Zalo-style hub)")
    public ResponseEntity<ApiResponse<List<ProposalResponse>>> listMyDiscussions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách luồng trao đổi JD Nội bộ thành công",
                proposalService.listMyDiscussions(principal, status)));
    }

    @GetMapping("/api/v1/staff/internal-proposals")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách toàn bộ JD / đề xuất thực tập nội bộ để Staff quản lý và phê duyệt")
    public ResponseEntity<ApiResponse<List<ProposalResponse>>> listStaffProposals(
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "ALL") String source) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách đề xuất JD Nội bộ của Staff thành công",
                proposalService.listStaffProposals(status, source)));
    }

    @GetMapping("/api/v1/internal-proposals/companies/{companyId}/hr-accounts")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách tài khoản HR thuộc công ty để Staff chọn gửi đề xuất JD Nội bộ")
    public ResponseEntity<ApiResponse<List<CompanyHrOptionDto>>> listCompanyHrAccounts(
            @PathVariable UUID companyId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách tài khoản HR theo doanh nghiệp thành công",
                proposalService.listCompanyHrAccounts(companyId)));
    }

    @GetMapping("/api/v1/hr/mentors")
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách Mentor hoạt động để HR assign vào JD nội bộ")
    public ResponseEntity<ApiResponse<List<MentorLookupDto>>> listMentors(
            @RequestParam(required = false) String q) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách Mentor thành công",
                proposalService.listMentors(q)));
    }

    @GetMapping("/api/v1/internal-proposals/candidates/lookup")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Tra cứu ứng viên để thêm vào đề xuất hoặc JD nội bộ")
    public ResponseEntity<ApiResponse<List<CandidateLookupDto>>> lookupCandidates(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false, defaultValue = "") String keyword) {
        return ResponseEntity.ok(ApiResponse.success(
                "Tra cứu ứng viên thành công",
                proposalService.searchCandidates(principal, keyword)));
    }

    @GetMapping("/api/v1/internal-proposals/candidates/eligibility")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Tra cứu ứng viên kèm trạng thái đủ điều kiện tham gia đợt thực tập IOC")
    public ResponseEntity<ApiResponse<List<CandidateEligibilityDto>>> listCandidateEligibility(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String batchId,
            @RequestParam(required = false) UUID jobId,
            @RequestParam(required = false, defaultValue = "") String keyword) {
        return ResponseEntity.ok(ApiResponse.success(
                "Tra cứu điều kiện tham gia đợt IOC thành công",
                proposalService.listCandidatesWithEligibility(principal, batchId, jobId, keyword)));
    }

    @GetMapping("/api/v1/internal-proposals/companies/active")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách doanh nghiệp đang hoạt động để Mentor chọn gửi đề xuất")
    public ResponseEntity<ApiResponse<List<ActiveCompanyOptionDto>>> listActiveCompanies() {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách doanh nghiệp thành công",
                proposalService.listActiveCompanies()));
    }

    @GetMapping("/api/v1/internal-proposals/ioc-batches")
    @PreAuthorize("hasAnyRole('MENTOR', 'HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách đợt thực tập IOC hiện hành")
    public ResponseEntity<ApiResponse<List<IocBatchOptionDto>>> listIocBatches() {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách đợt thực tập IOC thành công",
                proposalService.listIocBatches()));
    }
}
