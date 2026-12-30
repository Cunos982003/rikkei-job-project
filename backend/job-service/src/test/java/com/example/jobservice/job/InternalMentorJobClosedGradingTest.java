package com.example.jobservice.job;

import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.job.controller.InternalMentorJobController;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalMentorJobClosedGradingTest {

    private static final String TOKEN = "test-internal-token";

    @Mock private JobRepository jobRepository;
    @Mock private JobSkillRepository jobSkillRepository;
    @Mock private JobEnrolledCandidateRepository enrolledRepository;
    @Mock private CompanyRepository companyRepository;

    @Test
    void mentorCanStillEvaluateClosedAndExpiredPrivateJdsWithClosedOrCompletedEnrollments() {
        InternalMentorJobController controller = new InternalMentorJobController(
                jobRepository, jobSkillRepository, enrolledRepository, companyRepository, TOKEN);

        UUID mentorId = UUID.randomUUID();
        UUID closedJobId = UUID.randomUUID();
        UUID expiredJobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID candClosedId = UUID.randomUUID();
        UUID candCompletedId = UUID.randomUUID();

        Job closedJob = new Job();
        closedJob.setId(closedJobId);
        closedJob.setCompanyId(companyId);
        closedJob.setTitle("Java Intern Đợt 1");
        closedJob.setStatus(JobStatus.CLOSED);
        closedJob.setVisibility(JobVisibility.PRIVATE);
        closedJob.setAssignedMentorId(mentorId);
        closedJob.setIocBatchId("IOC-Q3");

        Job expiredJob = new Job();
        expiredJob.setId(expiredJobId);
        expiredJob.setCompanyId(companyId);
        expiredJob.setTitle("React Intern Đợt 2");
        expiredJob.setStatus(JobStatus.EXPIRED);
        expiredJob.setVisibility(JobVisibility.PRIVATE);
        expiredJob.setAssignedMentorId(mentorId);
        expiredJob.setIocBatchId("IOC-Q4");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        JobEnrolledCandidate rowClosed = new JobEnrolledCandidate();
        rowClosed.setJobId(closedJobId);
        rowClosed.setUserId(candClosedId);
        rowClosed.setCandidateName("Nguyen Van A");
        rowClosed.setBatchId("IOC-Q3");
        rowClosed.setStatus("CLOSED");

        JobEnrolledCandidate rowCompleted = new JobEnrolledCandidate();
        rowCompleted.setJobId(expiredJobId);
        rowCompleted.setUserId(candCompletedId);
        rowCompleted.setCandidateName("Tran Thi B");
        rowCompleted.setBatchId("IOC-Q4");
        rowCompleted.setStatus("COMPLETED");

        when(jobRepository.findByAssignedMentorIdOrderByCreatedAtDesc(mentorId))
                .thenReturn(List.of(closedJob, expiredJob));
        when(companyRepository.findAllById(java.util.Set.of(companyId))).thenReturn(List.of(company));
        List<String> expectedStatuses = List.of(JobEnrolledCandidate.STATUS_ACTIVE, "CLOSED", "COMPLETED");
        when(enrolledRepository.findByJobIdInAndStatusIn(
                org.mockito.ArgumentMatchers.argThat(s -> s.containsAll(List.of(closedJobId, expiredJobId))),
                org.mockito.ArgumentMatchers.eq(expectedStatuses)))
                .thenReturn(List.of(rowClosed, rowCompleted));

        var mentorRes = controller.getMentorEnrolledCandidates(mentorId, null, TOKEN);
        assertThat(mentorRes.getBody()).isNotNull();
        assertThat(mentorRes.getBody().data()).hasSize(2);

        when(jobRepository.findById(closedJobId)).thenReturn(Optional.of(closedJob));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(jobSkillRepository.findByJobId(closedJobId)).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndStatusInOrderByEnrolledAtAsc(closedJobId, expectedStatuses))
                .thenReturn(List.of(rowClosed));

        var detailRes = controller.getJobSkillsDetail(closedJobId, TOKEN);
        assertThat(detailRes.getBody()).isNotNull();
        assertThat(detailRes.getBody().data().enrolledCandidateIds()).containsExactly(candClosedId);
    }
}
