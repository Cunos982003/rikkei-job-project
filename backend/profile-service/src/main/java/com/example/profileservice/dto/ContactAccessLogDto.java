package com.example.profileservice.dto;

import com.example.profileservice.entity.ContactAccessLog;
import lombok.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ContactAccessLogDto {
    private UUID id;
    private UUID companyId;
    private String companyName;
    private UUID hrId;
    private String hrName;
    private String hrEmail;
    private UUID userId;
    private String candidateName;
    private String candidateEmail;
    private ContactAccessLog.ViaType via;
    private OffsetDateTime createdAt;

    public static ContactAccessLogDto from(ContactAccessLog e) {
        return ContactAccessLogDto.builder()
                .id(e.getId())
                .companyId(e.getCompanyId())
                .hrId(e.getHrId())
                .userId(e.getUserId())
                .via(e.getVia())
                .createdAt(e.getCreatedAt())
                .build();
    }

    public static ContactAccessLogDto from(ContactAccessLog e, String companyName) {
        return from(e, companyName, null, null, null, null);
    }

    public static ContactAccessLogDto from(
            ContactAccessLog e,
            String companyName,
            String hrName,
            String hrEmail,
            String candidateName,
            String candidateEmail) {
        return ContactAccessLogDto.builder()
                .id(e.getId())
                .companyId(e.getCompanyId())
                .companyName(companyName)
                .hrId(e.getHrId())
                .hrName(hrName)
                .hrEmail(hrEmail)
                .userId(e.getUserId())
                .candidateName(candidateName)
                .candidateEmail(candidateEmail)
                .via(e.getVia())
                .createdAt(e.getCreatedAt())
                .build();
    }
}