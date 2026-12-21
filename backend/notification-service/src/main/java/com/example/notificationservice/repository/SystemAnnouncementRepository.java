package com.example.notificationservice.repository;

import com.example.notificationservice.entity.SystemAnnouncement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface SystemAnnouncementRepository extends JpaRepository<SystemAnnouncement, UUID> {

    Page<SystemAnnouncement> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<SystemAnnouncement> findByStatusOrderByCreatedAtAsc(SystemAnnouncement.AnnouncementStatus status);

    @Query("SELECT sa FROM SystemAnnouncement sa WHERE sa.createdBy = :createdBy ORDER BY sa.createdAt DESC")
    Page<SystemAnnouncement> findByCreatedByOrderByCreatedAtDesc(@Param("createdBy") UUID createdBy, Pageable pageable);

    long countByStatus(SystemAnnouncement.AnnouncementStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SystemAnnouncement sa SET sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.SENDING, sa.sentAt = :sentAt WHERE sa.id = :id AND sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.DRAFT")
    int markSendingIfDraft(@Param("id") UUID id, @Param("sentAt") OffsetDateTime sentAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SystemAnnouncement sa
            SET sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.SENDING,
                sa.sentAt = :sentAt,
                sa.completedAt = null,
                sa.errorMessage = null
            WHERE sa.id = :id
              AND (sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.FAILED
                   OR (sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.SENDING
                       AND sa.sentAt < :staleBefore))
            """)
    int markSendingIfRetryable(
            @Param("id") UUID id,
            @Param("staleBefore") OffsetDateTime staleBefore,
            @Param("sentAt") OffsetDateTime sentAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SystemAnnouncement sa
            SET sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.FAILED,
                sa.completedAt = :completedAt,
                sa.errorMessage = :errorMessage
            WHERE sa.status = com.example.notificationservice.entity.SystemAnnouncement.AnnouncementStatus.SENDING
              AND sa.sentAt < :staleBefore
            """)
    int markStuckSendingAsFailed(
            @Param("staleBefore") OffsetDateTime staleBefore,
            @Param("completedAt") OffsetDateTime completedAt,
            @Param("errorMessage") String errorMessage);
}