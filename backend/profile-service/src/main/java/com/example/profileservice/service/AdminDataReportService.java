package com.example.profileservice.service;

import com.example.profileservice.dto.DataReportAdminResponse;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.DataReport;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.DataReportRepository;
import com.example.profileservice.repository.SkillEvidenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminDataReportService {

    private final DataReportRepository dataReportRepository;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final CandidateProfileRepository candidateProfileRepository;
    private final AdminChangeLogService changeLogService;

    public Page<DataReportAdminResponse> getReports(String status, Pageable pageable) {
        return dataReportRepository.findWithStatusFilterDto(status, pageable);
    }

    @Transactional(readOnly = true)
    public List<DataReportAdminResponse> getReportsByUser(UUID userId) {
        CandidateProfile profile = candidateProfileRepository.findById(userId).orElse(null);
        return dataReportRepository.findByUserIdWithEvidence(userId).stream()
                .map(r -> toAdminResponse(r, profile))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DataReportAdminResponse> getMyReports(UUID userId) {
        CandidateProfile profile = candidateProfileRepository.findById(userId).orElse(null);
        return dataReportRepository.findByUserIdWithEvidence(userId).stream()
                .map(r -> toAdminResponse(r, profile))
                .toList();
    }

    public List<DataReport> getReportsByEvidence(UUID evidenceId) {
        return dataReportRepository.findByEvidenceId(evidenceId);
    }

    @Transactional
    public DataReportAdminResponse createReport(UUID userId, UUID evidenceId, String content) {
        // Validate evidence exists
        SkillEvidence evidence = skillEvidenceRepository.findById(evidenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng"));

        // Check if user owns this evidence
        if (!evidence.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền báo cáo bằng chứng này");
        }

        // Check for existing open report
        var existing = dataReportRepository.findByEvidenceIdAndUserIdAndStatus(evidenceId, userId, "OPEN");
        if (existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đã có báo cáo đang mở cho bằng chứng này");
        }

        if (content == null || content.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung báo cáo là bắt buộc");
        }
        if (content.trim().length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung báo cáo không được vượt quá 2000 ký tự");
        }

        DataReport report = DataReport.builder()
                .userId(userId)
                .evidence(evidence)
                .content(content.trim())
                .status("OPEN")
                .createdAt(OffsetDateTime.now())
                .build();

        DataReport saved = dataReportRepository.save(report);
        CandidateProfile profile = candidateProfileRepository.findById(userId).orElse(null);
        return toAdminResponse(saved, profile);
    }

    @Transactional
    public DataReportAdminResponse updateReportStatus(UUID reportId, String status, String resolution, UUID adminId) {
        DataReport report = dataReportRepository.findByIdWithEvidence(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy báo cáo"));

        String oldStatus = report.getStatus();

        if (!List.of("OPEN", "RESOLVED", "REJECTED").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái không hợp lệ");
        }

        if (status.equals("RESOLVED") && (resolution == null || resolution.trim().isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do giải quyết là bắt buộc khi trạng thái là RESOLVED");
        }
        if (resolution != null && resolution.trim().length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do giải quyết không được vượt quá 2000 ký tự");
        }

        report.setStatus(status);
        if (resolution != null) {
            report.setResolution(resolution.trim());
        }
        if (status.equals("RESOLVED") || status.equals("REJECTED")) {
            report.setResolvedBy(adminId);
            report.setResolvedAt(OffsetDateTime.now());
        }

        DataReport saved = dataReportRepository.save(report);

        changeLogService.logChangeWithReason("EVIDENCE", report.getEvidence().getId(), "data_report",
                oldStatus, status,
                String.format("Report %s: %s", reportId, resolution != null ? resolution : ""), adminId);

        CandidateProfile profile = candidateProfileRepository.findById(saved.getUserId()).orElse(null);
        return toAdminResponse(saved, profile);
    }

    private DataReportAdminResponse toAdminResponse(DataReport r, CandidateProfile profile) {
        return new DataReportAdminResponse(
                r.getId(),
                r.getUserId(),
                profile != null ? profile.getFullName() : null,
                profile != null ? profile.getEmail() : null,
                r.getEvidence() != null ? r.getEvidence().getId() : null,
                r.getEvidence() != null ? r.getEvidence().getTitle() : null,
                r.getEvidence() != null ? r.getEvidence().getSource() : null,
                r.getEvidence() != null && r.getEvidence().getSkill() != null ? r.getEvidence().getSkill().getCode() : null,
                r.getEvidence() != null && r.getEvidence().getSkill() != null ? r.getEvidence().getSkill().getName() : null,
                r.getEvidence() != null && r.getEvidence().getSkill() != null ? r.getEvidence().getSkill().getGroup() : null,
                r.getContent(),
                r.getStatus(),
                r.getResolution(),
                r.getResolvedBy(),
                r.getResolvedAt(),
                r.getCreatedAt()
        );
    }
}