package com.example.recruitment_service.controller;

import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/recruitment/internal")
public class InternalMentorRoundController {

    private final InterviewRoundRepository interviewRoundRepository;
    private final String internalServiceToken;

    public InternalMentorRoundController(
            InterviewRoundRepository interviewRoundRepository,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.interviewRoundRepository = interviewRoundRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record MentorInterviewRoundDto(
            UUID interviewRoundId,
            Integer roundNo,
            String roundName,
            String interviewerEmail,
            LocalDateTime scheduledAt,
            Instant slotsResponseDeadline,
            UUID recruitmentId,
            UUID jobId,
            UUID candidateUserId,
            String candidateEmail
    ) {}

    @Operation(summary = "Lấy Mentor phỏng vấn vòng phỏng vấn (nội bộ)")
    @GetMapping("/mentor-rounds")
    public ResponseEntity<List<MentorInterviewRoundDto>> getMentorInterviewRounds(
            @RequestParam String email,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String providedToken) {
        if (!StringUtils.hasText(internalServiceToken)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Internal service token is not configured");
        }
        byte[] expected = internalServiceToken.getBytes(StandardCharsets.UTF_8);
        byte[] actual = (providedToken == null ? "" : providedToken.trim()).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }
        if (!StringUtils.hasText(email)) {
            return ResponseEntity.ok(List.of());
        }

        List<InterviewRound> rounds = interviewRoundRepository.findByInterviewerEmail(email.trim());
        List<MentorInterviewRoundDto> result = rounds.stream()
                .map(r -> {
                    Recruitment rec = r.getRecruitment();
                    return new MentorInterviewRoundDto(
                            r.getId(),
                            r.getRoundNo(),
                            r.getName(),
                            r.getInterviewerEmail(),
                            r.getScheduledAt(),
                            r.getSlotsResponseDeadline(),
                            rec != null ? rec.getId() : null,
                            rec != null ? rec.getJobId() : null,
                            rec != null ? rec.getUserId() : null,
                            rec != null ? rec.getCandidateEmail() : null
                    );
                })
                .toList();
        return ResponseEntity.ok(result);
    }
}
