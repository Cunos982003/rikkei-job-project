package com.example.jobservice.job.domain;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class JobViewRepositoryImpl implements JobViewRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<Object[]> aggregateJobViews(
            OffsetDateTime fromTs,
            OffsetDateTime toTs,
            UUID companyId,
            UUID jobId) {
        StringBuilder jpql = new StringBuilder("""
                SELECT j.id, j.title, j.companyId, c.name, COUNT(v.id)
                FROM Job j
                LEFT JOIN Company c ON c.id = j.companyId
                LEFT JOIN JobView v ON v.jobId = j.id
                """);
        if (fromTs != null) {
            jpql.append(" AND v.viewedAt >= :fromTs");
        }
        if (toTs != null) {
            jpql.append(" AND v.viewedAt <= :toTs");
        }

        jpql.append(" WHERE 1 = 1");
        if (companyId != null) {
            jpql.append(" AND j.companyId = :companyId");
        }
        if (jobId != null) {
            jpql.append(" AND j.id = :jobId");
        }

        jpql.append(" GROUP BY j.id, j.title, j.companyId, c.name ORDER BY COUNT(v.id) DESC, j.title ASC");

        TypedQuery<Object[]> query = entityManager.createQuery(jpql.toString(), Object[].class);
        if (fromTs != null) {
            query.setParameter("fromTs", fromTs);
        }
        if (toTs != null) {
            query.setParameter("toTs", toTs);
        }
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        if (jobId != null) {
            query.setParameter("jobId", jobId);
        }
        return query.getResultList();
    }

    @Override
    public List<Object[]> aggregateHourlyJobViews(
            OffsetDateTime fromTs,
            OffsetDateTime toTs,
            UUID companyId,
            UUID jobId) {
        StringBuilder jpql = new StringBuilder("""
                SELECT YEAR(v.viewedAt), MONTH(v.viewedAt), DAY(v.viewedAt), HOUR(v.viewedAt), COUNT(v.id)
                FROM JobView v
                JOIN Job j ON j.id = v.jobId
                WHERE 1 = 1
                """);
        if (fromTs != null) {
            jpql.append(" AND v.viewedAt >= :fromTs");
        }
        if (toTs != null) {
            jpql.append(" AND v.viewedAt <= :toTs");
        }
        if (companyId != null) {
            jpql.append(" AND j.companyId = :companyId");
        }
        if (jobId != null) {
            jpql.append(" AND j.id = :jobId");
        }
        jpql.append(" GROUP BY YEAR(v.viewedAt), MONTH(v.viewedAt), DAY(v.viewedAt), HOUR(v.viewedAt)");
        jpql.append(" ORDER BY YEAR(v.viewedAt) ASC, MONTH(v.viewedAt) ASC, DAY(v.viewedAt) ASC, HOUR(v.viewedAt) ASC");

        TypedQuery<Object[]> query = entityManager.createQuery(jpql.toString(), Object[].class);
        if (fromTs != null) {
            query.setParameter("fromTs", fromTs);
        }
        if (toTs != null) {
            query.setParameter("toTs", toTs);
        }
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        if (jobId != null) {
            query.setParameter("jobId", jobId);
        }
        return query.getResultList();
    }

    @Override
    public List<Object[]> findCompanyOptions() {
        return entityManager.createQuery(
                "SELECT c.id, c.name FROM Company c ORDER BY c.name ASC",
                Object[].class)
                .getResultList();
    }

    @Override
    public List<Object[]> findJobOptions(UUID companyId) {
        StringBuilder jpql = new StringBuilder("SELECT j.id, j.title FROM Job j WHERE 1 = 1");
        if (companyId != null) {
            jpql.append(" AND j.companyId = :companyId");
        }
        jpql.append(" ORDER BY j.title ASC");

        TypedQuery<Object[]> query = entityManager.createQuery(jpql.toString(), Object[].class);
        if (companyId != null) {
            query.setParameter("companyId", companyId);
        }
        return query.getResultList();
    }
}
