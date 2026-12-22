package com.example.jobservice.internalproposal.dto;

import com.example.jobservice.internalproposal.domain.ProposalStatus;
import com.example.jobservice.job.domain.JobLevel;
import com.example.jobservice.job.domain.WorkMode;
import com.example.jobservice.job.dto.JobSkillItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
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

    public record ProposalParticipantDto(
            UUID userId,
            String name,
            String email,
            String role,
            boolean online
    ) {}

    public record ProposalSkillDraftDto(
            String skillId,
            String skillCode,
            String skillName,
            boolean required,
            int minScore
    ) {}

    public record ProposalJdDraftDto(
            String title,
            String position,
            JobLevel level,
            Integer quantity,
            String city,
            String address,
            WorkMode workMode,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,
            LocalDate deadline,
            List<ProposalSkillDraftDto> skills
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
            OffsetDateTime createdJobReviewedAt,
            String createdByRole,
            UUID createdByUserId,
            String createdByName,
            UUID targetHrId,
            String targetHrEmail,
            String targetHrName,
            boolean hrModified,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            List<ProposalParticipantDto> participants,
            String awaitingParty,
            String lastUpdatedByRole,
            int revisionCount,
            UUID evaluationTemplateId,
            String evaluationTemplateName,
            ProposalJdDraftDto jdDraft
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
                List<ProposalMessageDto> messages,
                String createdJobStatus,
                String createdJobRejectedReason,
                String createdJobReviewedBy,
                OffsetDateTime createdJobReviewedAt,
                String createdByRole,
                UUID createdByUserId,
                String createdByName,
                UUID targetHrId,
                String targetHrEmail,
                String targetHrName,
                boolean hrModified,
                BigDecimal salaryMin,
                BigDecimal salaryMax,
                List<ProposalParticipantDto> participants
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    createdJobStatus, createdJobRejectedReason, createdJobReviewedBy, createdJobReviewedAt,
                    createdByRole, createdByUserId, createdByName, targetHrId, targetHrEmail, targetHrName,
                    hrModified, salaryMin, salaryMax, participants,
                    null, null, 0, null, null, null);
        }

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
                List<ProposalMessageDto> messages,
                String createdJobStatus,
                String createdJobRejectedReason,
                String createdJobReviewedBy,
                OffsetDateTime createdJobReviewedAt,
                String createdByRole,
                UUID createdByUserId,
                String createdByName,
                UUID targetHrId,
                String targetHrEmail,
                String targetHrName,
                boolean hrModified,
                BigDecimal salaryMin,
                BigDecimal salaryMax
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    createdJobStatus, createdJobRejectedReason, createdJobReviewedBy, createdJobReviewedAt,
                    createdByRole, createdByUserId, createdByName, targetHrId, targetHrEmail, targetHrName,
                    hrModified, salaryMin, salaryMax, List.of());
        }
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
                List<ProposalMessageDto> messages,
                String createdJobStatus,
                String createdJobRejectedReason,
                String createdJobReviewedBy,
                OffsetDateTime createdJobReviewedAt,
                String createdByRole,
                UUID createdByUserId,
                String createdByName,
                UUID targetHrId,
                String targetHrEmail,
                String targetHrName,
                boolean hrModified
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    createdJobStatus, createdJobRejectedReason, createdJobReviewedBy, createdJobReviewedAt,
                    createdByRole, createdByUserId, createdByName, targetHrId, targetHrEmail, targetHrName,
                    hrModified, null, null);
        }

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
                List<ProposalMessageDto> messages,
                String createdJobStatus,
                String createdJobRejectedReason,
                String createdJobReviewedBy,
                OffsetDateTime createdJobReviewedAt,
                String createdByRole,
                UUID createdByUserId,
                String createdByName,
                UUID targetHrId,
                String targetHrEmail,
                String targetHrName
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    createdJobStatus, createdJobRejectedReason, createdJobReviewedBy, createdJobReviewedAt,
                    createdByRole, createdByUserId, createdByName, targetHrId, targetHrEmail, targetHrName, false, null, null);
        }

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
                List<ProposalMessageDto> messages,
                String createdJobStatus,
                String createdJobRejectedReason,
                String createdJobReviewedBy,
                OffsetDateTime createdJobReviewedAt
        ) {
            this(id, mentorId, mentorEmail, mentorName, companyId, companyName, title, position,
                    iocBatchId, iocBatchName, groupName, topicName, durationWeeks, startDate, endDate,
                    message, hrNote, status, createdJobId, createdAt, updatedAt, candidates, messages,
                    createdJobStatus, createdJobRejectedReason, createdJobReviewedBy, createdJobReviewedAt,
                    "MENTOR", null, null, null, null, null, false, null, null);
        }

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
                    null, null, null, null, "MENTOR", null, null, null, null, null, false, null, null);
        }
    }

    public record CompanyHrOptionDto(
            UUID id,
            String email,
            String fullName,
            String status,
            boolean locked
    ) {}

    public record CreateStaffPrivateJdProposalRequest(
            @NotNull(message = "Vui lòng chọn doanh nghiệp tiếp nhận")
            UUID companyId,

            @NotNull(message = "Vui lòng chọn HR nhận đề xuất")
            UUID targetHrId,

            @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự")
            String title,

            @Size(max = 255, message = "Vị trí không được vượt quá 255 ký tự")
            String position,

            JobLevel level,

            @Min(value = 1, message = "Số lượng tuyển phải lớn hơn hoặc bằng 1")
            Integer quantity,

            String city,
            String address,

            WorkMode workMode,

            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,

            LocalDate deadline,

            @NotBlank(message = "Vui lòng chọn Đợt thực tập IOC")
            @Size(max = 100)
            String iocBatchId,

            @Size(max = 200)
            String iocBatchName,

            @Min(value = 1, message = "Thời lượng thực tập tối thiểu 1 tuần")
            Integer durationWeeks,

            @NotNull(message = "Vui lòng chọn Giảng viên / Mentor phụ trách")
            UUID assignedMentorId,

            UUID evaluationTemplateId,

            @Size(max = 200)
            String evaluationTemplateName,

            @NotEmpty(message = "Vui lòng chọn ít nhất 1 ứng viên tham gia")
            List<UUID> enrolledCandidateIds,

            List<@Valid JobSkillItem> skills,

            @Size(max = 2000)
            String message
    ) {}

    public record CreateHrPrivateJdProposalRequest(
            @NotBlank(message = "Tiêu đề không được để trống")
            @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự")
            String title,

            @NotBlank(message = "Vị trí không được để trống")
            @Size(max = 255, message = "Vị trí không được vượt quá 255 ký tự")
            String position,

            @NotNull(message = "Cấp bậc không được để trống")
            JobLevel level,

            @NotNull(message = "Số lượng tuyển không được để trống")
            @Min(value = 1, message = "Số lượng tuyển phải lớn hơn hoặc bằng 1")
            Integer quantity,

            String city,
            String address,

            @NotNull(message = "Chế độ làm việc không được để trống")
            WorkMode workMode,

            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,

            @NotNull(message = "Hạn nộp hồ sơ không được để trống")
            LocalDate deadline,

            @NotEmpty(message = "Cần ít nhất 1 kỹ năng yêu cầu")
            List<@Valid JobSkillItem> skills,

            @Size(max = 2000)
            String message
    ) {}

    public record HrProposalReviewRequest(
            @NotBlank(message = "Tiêu đề không được để trống")
            @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự")
            String title,

            @NotBlank(message = "Vị trí không được để trống")
            @Size(max = 255, message = "Vị trí không được vượt quá 255 ký tự")
            String position,

            @NotNull(message = "Cấp bậc không được để trống")
            JobLevel level,

            @NotNull(message = "Số lượng tuyển không được để trống")
            @Min(value = 1, message = "Số lượng tuyển phải lớn hơn hoặc bằng 1")
            Integer quantity,

            String city,
            String address,

            @NotNull(message = "Chế độ làm việc không được để trống")
            WorkMode workMode,

            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String description,
            String requirements,
            String benefits,

            @NotNull(message = "Hạn nộp hồ sơ không được để trống")
            LocalDate deadline,

            @NotEmpty(message = "Cần ít nhất 1 kỹ năng yêu cầu")
            List<@Valid JobSkillItem> skills,

            @Size(max = 2000)
            String comment
    ) {}

    public record StaffProposalReviewRequest(
            @NotBlank(message = "Vui lòng chọn Đợt thực tập IOC")
            @Size(max = 100)
            String iocBatchId,

            @Size(max = 200)
            String iocBatchName,

            @Min(value = 1, message = "Thời lượng thực tập tối thiểu 1 tuần")
            Integer durationWeeks,

            @NotNull(message = "Vui lòng chọn Giảng viên / Mentor phụ trách")
            UUID assignedMentorId,

            UUID evaluationTemplateId,

            @Size(max = 200)
            String evaluationTemplateName,

            @NotEmpty(message = "Vui lòng chọn ít nhất 1 ứng viên tham gia")
            List<UUID> enrolledCandidateIds,

            CreateHrPrivateJdProposalRequest jdDraft,

            @Size(max = 2000)
            String comment
    ) {}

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
