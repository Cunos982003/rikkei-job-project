package com.example.jobservice.job.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface JobViewRepositoryCustom {

    List<Object[]> aggregateJobViews(
            OffsetDateTime fromTs,
            OffsetDateTime toTs,
            UUID companyId,
            UUID jobId);

    List<OffsetDateTime> findViewTimestamps(
            OffsetDateTime fromTs,
            OffsetDateTime toTs,
            UUID companyId,
            UUID jobId);

    List<Object[]> findCompanyOptions();

    List<Object[]> findJobOptions(UUID companyId);
}
