package com.example.jobservice.job.metrics;

import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.job.JobQueryController;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.search.JobSearchService;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.controller.MatchController;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreId;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.service.MatchService;
import com.example.jobservice.security.UserPrincipal;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JobLatencyMetricsTest {

        @Test
        void recordsThreeResultTypesAndPublishesPercentiles() {
                SimpleMeterRegistry registry = new SimpleMeterRegistry();
                JobLatencyMetrics metrics = new JobLatencyMetrics(registry);

                for (String result : List.of("success", "client_error", "error")) {
                        Timer.Sample sample = metrics.start();
                        metrics.stop(sample, JobLatencyMetrics.API_SEARCH, result, "sort", "newest", "has_filter",
                                        "false");
                }

                for (String result : List.of("success", "client_error", "error")) {
                        Timer timer = registry.get(JobLatencyMetrics.API_SEARCH)
                                        .tag("result", result)
                                        .tag("sort", "newest")
                                        .tag("has_filter", "false")
                                        .timer();
                        assertThat(timer.count()).isEqualTo(1L);
                        assertThat(timer.takeSnapshot().percentileValues()).hasSize(3);
                }
        }

        @Test
        void searchControllerNeverLeaksQueryParamsIntoMetricTags() {
                SimpleMeterRegistry registry = new SimpleMeterRegistry();
                JobLatencyMetrics metrics = new JobLatencyMetrics(registry);
                JobSearchService searchService = mock(JobSearchService.class);
                when(searchService.searchJobs(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                                any(), anyInt(), anyInt(), any()))
                                .thenReturn(PageResult.of(List.of(), 0, 10, 0));

                JobQueryController controller = new JobQueryController(searchService);
                controller.setJobLatencyMetrics(metrics);

                controller.listJobs(
                                "secret-keyword-123", null, null, null, null, null,
                                "Hà Nội", null, "abc", null,
                                "weird-sort", 0, 10, null);

                Set<String> allowedResults = Set.of("success", "client_error", "error");
                Set<String> allowedSorts = Set.of("newest", "match");
                Set<String> allowedFilters = Set.of("true", "false");

                for (Meter meter : registry.getMeters()) {
                        for (Tag tag : meter.getId().getTags()) {
                                assertThat(tag.getKey()).doesNotContain("secret-keyword-123", "Hà Nội", "abc");
                                assertThat(tag.getValue()).doesNotContain("secret-keyword-123", "Hà Nội", "abc");
                        }
                        if (JobLatencyMetrics.API_SEARCH.equals(meter.getId().getName())) {
                                assertThat(meter.getId().getTag("result")).isIn(allowedResults);
                                assertThat(meter.getId().getTag("sort")).isIn(allowedSorts);
                                assertThat(meter.getId().getTag("has_filter")).isIn(allowedFilters);
                        }
                }
        }

        @Test
        void listJobsRecordsBothSuccessAndExceptionCounts() {
                SimpleMeterRegistry registry = new SimpleMeterRegistry();
                JobLatencyMetrics metrics = new JobLatencyMetrics(registry);
                JobSearchService searchService = mock(JobSearchService.class);

                JobQueryController controller = new JobQueryController(searchService);
                controller.setJobLatencyMetrics(metrics);

                when(searchService.searchJobs(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                                any(), anyInt(), anyInt(), any()))
                                .thenReturn(PageResult.of(List.of(), 0, 10, 0))
                                .thenThrow(new ResourceNotFoundException("Không tìm thấy"));

                controller.listJobs(null, null, null, null, null, null, null, null, null, null, "match", 0, 10, null);
                assertThatThrownBy(() -> controller.listJobs(null, null, null, null, null, null, null, null, null, null,
                                "match", 0, 10, null))
                                .isInstanceOf(ResourceNotFoundException.class);

                assertThat(registry.get(JobLatencyMetrics.API_SEARCH)
                                .tag("result", "success")
                                .tag("sort", "match")
                                .tag("has_filter", "false")
                                .timer().count()).isEqualTo(1L);

                assertThat(registry.get(JobLatencyMetrics.API_SEARCH)
                                .tag("result", "client_error")
                                .tag("sort", "match")
                                .tag("has_filter", "false")
                                .timer().count()).isEqualTo(1L);
        }

        @Test
        void matchMeRecordsComputedThenCacheSource() {
                SimpleMeterRegistry registry = new SimpleMeterRegistry();
                JobLatencyMetrics metrics = new JobLatencyMetrics(registry);

                UUID jobId = UUID.randomUUID();
                UUID userId = UUID.randomUUID();
                Job job = new Job();
                job.setId(jobId);
                job.setCompanyId(UUID.randomUUID());
                job.setStatus(JobStatus.APPROVED);

                JobRepository jobRepository = mock(JobRepository.class);
                when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));

                JobSkillRepository jobSkillRepository = mock(JobSkillRepository.class);
                when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());

                CandidateSkillClient skillClient = mock(CandidateSkillClient.class);
                when(skillClient.getSkills(userId)).thenReturn(List.of());

                MatchScore cachedScore = new MatchScore(
                                jobId, userId, BigDecimal.valueOf(85.0), false,
                                "{\"met\":[],\"missing\":[]}", false, OffsetDateTime.now());
                MatchScoreRepository matchScoreRepository = mock(MatchScoreRepository.class);
                when(matchScoreRepository.findById(new MatchScoreId(jobId, userId)))
                                .thenReturn(Optional.empty())
                                .thenReturn(Optional.of(cachedScore));

                MatchService matchService = new MatchService(jobRepository, jobSkillRepository, matchScoreRepository,
                                skillClient, null);
                MatchController controller = new MatchController(matchService, matchScoreRepository, "dev-key", "");
                controller.setJobLatencyMetrics(metrics);

                UserPrincipal candidate = UserPrincipal.of(userId, "cand@test.com", "Candidate", "ROLE_CANDIDATE",
                                null);

                // First call -> computed
                controller.matchMe(jobId, candidate);
                // Second call -> cache hit
                controller.matchMe(jobId, candidate);

                assertThat(registry.get(JobLatencyMetrics.API_MATCH_ME)
                                .tag("result", "success")
                                .tag("source", "computed")
                                .timer().count()).isEqualTo(1L);

                assertThat(registry.get(JobLatencyMetrics.API_MATCH_ME)
                                .tag("result", "success")
                                .tag("source", "cache")
                                .timer().count()).isEqualTo(1L);
        }
}
