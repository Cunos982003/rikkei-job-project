package com.example.recruitment_service.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.dto.CandidateInterviewResponse;
import com.example.recruitment_service.dto.CompanyInterviewInvitationResponse;
import com.example.recruitment_service.dto.CompanyInterviewResponse;
import com.example.recruitment_service.dto.InterviewConfirmationResponse;
import com.example.recruitment_service.enums.InterviewInvitationStatus;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.dto.InterviewRecordingResponse;
import com.example.recruitment_service.dto.InterviewRecordingVersionResponse;
import com.example.recruitment_service.dto.InterviewRoomAccessResponse;
import com.example.recruitment_service.dto.InterviewScheduleResponse;
import com.example.recruitment_service.dto.InterviewSlotInput;
import com.example.recruitment_service.dto.InterviewSlotResponse;
import com.example.recruitment_service.dto.PickInterviewSlotRequest;
import com.example.recruitment_service.dto.QuickScheduleRequest;
import com.example.recruitment_service.dto.QuickScheduleResponse;
import com.example.recruitment_service.dto.RescheduleResponse;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.InterviewRecordingService;
import com.example.recruitment_service.service.InterviewScheduleService;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@Validated
@RequestMapping("/api/v1")
public class InterviewScheduleController {
    private final InterviewScheduleService interviewScheduleService;
    private final InterviewRecordingService interviewRecordingService;

    @Autowired
    public InterviewScheduleController(
            InterviewScheduleService interviewScheduleService,
            InterviewRecordingService interviewRecordingService) {
        this.interviewScheduleService = interviewScheduleService;
        this.interviewRecordingService = interviewRecordingService;
    }

    public InterviewScheduleController(InterviewScheduleService interviewScheduleService) {
        this(interviewScheduleService, null);
    }

