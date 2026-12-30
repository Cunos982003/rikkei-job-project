package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.JobSkillResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/jobs/internal")
public class InternalMentorJobController {

    public record MentorEnrolledCandidateRow(
            UUID userId,
            String candidateEmail,
            String candidateName,
            UUID jobId,
            String jobTitle,
            String companyName,
            String iocBatchId,
            String iocBatchName
    ) {}

    public record CandidateJobSummaryRow(
            UUID jobId,
            String title,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            String status,
            UUID assignedMentorId,
            String assignedMentorEmail,
            String assignedMentorName,
            String iocBatchId,
            String iocBatchName,
            int skillCount,
            List<JobSkillResponse> skills
    ) {}

    public record JobSkillsDetailRow(
            UUID jobId,
            String title,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            String status,
            UUID assignedMentorId,
            String assignedMentorEmail,
            String assignedMentorName,
            String iocBatchId,
            String iocBatchName,
            List<UUID> enrolledCandidateIds,
            List<JobSkillResponse> skills
    ) {}

    private static final List<String> EVALUABLE_ENROLL_STATUSES = List.of(
            JobEnrolledCandidate.STATUS_ACTIVE,
            "CLOSED",
            "COMPLETED"
    );

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final JobEnrolledCandidateRepository enrolledRepository;
    private final CompanyRepository companyRepository;
    private final String internalServiceToken;

