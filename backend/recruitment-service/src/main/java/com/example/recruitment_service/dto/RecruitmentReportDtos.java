package com.example.recruitment_service.dto;

import java.util.List;
import java.util.UUID;

public final class RecruitmentReportDtos {

    private RecruitmentReportDtos() {
    }

    public record TotalsDto(
            long views,
            long applications,
            long interviews,
            long offers,
            long hires) {
    }

    public record FunnelStepDto(
            String step,
            long count,
            double rate) {
    }

    public record JobStatDto(
            UUID jobId,
            String jobTitle,
            UUID companyId,
            String companyName,
            long views,
            long applications,
            long interviews,
            long offers,
            long hires) {
    }

    public record CompanyStatDto(
            UUID companyId,
            String companyName,
            long views,
            long applications,
            long interviews,
            long offers,
            long hires) {
    }

    public record DailyStatDto(
            String date,
            long views,
            long applications,
            long interviews,
            long offers,
            long hires) {
    }

    public record FilterOptionDto(
            String id,
            String label) {
    }

    public record RecruitmentReportResponse(
            TotalsDto totals,
            List<FunnelStepDto> funnel,
            List<JobStatDto> byJob,
            List<CompanyStatDto> byCompany,
            List<DailyStatDto> byDay,
            List<FilterOptionDto> availableCompanies,
            List<FilterOptionDto> availableJobs,
            List<String> availableCourses,
            List<String> warnings) {
    }
}
