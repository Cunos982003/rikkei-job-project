package com.example.recruitment_service.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.RecruitmentStatus;

public interface RecruitmentStatusHistoryRepository extends JpaRepository<RecruitmentStatusHistory, UUID> {
    @Query("select h from RecruitmentStatusHistory h where h.recruitment_id = :recruitmentId order by h.created_at asc")
    List<RecruitmentStatusHistory> findHistory(@Param("recruitmentId") UUID recruitmentId);

    @Query("select distinct h.recruitment_id, h.to_status from RecruitmentStatusHistory h "
            + "where h.recruitment_id in :recruitmentIds and h.to_status in :statuses")
    List<Object[]> findReachedStagesByRecruitmentIds(
            @Param("recruitmentIds") java.util.Collection<UUID> recruitmentIds,
            @Param("statuses") java.util.Collection<RecruitmentStatus> statuses);

    @Query("select h from RecruitmentStatusHistory h where h.recruitment_id in :recruitmentIds "
            + "and h.created_at >= :from and h.created_at <= :to "
            + "order by h.created_at asc")
    List<RecruitmentStatusHistory> findByRecruitmentIdsAndRange(
            @Param("recruitmentIds") List<UUID> recruitmentIds,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to);
}