    public InternalMentorJobController(
            JobRepository jobRepository,
            JobSkillRepository jobSkillRepository,
            JobEnrolledCandidateRepository enrolledRepository,
            CompanyRepository companyRepository,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:${internal.service.token:}}}") String internalServiceToken) {
        this.jobRepository = jobRepository;
        this.jobSkillRepository = jobSkillRepository;
        this.enrolledRepository = enrolledRepository;
        this.companyRepository = companyRepository;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Operation(summary = "Lấy Mentor đã ghi danh ứng viên (nội bộ)")
    @GetMapping("/mentor/{mentorId}/enrolled-candidates")
    public ResponseEntity<ApiResponse<List<MentorEnrolledCandidateRow>>> getMentorEnrolledCandidates(
            @PathVariable UUID mentorId,
            @RequestParam(required = false) String mentorEmail,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        List<Job> mentorJobs = findJobsAssignedToMentor(mentorId, mentorEmail);
        if (mentorJobs.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }
        Map<UUID, Job> jobMap = mentorJobs.stream().collect(Collectors.toMap(Job::getId, j -> j));
        Map<UUID, String> companyNames = loadCompanyNames(mentorJobs);
        List<JobEnrolledCandidate> enrolled = enrolledRepository.findByJobIdInAndStatusIn(
                jobMap.keySet(), EVALUABLE_ENROLL_STATUSES);

        List<MentorEnrolledCandidateRow> rows = enrolled.stream()
                .map(e -> {
                    Job j = jobMap.get(e.getJobId());
                    return new MentorEnrolledCandidateRow(
                            e.getUserId(),
                            e.getCandidateEmail(),
                            e.getCandidateName(),
                            e.getJobId(),
                            j != null ? j.getTitle() : "",
                            j != null ? companyNames.getOrDefault(j.getCompanyId(), "Doanh nghiệp") : "Doanh nghiệp",
                            StringUtils.hasText(e.getBatchId()) ? e.getBatchId() : (j != null ? j.getIocBatchId() : null),
                            j != null ? j.getIocBatchName() : null
                    );
                })
                .toList();
        return ResponseEntity.ok(ApiResponse.success("OK", rows));
    }

    @Operation(summary = "Lấy ứng viên jds (nội bộ)")
    @GetMapping("/candidates/{userId}/jds")
    public ResponseEntity<ApiResponse<List<CandidateJobSummaryRow>>> getCandidateJds(
            @PathVariable UUID userId,
            @RequestParam(required = false) List<UUID> extraJobIds,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        Set<UUID> jobIds = new LinkedHashSet<>();
        for (JobEnrolledCandidate enrolled : enrolledRepository.findByUserIdAndStatusIn(userId, EVALUABLE_ENROLL_STATUSES)) {
            if (enrolled.getJobId() != null) {
                jobIds.add(enrolled.getJobId());
            }
        }
        if (extraJobIds != null) {
            extraJobIds.stream().filter(Objects::nonNull).forEach(jobIds::add);
        }
        if (jobIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }

        List<Job> jobs = jobRepository.findByIdIn(new ArrayList<>(jobIds));
        Map<UUID, String> companyNames = loadCompanyNames(jobs);
        Map<UUID, List<JobSkill>> skillsByJobId = jobSkillRepository.findByJobIdIn(new ArrayList<>(jobIds)).stream()
                .collect(Collectors.groupingBy(JobSkill::getJobId));
        List<CandidateJobSummaryRow> result = jobs.stream()
                .sorted(Comparator.comparing(Job::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(j -> {
                    List<JobSkillResponse> skills = toSkillResponses(skillsByJobId.getOrDefault(j.getId(), List.of()));
                    return new CandidateJobSummaryRow(
                            j.getId(),
                            j.getTitle(),
                            j.getPosition(),
                            j.getCompanyId(),
                            companyNames.getOrDefault(j.getCompanyId(), "Doanh nghiệp"),
                            j.getVisibility() != null ? j.getVisibility().name() : JobVisibility.PUBLIC.name(),
                            j.getStatus() != null ? j.getStatus().name() : JobStatus.DRAFT.name(),
                            j.getAssignedMentorId(),
                            j.getAssignedMentorEmail(),
                            j.getAssignedMentorName(),
                            StringUtils.hasText(j.getIocBatchId()) ? j.getIocBatchId() : j.getPreferredBatch(),
                            j.getIocBatchName(),
                            skills.size(),
                            skills
                    );
                })
                .toList();
        return ResponseEntity.ok(ApiResponse.success("OK", result));
    }

    @Operation(summary = "Lấy tin tuyển dụng (JD) kỹ năng chi tiết (nội bộ)")
    @GetMapping("/{jobId}/skills-detail")
    public ResponseEntity<ApiResponse<JobSkillsDetailRow>> getJobSkillsDetail(
            @PathVariable UUID jobId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy tin tuyển dụng", (JobSkillsDetailRow) null));
        }
        String companyName = companyRepository.findById(job.getCompanyId())
                .map(Company::getName)
                .orElse("Doanh nghiệp");
        List<JobSkillResponse> skills = toSkillResponses(jobSkillRepository.findByJobId(job.getId()));
        List<UUID> enrolledIds = enrolledRepository
                .findByJobIdAndStatusInOrderByEnrolledAtAsc(job.getId(), EVALUABLE_ENROLL_STATUSES)
                .stream()
                .map(JobEnrolledCandidate::getUserId)
                .toList();

        JobSkillsDetailRow row = new JobSkillsDetailRow(
                job.getId(),
                job.getTitle(),
                job.getPosition(),
                job.getCompanyId(),
                companyName,
                job.getVisibility() != null ? job.getVisibility().name() : JobVisibility.PUBLIC.name(),
                job.getStatus() != null ? job.getStatus().name() : JobStatus.DRAFT.name(),
                job.getAssignedMentorId(),
                job.getAssignedMentorEmail(),
                job.getAssignedMentorName(),
                StringUtils.hasText(job.getIocBatchId()) ? job.getIocBatchId() : job.getPreferredBatch(),
                job.getIocBatchName(),
                enrolledIds,
                skills
        );
        return ResponseEntity.ok(ApiResponse.success("OK", row));
    }

    private List<Job> findJobsAssignedToMentor(UUID mentorId, String mentorEmail) {
        Map<UUID, Job> byId = new LinkedHashMap<>();
        if (mentorId != null) {
            for (Job j : jobRepository.findByAssignedMentorIdOrderByCreatedAtDesc(mentorId)) {
                if (isEvaluableJobStatus(j.getStatus())) {
                    byId.put(j.getId(), j);
                }
            }
        }
        if (StringUtils.hasText(mentorEmail)) {
            for (Job j : jobRepository.findByAssignedMentorEmailIgnoreCaseOrderByCreatedAtDesc(mentorEmail.trim())) {
                if (isEvaluableJobStatus(j.getStatus())) {
                    byId.putIfAbsent(j.getId(), j);
                }
            }
        }
        return new ArrayList<>(byId.values());
    }

    private static boolean isEvaluableJobStatus(JobStatus status) {
        return status == JobStatus.APPROVED || status == JobStatus.CLOSED || status == JobStatus.EXPIRED;
    }

    private Map<UUID, String> loadCompanyNames(Collection<Job> jobs) {
        Set<UUID> companyIds = jobs.stream().map(Job::getCompanyId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (companyIds.isEmpty()) return Map.of();
        return companyRepository.findAllById(companyIds).stream()
                .collect(Collectors.toMap(Company::getId, Company::getName, (a, b) -> a));
    }

    private List<JobSkillResponse> toSkillResponses(List<JobSkill> list) {
        return list.stream()
                .map(s -> new JobSkillResponse(s.getSkillId(), s.getSkillCode(), s.getSkillName(), s.isRequired(), s.getMinScore()))
                .toList();
    }

    private boolean isAuthorized(String requestToken) {
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    private <T> ResponseEntity<ApiResponse<T>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", (T) null));
    }
}
