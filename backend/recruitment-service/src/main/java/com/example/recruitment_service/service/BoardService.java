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
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.security.UserPrincipal;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@Service
public class BoardService {

    private final RecruitmentRepository recruitmentRepository;
    private final JobServiceClient jobServiceClient;

    public BoardService(RecruitmentRepository recruitmentRepository, JobServiceClient jobServiceClient) {
        this.recruitmentRepository = recruitmentRepository;
        this.jobServiceClient = jobServiceClient;
    }

    @Transactional(readOnly = true)
    public BoardResponseDto getBoard(UUID jobId, UserPrincipal actor, String authorization, String userId, String userRole) {
        // Check authorization
        if ("HR".equals(actor.role())) {
            if (actor.companyId() == null) {
                throw new ApiException(HttpStatus.FORBIDDEN, "HR must have a company to view board");
            }
            // Verify HR owns the job's company
            var job = jobServiceClient.getJob(jobId, userId, userRole, authorization);
            if (!actor.companyId().equals(job.companyId())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Job not found");
            }
        } else if (!"STAFF".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR or STAFF can view the board");
        }

        // Fetch board data
        List<ApplicationBoardProjection> projections = recruitmentRepository.findBoardDataByJobId(jobId);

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
                    .map(this::toCardDto)
                    .sorted(Comparator.comparing(BoardCardDto::appliedAt).reversed())
                    .toList();
            columns.add(new BoardColumnDto(status, items.size(), cards));
        }

        // Get job title from job service
        String jobTitle = "";
        try {
            var job = jobServiceClient.getJob(jobId, userId, userRole, authorization);
            jobTitle = job.companyName() != null ? job.companyName() : "Unknown";
        } catch (Exception e) {
            // Job service might be unavailable, continue with empty title
        }

        return new BoardResponseDto(columns, jobId, jobTitle);
    }

    private BoardCardDto toCardDto(ApplicationBoardProjection p) {
        return new BoardCardDto(
                p.getId(),
                p.getCandidateName(),
                p.getMatchScore(),
                p.getAppliedAt(),
                p.getNextInterviewAt(),
                p.getCandidateId(),
                p.getCvId()
        );
    }
}