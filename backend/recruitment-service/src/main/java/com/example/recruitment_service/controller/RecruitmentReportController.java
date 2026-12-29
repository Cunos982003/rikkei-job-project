package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.dto.RecruitmentReportDtos.RecruitmentReportResponse;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.RecruitmentReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports/recruitment")
@Tag(name = "Recruitment Reports", description = "Báo cáo hiệu quả tuyển dụng & xuất Excel (UT-05)")
public class RecruitmentReportController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final RecruitmentReportService reportService;

    public RecruitmentReportController(RecruitmentReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Lấy báo cáo phễu tuyển dụng theo thời gian, công ty, JD và khoá học")
    public ResponseEntity<ApiResponse<RecruitmentReportResponse>> getReport(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) UUID jobId,
            @RequestParam(required = false) String courseName) {
        boolean isHr = user != null && "HR".equalsIgnoreCase(user.role());
        UUID effectiveCompanyId = isHr ? user.companyId() : companyId;
        boolean hrMissingCompany = isHr && effectiveCompanyId == null;
        String effectiveCourse = isHr ? null : courseName;
        UUID actorUserId = isHr ? user.id() : null;

        RecruitmentReportResponse report = reportService.getReport(
                from, to, effectiveCompanyId, jobId, effectiveCourse, isHr, hrMissingCompany, actorUserId);

        return ResponseEntity.ok(ApiResponse.success("Lấy báo cáo tuyển dụng thành công", report));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Xuất báo cáo tuyển dụng ra file Excel (.xlsx)")
    public ResponseEntity<byte[]> exportReport(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) UUID jobId,
            @RequestParam(required = false) String courseName) {
        boolean isHr = user != null && "HR".equalsIgnoreCase(user.role());
        UUID effectiveCompanyId = isHr ? user.companyId() : companyId;
        boolean hrMissingCompany = isHr && effectiveCompanyId == null;
        String effectiveCourse = isHr ? null : courseName;
        UUID actorUserId = isHr ? user.id() : null;

        byte[] bytes = reportService.exportReportExcel(
                from, to, effectiveCompanyId, jobId, effectiveCourse, isHr, hrMissingCompany, actorUserId);

        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"bao-cao-tuyen-dung.xlsx\"")
                .body(bytes);
    }
}
