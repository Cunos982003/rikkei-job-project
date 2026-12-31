package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.BoardDto.ApplicationBoardProjection;
import com.example.recruitment_service.entity.EmploymentRecord;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class HrJobApplicantsService {

    public record ApplicantSummaryCounts(
            long all,
            long working,
            long completed,
            long passed,
            long inProgress,
            long failed
    ) {}

    public record HrJobApplicantItem(
            UUID applicationId,
            UUID jobId,
            UUID candidateId,
            String candidateName,
            String candidateEmail,
            RecruitmentStatus recruitmentStatus,
            String workPhase,
            String source,
            String batchId,
            String placementStatus,
            LocalDate onboardStartDate,
            Instant confirmedAt,
            Instant nextInterviewAt,
            LocalDateTime appliedAt,
            LocalDateTime updatedAt
    ) {}

    public record HrJobApplicantsPageResponse(
            List<HrJobApplicantItem> items,
            int page,
            int size,
            long totalItems,
            int totalPages,
            ApplicantSummaryCounts counts
    ) {}

    private final RecruitmentRepository recruitmentRepository;
    private final EmploymentRecordRepository employmentRecordRepository;
    private final InternshipPlacementRepository placementRepository;
    private final JobServiceClient jobServiceClient;
    private final UserClient userClient;

    public HrJobApplicantsService(
            RecruitmentRepository recruitmentRepository,
            EmploymentRecordRepository employmentRecordRepository,
            InternshipPlacementRepository placementRepository,
            JobServiceClient jobServiceClient,
            UserClient userClient) {
        this.recruitmentRepository = recruitmentRepository;
        this.employmentRecordRepository = employmentRecordRepository;
        this.placementRepository = placementRepository;
        this.jobServiceClient = jobServiceClient;
        this.userClient = userClient;
    }

    public HrJobApplicantsPageResponse listJobApplicants(
            UUID jobId,
            String keyword,
            String workPhaseFilter,
            RecruitmentStatus statusFilter,
            int page,
            int size,
            UserPrincipal actor,
            String authorization,
            String userIdHeader,
            String userRoleHeader) {
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập");
        }
        if ("HR".equals(actor.role())) {
            if (actor.companyId() == null) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn với doanh nghiệp");
            }
            var job = jobServiceClient.getJob(jobId, userIdHeader, userRoleHeader, authorization);
            if (job == null || !actor.companyId().equals(job.companyId())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy tin tuyển dụng");
            }
            JobServiceClient.verifyHrCanAccessJob(job, actor);
        } else if (!"STAFF".equals(actor.role()) && !"ADMIN".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem danh sách ứng viên của tin tuyển dụng này");
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));

        List<Recruitment> recruitments = statusFilter != null
                ? recruitmentRepository.findByJobIdAndStatusOrderByCreatedAtDesc(jobId, statusFilter)
                : recruitmentRepository.findByJobIdOrderByCreatedAtDesc(jobId);
        if (recruitments.isEmpty()) {
            return new HrJobApplicantsPageResponse(
                    List.of(),
                    safePage,
                    safeSize,
                    0,
                    0,
                    new ApplicantSummaryCounts(0, 0, 0, 0, 0, 0));
        }

        List<UUID> candidateIds = recruitments.stream()
                .map(Recruitment::getUser_id)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, String> userNames = candidateIds.isEmpty() ? Map.of() : userClient.getUserNamesByIds(candidateIds);

        Map<UUID, EmploymentRecord> employmentByAppId = new HashMap<>();
        for (EmploymentRecord er : employmentRecordRepository.findByJobId(jobId)) {
            if (er.getApplicationId() != null) {
                employmentByAppId.put(er.getApplicationId(), er);
            }
        }

        Map<UUID, InternshipPlacement> placementByAppId = new HashMap<>();
        Map<UUID, InternshipPlacement> placementByUserId = new HashMap<>();
        for (InternshipPlacement p : placementRepository.findByJobIdOrderByPlacedAtDesc(jobId)) {
            if (p.getApplicationId() != null) {
                placementByAppId.merge(p.getApplicationId(), p, HrJobApplicantsService::preferPlacement);
            }
            if (p.getUserId() != null) {
                placementByUserId.merge(p.getUserId(), p, HrJobApplicantsService::preferPlacement);
            }
        }

        Map<UUID, Instant> nextInterviewByAppId = new HashMap<>();
        for (ApplicationBoardProjection proj : recruitmentRepository.findBoardDataByJobId(jobId)) {
            if (proj.getId() != null && proj.getNextInterviewAt() != null) {
                nextInterviewByAppId.put(proj.getId(), proj.getNextInterviewAt());
            }
        }

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        String normalizedPhase = StringUtils.hasText(workPhaseFilter)
                ? workPhaseFilter.trim().toUpperCase(Locale.ROOT)
                : "ALL";

        List<HrJobApplicantItem> matchedKeywordAndStatus = new ArrayList<>();
        long workingCount = 0;
        long completedCount = 0;
        long passedCount = 0;
        long inProgressCount = 0;
        long failedCount = 0;

        for (Recruitment r : recruitments) {
            if (statusFilter != null && r.getStatus() != statusFilter) {
                continue;
            }
            UUID candId = r.getUser_id();
            String candEmail = r.getCandidate_email();
            String candName = candId != null ? userNames.get(candId) : null;
            if (!StringUtils.hasText(candName) || "Không có tên".equalsIgnoreCase(candName.trim())) {
                candName = StringUtils.hasText(candEmail) ? candEmail : "Ứng viên";
            }

            if (normalizedKeyword != null) {
                boolean nameMatches = candName.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
                boolean emailMatches = candEmail != null && candEmail.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
                if (!nameMatches && !emailMatches) {
                    continue;
                }
            }

            EmploymentRecord er = employmentByAppId.get(r.getId());
            InternshipPlacement placement = placementByAppId.get(r.getId());
            if (placement == null && candId != null) {
                placement = placementByUserId.get(candId);
            }

            String workPhase = resolveWorkPhase(r.getStatus(), er, placement);
            switch (workPhase) {
                case "WORKING" -> workingCount++;
                case "COMPLETED" -> completedCount++;
                case "PASSED" -> passedCount++;
                case "IN_PROGRESS" -> inProgressCount++;
                default -> failedCount++;
            }

            matchedKeywordAndStatus.add(new HrJobApplicantItem(
                    r.getId(),
                    r.getJob_id(),
                    candId,
                    candName,
                    candEmail,
                    r.getStatus(),
                    workPhase,
                    r.getSource(),
                    StringUtils.hasText(r.getIocBatchId())
                            ? r.getIocBatchId()
                            : (placement != null ? placement.getBatchId() : null),
                    placement != null ? placement.getStatus().name() : null,
                    er != null ? er.getStartDate() : null,
                    er != null ? er.getConfirmedAt() : null,
                    nextInterviewByAppId.get(r.getId()),
                    r.getCreated_at(),
                    r.getUpdated_at()));
        }

        ApplicantSummaryCounts counts = new ApplicantSummaryCounts(
                matchedKeywordAndStatus.size(),
                workingCount,
                completedCount,
                passedCount,
                inProgressCount,
                failedCount);

        List<HrJobApplicantItem> filtered = "ALL".equals(normalizedPhase)
                ? matchedKeywordAndStatus
                : matchedKeywordAndStatus.stream()
                        .filter(item -> normalizedPhase.equals(item.workPhase()))
                        .toList();

        long totalItems = filtered.size();
        int totalPages = totalItems == 0 ? 0 : (int) Math.ceil((double) totalItems / safeSize);
        int fromIndex = Math.min(safePage * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        List<HrJobApplicantItem> pageItems = filtered.subList(fromIndex, toIndex);

        return new HrJobApplicantsPageResponse(pageItems, safePage, safeSize, totalItems, totalPages, counts);
    }

    private static InternshipPlacement preferPlacement(InternshipPlacement a, InternshipPlacement b) {
        if (a.getStatus() == InternshipPlacement.Status.PLACED) return a;
        if (b.getStatus() == InternshipPlacement.Status.PLACED) return b;
        if (a.getStatus() == InternshipPlacement.Status.COMPLETED) return a;
        if (b.getStatus() == InternshipPlacement.Status.COMPLETED) return b;
        return a;
    }

    private static String resolveWorkPhase(
            RecruitmentStatus status,
            EmploymentRecord er,
            InternshipPlacement placement) {
        if (placement != null && placement.getStatus() == InternshipPlacement.Status.COMPLETED) {
            return "COMPLETED";
        }
        boolean onboardConfirmed = er != null && er.getConfirmedAt() != null;
        boolean activePlacement = placement != null && placement.getStatus() == InternshipPlacement.Status.PLACED;
        if (onboardConfirmed || activePlacement) {
            return "WORKING";
        }
        if (status == RecruitmentStatus.REJECTED || status == RecruitmentStatus.WITHDRAWN) {
            return "FAILED";
        }
        if (status == RecruitmentStatus.HIRED || status == RecruitmentStatus.OFFER) {
            return "PASSED";
        }
        return "IN_PROGRESS";
    }
}
