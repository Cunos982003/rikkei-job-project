package com.example.notificationservice.repository;

import com.example.notificationservice.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(String userId, Pageable pageable);

    List<Notification> findByUserIdAndReadAtIsNull(String userId);

    Page<Notification> findByUserIdAndReadAtIsNullAndActionUrlIsNotNullOrderByCreatedAtDesc(
            String userId, Pageable pageable);

    long countByUserIdAndReadAtIsNull(String userId);

    Optional<Notification> findByIdAndUserId(UUID id, String userId);

    Optional<Notification> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);

    long countByIdempotencyKeyStartingWith(String idempotencyKeyPrefix);

    @Query("SELECT n.idempotencyKey FROM Notification n WHERE n.userId IN :userIds AND n.idempotencyKey IN :keys")
    List<String> findExistingIdempotencyKeysForUsers(
            @Param("userIds") Collection<String> userIds,
            @Param("keys") Collection<String> keys);

    @Query("SELECT n.idempotencyKey FROM Notification n WHERE n.idempotencyKey IN :keys")
    List<String> findExistingIdempotencyKeys(@Param("keys") Collection<String> keys);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.userId = :userId AND n.readAt IS NULL")
    int markAllAsRead(@Param("userId") String userId, @Param("now") OffsetDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.userId = :userId AND n.id IN :ids AND n.readAt IS NULL")
    int markAsReadByIds(
            @Param("userId") String userId,
            @Param("ids") Collection<UUID> ids,
            @Param("now") OffsetDateTime now);
}
