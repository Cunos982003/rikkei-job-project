package com.example.evidenceservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class InternComplaintDtos {

    private InternComplaintDtos() {}

    public record CreateInternComplaintRequest(
            @NotNull(message = "Thiếu mã JD thực tập nội bộ")
            UUID jobId,
            @NotNull(message = "Thiếu mã học viên vi phạm")
            UUID violatingUserId,
            @NotBlank(message = "Vui lòng chọn mức độ vi phạm")
            String violationType,
            @NotBlank(message = "Vui lòng nhập tiêu đề khiếu nại")
            @Size(max = 255)
            String title,
            @NotBlank(message = "Vui lòng mô tả chi tiết hành vi vi phạm")
            @Size(max = 3000)
            String description,
            @Size(max = 2000)
            String evidenceNote
    ) {}

    public record StaffStep1ReviewRequest(
            @NotBlank(message = "Vui lòng chọn quyết định duyệt đơn")
            String decision, // APPROVE_TO_MENTOR | REJECT
            String confirmedViolationType,
            @Size(max = 2000)
            String note
    ) {}

    public record MentorResolutionRequest(
            @NotBlank(message = "Vui lòng chọn phương án xử lý")
            String proposedAction, // REMOVE_ONLY | REMOVE_AND_REPLACE | KEEP_INTERN
            @NotBlank(message = "Vui lòng nhập giải trình / ghi chú phương án xử lý")
            @Size(max = 3000)
            String resolutionNote,
            UUID replacementUserId
    ) {}

    public record StaffStep2DecisionRequest(
            @NotBlank(message = "Vui lòng chọn quyết định phê duyệt phương án")
            String decision, // APPROVE_AND_EXECUTE | REJECT_FOR_REVISION
            String confirmedViolationType,
            @Size(max = 2000)
            String rejectionReason,
            @Size(max = 2000)
            String suggestion,
            @Size(max = 2000)
            String approvalNote
    ) {}

    public record CancelComplaintRequest(
            @Size(max = 1000)
            String reason
    ) {}

    public record InternComplaintHistoryItem(
            UUID id,
            int roundNo,
            String eventType,
            UUID actorId,
            String actorRole,
            String actorName,
            String fromStatus,
            String toStatus,
            String proposedAction,
            UUID replacementUserId,
            String replacementUserName,
            String reason,
            String suggestion,
            OffsetDateTime createdAt
    ) {}

    public record InternComplaintResponse(
            UUID id,
            UUID jobId,
            String jobTitle,
            UUID companyId,
            String companyName,
            String iocBatchId,
            String iocBatchName,
            UUID hrUserId,
            String hrName,
            UUID violatingUserId,
            String violatingUserName,
            String violatingUserEmail,
            UUID mentorId,
            String mentorName,
            String mentorEmail,
            String violationType,
            String confirmedViolationType,
            String effectiveViolationType,
            String title,
            String description,
            String evidenceNote,
            String status,
            int revisionRound,
            UUID staffReviewerId,
            String staffReviewNote,
            OffsetDateTime staffReviewedAt,
            String proposedAction,
            String mentorResolutionNote,
            UUID replacementUserId,
            String replacementUserName,
            String replacementUserEmail,
            OffsetDateTime mentorRespondedAt,
            UUID staffApproverId,
            String staffRejectionReason,
            String staffSuggestion,
            String staffApprovalNote,
            OffsetDateTime executedAt,
            String executionError,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<InternComplaintHistoryItem> histories
    ) {}
}