    @Operation(summary = "Đặt lịch phỏng vấn nhanh (chuyển trạng thái, tạo vòng và đề xuất khung giờ)")
    @PostMapping("/interviews/quick-schedule")
    public ResponseEntity<ApiResponse<QuickScheduleResponse>> quickSchedule(
            @Valid @RequestBody QuickScheduleRequest request,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        QuickScheduleResponse result = interviewScheduleService.quickSchedule(
                request, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.status(201).body(ApiResponse.created("Đặt lịch phỏng vấn nhanh thành công", result));
    }

    @Operation(summary = "Tạo mới / gửi propose khung giờ phỏng vấn")
    @PostMapping("/rounds/{roundId}/slots")
    public ResponseEntity<ApiResponse<List<InterviewSlotResponse>>> proposeSlots(
            @PathVariable UUID roundId,
            @RequestBody List<InterviewSlotInput> slots,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant responseDeadline,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        List<InterviewSlotResponse> created = interviewScheduleService.proposeSlots(roundId, slots, responseDeadline, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.status(201).body(ApiResponse.created("Đề xuất khung giờ phỏng vấn thành công", created));
    }

    @Operation(summary = "Lấy danh sách vòng phỏng vấn khung giờ phỏng vấn")
    @GetMapping("/rounds/{roundId}/slots")
    public ResponseEntity<ApiResponse<List<InterviewSlotResponse>>> listRoundSlots(
            @PathVariable UUID roundId,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        List<InterviewSlotResponse> slots = interviewScheduleService.listRoundSlots(roundId, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách khung giờ phỏng vấn thành công", slots));
    }

    @Operation(summary = "Đổi lịch phỏng vấn lịch phỏng vấn")
    @PostMapping("/rounds/{roundId}/reschedule")
    public ResponseEntity<ApiResponse<RescheduleResponse>> reschedule(
            @PathVariable UUID roundId,
            @RequestBody List<InterviewSlotInput> slots,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant responseDeadline,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        RescheduleResponse response = interviewScheduleService.reschedule(roundId, slots, responseDeadline, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Đổi lịch phỏng vấn thành công", response));
    }

    @Operation(summary = "Lấy danh sách phỏng vấn của tôi")
    @GetMapping("/me/interviews")
    public ResponseEntity<ApiResponse<List<CandidateInterviewResponse>>> listMyInterviews(
            @AuthenticationPrincipal UserPrincipal candidate) {
        List<CandidateInterviewResponse> interviews = interviewScheduleService.listCandidateInterviews(candidate);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách lịch phỏng vấn thành công", interviews));
    }

    @Operation(summary = "Chọn khung giờ phỏng vấn")
    @PostMapping("/me/interviews/{roundId}/pick")
    public ResponseEntity<ApiResponse<InterviewScheduleResponse>> pickSlot(
            @PathVariable UUID roundId,
            @Valid @RequestBody PickInterviewSlotRequest request,
            @AuthenticationPrincipal UserPrincipal candidate,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = candidate != null && candidate.id() != null ? candidate.id().toString() : null;
        String trustedUserRole = candidate != null ? candidate.role() : null;
        InterviewScheduleResponse schedule =
                interviewScheduleService.pickSlot(roundId, request.slotId(), candidate, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Xác nhận lịch phỏng vấn thành công", schedule));
    }

    @Operation(summary = "Lấy danh sách doanh nghiệp phỏng vấn")
    @GetMapping("/companies/me/interviews")
    public ResponseEntity<ApiResponse<List<CompanyInterviewResponse>>> listCompanyInterviews(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        List<CompanyInterviewResponse> schedules = interviewScheduleService.listCompanyInterviews(actor, from, to);
        return ResponseEntity.ok(ApiResponse.success("Lấy lịch phỏng vấn doanh nghiệp thành công", schedules));
    }

    @Operation(summary = "Lấy danh sách doanh nghiệp phỏng vấn lời mời ứng tuyển")
    @GetMapping("/companies/me/interview-invitations")
    public ResponseEntity<ApiResponse<List<CompanyInterviewInvitationResponse>>> listCompanyInterviewInvitations(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(required = false) InterviewInvitationStatus status,
            @RequestParam(required = false) String q) {
        List<CompanyInterviewInvitationResponse> invitations =
                interviewScheduleService.listCompanyInterviewInvitations(actor, status, q);
        return ResponseEntity.ok(
                ApiResponse.success("Lấy danh sách lời mời phỏng vấn đã gửi thành công", invitations));
    }

    @Operation(summary = "Lấy phòng phỏng vấn truy cập")
    @GetMapping("/interviews/{scheduleId}/room-access")
    public ResponseEntity<ApiResponse<InterviewRoomAccessResponse>> getRoomAccess(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal UserPrincipal actor) {
        InterviewRoomAccessResponse access = interviewScheduleService.getRoomAccess(scheduleId, actor);
        return ResponseEntity.ok(ApiResponse.success("Lấy thông tin phòng phỏng vấn thành công", access));
    }

    @Operation(summary = "Hoàn tất phỏng vấn")
    @PostMapping("/interviews/{scheduleId}/complete")
    public ResponseEntity<ApiResponse<InterviewScheduleResponse>> completeInterview(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal UserPrincipal actor) {
        InterviewScheduleResponse schedule = interviewScheduleService.completeInterview(scheduleId, actor);
        return ResponseEntity.ok(ApiResponse.success("Kết thúc buổi phỏng vấn thành công", schedule));
    }

    @Operation(summary = "Lấy danh sách doanh nghiệp phỏng vấn lịch sử")
    @GetMapping("/companies/me/interview-history")
    public ResponseEntity<ApiResponse<List<CompanyInterviewResponse>>> listCompanyInterviewHistory(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(required = false) InterviewRoundResult result,
            @RequestParam(required = false) String q) {
        List<CompanyInterviewResponse> history =
                interviewScheduleService.listCompanyInterviewHistory(actor, result, q);
        return ResponseEntity.ok(ApiResponse.success("Lấy lịch sử phỏng vấn thành công", history));
    }

    @Operation(summary = "Lấy danh sách bản ghi hình")
    @GetMapping("/interviews/{scheduleId}/recordings")
    public ResponseEntity<ApiResponse<List<InterviewRecordingVersionResponse>>> listRecordings(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal UserPrincipal actor) {
        List<InterviewRecordingVersionResponse> versions = interviewRecordingService.listRecordings(scheduleId, actor);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách video ghi hình thành công", versions));
    }

    @Operation(summary = "Cấp bản ghi hình stream token")
    @GetMapping("/interviews/{scheduleId}/recordings/stream-token")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> issueRecordingStreamToken(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal UserPrincipal actor) {
        var tokenInfo = interviewRecordingService.issueStreamToken(scheduleId, actor);
        return ResponseEntity.ok(ApiResponse.success("Cấp token phát video thành công", tokenInfo));
    }

    @Operation(summary = "Lấy bản ghi hình trạng thái")
    @GetMapping("/interviews/{scheduleId}/recordings/status")
    public ResponseEntity<ApiResponse<InterviewRecordingResponse>> getRecordingStatus(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal UserPrincipal actor) {
        InterviewRecordingResponse response = interviewRecordingService.getRecordingStatus(scheduleId, actor);
        return ResponseEntity.ok(ApiResponse.success("Lấy trạng thái ghi hình thành công", response));
    }

    @Operation(summary = "Tải lên bản ghi hình đoạn ghi hình")
    @PostMapping(value = "/interviews/{scheduleId}/recordings/segments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<InterviewRecordingResponse>> uploadRecordingSegment(
            @PathVariable UUID scheduleId,
            @RequestParam("segmentIndex") int segmentIndex,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal actor) {
        InterviewRecordingResponse response =
                interviewRecordingService.uploadSegment(scheduleId, segmentIndex, file, actor);
        return ResponseEntity.ok(ApiResponse.success("Tải lên đoạn ghi hình thành công", response));
    }

    @Operation(summary = "Hoàn tất bản ghi hình")
    @PostMapping("/interviews/{scheduleId}/recordings/finalize")
    public ResponseEntity<ApiResponse<InterviewRecordingResponse>> finalizeRecording(
            @PathVariable UUID scheduleId,
            @RequestParam(required = false) Integer durationSeconds,
            @AuthenticationPrincipal UserPrincipal actor) {
        InterviewRecordingResponse response =
                interviewRecordingService.finalizeRecording(scheduleId, durationSeconds, actor);
        return ResponseEntity.ok(ApiResponse.success("Tổng hợp video phỏng vấn thành công", response));
    }

    @Operation(summary = "Phát trực tiếp bản ghi hình")
    @GetMapping("/interviews/{scheduleId}/recording")
    public ResponseEntity<?> streamRecording(
            @PathVariable UUID scheduleId,
            @RequestParam(defaultValue = "false") boolean download,
            @RequestParam(required = false) String streamToken,
            @RequestParam(required = false) UUID recordingId,
            @RequestHeader HttpHeaders headers,
            @AuthenticationPrincipal UserPrincipal actor) {
        return interviewRecordingService.streamRecording(scheduleId, actor, streamToken, recordingId, headers, download);
    }

    @Operation(summary = "Xác nhận attendance")
    @PostMapping("/interviews/confirmation")
    public ResponseEntity<ApiResponse<InterviewConfirmationResponse>> confirmAttendance(
            @RequestBody ConfirmAttendanceRequest request) {
        InterviewConfirmationResponse response = interviewScheduleService.confirmAttendance(
                request != null ? request.token() : null,
                request != null ? request.action() : null);
        return ResponseEntity.ok(ApiResponse.success(response.message(), response));
    }

    public record ConfirmAttendanceRequest(String token, String action) {
    }
}
