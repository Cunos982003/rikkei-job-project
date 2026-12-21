package com.example.authservice.repository;

import com.example.authservice.entity.UsedSsoTicket;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UsedSsoTicketRepository extends JpaRepository<UsedSsoTicket, Long> {
    boolean existsByTicket(String ticket);

    @Query("SELECT t.id FROM UsedSsoTicket t WHERE t.usedAt < :cutoff ORDER BY t.id ASC")
    List<Long> findIdsByUsedAtBefore(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Modifying
    @Query("DELETE FROM UsedSsoTicket t WHERE t.id IN :ids")
    int deleteByIdIn(@Param("ids") List<Long> ids);
}
