package com.example.profileservice.dto;

import com.example.profileservice.entity.ContactRequest;
import lombok.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ContactRequestDto {
    private UUID id;
    private UUID companyId;
    private String companyName;
    private UUID hrId;
    private String hrName;
    private String hrEmail;
    private UUID userId;
    private String candidateName;
    private String candidateEmail;
    private UUID jobId;
    private String reason;
    private String rejectReason;
    private ContactRequest.ContactRequestStatus status;
    private UUID reviewedBy;
    private OffsetDateTime reviewedAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    // For HR create request
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CreateRequest {
        private UUID jobId;
        private String reason;
    }

    // For candidate reject
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class RejectRequest {
        private String reason;
    }

    public static ContactRequestDto from(ContactRequest e) {
        return from(e, null, null, null, null, null);
    }

    public static ContactRequestDto from(
            ContactRequest e,
            String companyName,
            String hrName,
            String hrEmail,
            String candidateName,
            String candidateEmail) {
        return ContactRequestDto.builder()
                .id(e.getId())
                .companyId(e.getCompanyId())
                .companyName(companyName)
                .hrId(e.getHrId())
                .hrName(hrName)
                .hrEmail(hrEmail)
                .userId(e.getUserId())
                .candidateName(candidateName)
                .candidateEmail(candidateEmail)
                .jobId(e.getJobId())
                .reason(e.getReason())
                .rejectReason(e.getRejectReason())
                .status(e.getStatus())
                .reviewedBy(e.getReviewedBy())
                .reviewedAt(e.getReviewedAt())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .build();
    }
}