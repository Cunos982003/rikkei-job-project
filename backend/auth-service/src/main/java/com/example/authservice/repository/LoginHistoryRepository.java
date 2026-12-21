package com.example.authservice.repository;

import com.example.authservice.entity.LoginHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface LoginHistoryRepository extends JpaRepository<LoginHistory, UUID> {
    List<LoginHistory> findByEmailOrderByCreatedAtDesc(String email);
    Page<LoginHistory> findByEmailOrderByCreatedAtDesc(String email, Pageable pageable);
    List<LoginHistory> findByUserIdOrderByCreatedAtDesc(UUID userId);
    List<LoginHistory> findTop20ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<LoginHistory> findTop50ByUserIdOrEmailIgnoreCaseOrderByCreatedAtDesc(UUID userId, String email);
    java.util.Optional<LoginHistory> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);
    java.util.Optional<LoginHistory> findFirstByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, String status);
    List<LoginHistory> findTop50ByOrderByCreatedAtDesc();

    @Query("""
            SELECT lh.userId, MAX(lh.createdAt)
            FROM LoginHistory lh
            WHERE lh.userId IN :userIds
              AND lh.status = 'SUCCESS'
            GROUP BY lh.userId
            """)
    List<Object[]> findLastLoginAtByUserIds(@Param("userIds") java.util.Collection<UUID> userIds);

    @Query("SELECT lh.id FROM LoginHistory lh WHERE lh.createdAt < :cutoff ORDER BY lh.id ASC")
    List<UUID> findIdsByCreatedAtBefore(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Modifying
    @Query("DELETE FROM LoginHistory lh WHERE lh.id IN :ids")
    int deleteByIdIn(@Param("ids") List<UUID> ids);
}
