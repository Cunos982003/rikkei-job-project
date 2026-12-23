package com.example.recruitment_service.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitment_service.dto.BoardDto;
import com.example.recruitment_service.dto.BoardDto.ApplicationBoardProjection;
import com.example.recruitment_service.dto.BoardDto.BoardCardDto;
import com.example.recruitment_service.dto.BoardDto.BoardColumnDto;
import com.example.recruitment_service.dto.BoardDto.BoardResponseDto;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.security.UserPrincipal;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@Service
public class BoardService {

    private final RecruitmentRepository recruitmentRepository;
    private final JobServiceClient jobServiceClient;
    private final UserClient userClient;

    public BoardService(RecruitmentRepository recruitmentRepository, JobServiceClient jobServiceClient, UserClient userClient) {
        this.recruitmentRepository = recruitmentRepository;
        this.jobServiceClient = jobServiceClient;
        this.userClient = userClient;
    }

    @Transactional(readOnly = true)
    public BoardResponseDto getBoard(UUID jobId, UserPrincipal actor, String authorization, String userId, String userRole) {
        // Check authorization and reuse fetched job metadata (REC-08)
        JobServiceClient.JobDetails cachedJob = null;
        if ("HR".equals(actor.role())) {
            if (actor.companyId() == null) {
                throw new ApiException(HttpStatus.FORBIDDEN, "HR must have a company to view board");
            }
            cachedJob = jobServiceClient.getJob(jobId, userId, userRole, authorization);
            if (!actor.companyId().equals(cachedJob.companyId())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Job not found");
            }
            JobServiceClient.verifyHrCanAccessJob(cachedJob, actor);
        } else if (!"STAFF".equals(actor.role()) && !"ADMIN".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR, STAFF or ADMIN can view the board");
        }

        // Fetch board data
        List<ApplicationBoardProjection> projections = recruitmentRepository.findBoardDataByJobId(jobId);

        // Collect all candidate IDs for batch fetching user names
        List<UUID> candidateIds = projections.stream()
                .map(ApplicationBoardProjection::getCandidateId)
                .filter(id -> id != null)
                .distinct()
                .toList();

        // Batch fetch user names from auth-service
        Map<UUID, String> userNames = userClient.getUserNamesByIds(candidateIds);

        // Group by status (convert Integer to RecruitmentStatus), handling invalid/null values gracefully
        Map<RecruitmentStatus, List<ApplicationBoardProjection>> grouped = projections.stream()
                .collect(Collectors.groupingBy(p -> {
                    Integer statusValue = p.getStatus();
                    if (statusValue != null && statusValue >= 0 && statusValue < RecruitmentStatus.values().length) {
                        return RecruitmentStatus.values()[statusValue];
                    }
                    // Fallback for null or invalid status values - treat as SUBMITTED
                    return RecruitmentStatus.SUBMITTED;
                }));

        // Define column order (including WITHDRAWN)
        RecruitmentStatus[] columnOrder = {
                RecruitmentStatus.SUBMITTED,
                RecruitmentStatus.SCREENING,
                RecruitmentStatus.INTERVIEW,
                RecruitmentStatus.OFFER,
                RecruitmentStatus.HIRED,
                RecruitmentStatus.REJECTED,
                RecruitmentStatus.WITHDRAWN
        };

        // Build columns
        List<BoardColumnDto> columns = new ArrayList<>();
        for (RecruitmentStatus status : columnOrder) {
            List<ApplicationBoardProjection> items = grouped.getOrDefault(status, List.of());
            List<BoardCardDto> cards = items.stream()
                    .map(p -> toCardDto(p, userNames))
                    .sorted(Comparator.comparing(BoardCardDto::appliedAt).reversed())
                    .toList();
            columns.add(new BoardColumnDto(status, items.size(), cards));
        }

        // Reuse job metadata if already fetched, otherwise load once
        String jobTitle = "";
        try {
            JobServiceClient.JobDetails job = cachedJob != null
                    ? cachedJob
                    : jobServiceClient.getJob(jobId, userId, userRole, authorization);
            if (job != null) {
                jobTitle = job.title() != null ? job.title() : (job.companyName() != null ? job.companyName() : "Unknown");
            }
        } catch (Exception e) {
            // Job service might be unavailable, continue with empty title
        }

        return new BoardResponseDto(columns, jobId, jobTitle);
    }

    private BoardCardDto toCardDto(ApplicationBoardProjection p, Map<UUID, String> userNames) {
        UUID candidateId = p.getCandidateId();
        String candidateName = candidateId != null ? userNames.getOrDefault(candidateId, "Không có tên") : "Không có tên";

        return new BoardCardDto(
                p.getId(),
                candidateName,
                p.getCandidateEmail(),
                p.getMatchScore(),
                p.getAppliedAt(),
                p.getNextInterviewAt(),
                p.getCandidateId(),
                p.getCvId()
        );
    }
}