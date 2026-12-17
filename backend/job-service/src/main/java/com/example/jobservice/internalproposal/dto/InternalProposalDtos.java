package com.example.jobservice.internalproposal.dto;

import com.example.jobservice.internalproposal.domain.ProposalStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class InternalProposalDtos {

    private InternalProposalDtos() {}

    public record ProposalCandidateInput(
            @NotNull(message = "Thiếu userId của ứng viên")
            UUID userId,
            String candidateEmail,
            String candidateName,
            @Size(max = 500)
            String note
    ) {}

    public record CreateProposalRequest(
            @NotNull(message = "Vui lòng chọn doanh nghiệp tiếp nhận")
            UUID companyId,
            @NotBlank(message = "Tiêu đề đề xuất không được để trống")
            @Size(max = 255)
            String title,
            @NotBlank(message = "Vị trí thực tập không được để trống")
            @Size(max = 255)
            String position,
            @NotBlank(message = "Mã đợt thực tập IOC không được để trống")
            @Size(max = 100)
            String iocBatchId,
            @Size(max = 200)
            String iocBatchName,
            @Size(max = 200)
            String groupName,
            @Size(max = 300)
            String topicName,
            Integer durationWeeks,
            LocalDate startDate,
            LocalDate endDate,
            String message,
            @NotEmpty(message = "Vui lòng chọn ít nhất 1 ứng viên tham gia")
            List<ProposalCandidateInput> candidates
    ) {}

    public record ProposalMessageRequest(
            @NotBlank(message = "Nội dung trao đổi không được để trống")
            @Size(max = 2000)
            String content
    ) {}

    public record RejectProposalRequest(
            @NotBlank(message = "Vui lòng nhập lý do từ chối")
            @Size(max = 1000)
            String reason
    ) {}

    public record ProposalCandidateDto(
            UUID userId,
            String candidateEmail,
            String candidateName,
            String note
    ) {}

    public record ProposalMessageDto(
            UUID id,
            UUID senderId,
            String senderRole,
            String senderName,
            String content,
            OffsetDateTime createdAt
    ) {}

    public record ProposalResponse(
            UUID id,
            UUID mentorId,
            String mentorEmail,
            String mentorName,
            UUID companyId,
            String companyName,
            String title,
            String position,
            String iocBatchId,
            String iocBatchName,
            String groupName,
            String topicName,
            Integer durationWeeks,
            LocalDate startDate,
            LocalDate endDate,
            String message,
            String hrNote,
            ProposalStatus status,
            UUID createdJobId,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<ProposalCandidateDto> candidates,
            List<ProposalMessageDto> messages,
            String createdJobStatus,
            String createdJobRejectedReason,
            String createdJobReviewedBy,
            OffsetDateTime createdJobReviewedAt
    ) {
        public ProposalResponse(
                UUID id,
                UUID mentorId,
                String mentorEmail,
                String mentorName,
                UUID companyId,
                String companyName,
                String title,
                String position,
                String iocBatchId,
                String iocBatchName,
                String groupName,
                String topicName,
                Integer durationWeeks,
                LocalDate startDate,
                LocalDate endDate,
                String message,
                String hrNote,
                ProposalStatus status,
                UUID createdJobId,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt,
                List<ProposalCandidateDto> candidates,
                List<ProposalMessageDto> messages
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    null, null, null, null);
        }
    }

    public record MentorLookupDto(
            UUID id,
            String email,
            String fullName
    ) {}

    public record CandidateLookupDto(
            UUID userId,
            String fullName,
            String email,
            String classCode
    ) {}

    public record ActiveCompanyOptionDto(
            UUID id,
            String name,
            String city,
            String logoUrl
    ) {}

    public record IocBatchOptionDto(
            String id,
            String name,
            String status,
            String startDate,
            String endDate,
            Integer durationWeeks
    ) {
        public IocBatchOptionDto(String id, String name, String status, String startDate, String endDate) {
            this(id, name, status, startDate, endDate, computeDurationWeeks(startDate, endDate));
        }

        public static Integer computeDurationWeeks(String startDateStr, String endDateStr) {
            if (startDateStr == null || startDateStr.isBlank() || endDateStr == null || endDateStr.isBlank()) {
                return null;
            }
            try {
                LocalDate start = LocalDate.parse(startDateStr.trim());
                LocalDate end = LocalDate.parse(endDateStr.trim());
                if (end.isBefore(start)) return 1;
                long inclusiveDays = java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1L;
                return (int) Math.max(1L, (inclusiveDays + 6L) / 7L);
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    public record CandidateEligibilityDto(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            boolean eligible,
            boolean alreadyActiveInBatch,
            boolean batchSuspended,
            boolean globalRevoked,
            String ineligibleReason,
            boolean hasActiveInternship,
            String activeInternshipLabel
    ) {
        public CandidateEligibilityDto(
                UUID userId,
                String fullName,
                String email,
                String classCode,
                boolean eligible,
                boolean alreadyActiveInBatch,
                boolean batchSuspended,
                boolean globalRevoked,
                String ineligibleReason
        ) {
            this(userId, fullName, email, classCode, eligible, alreadyActiveInBatch, batchSuspended, globalRevoked, ineligibleReason, false, null);
        }
    }
}
