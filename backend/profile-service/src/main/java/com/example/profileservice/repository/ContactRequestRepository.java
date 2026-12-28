package com.example.profileservice.repository;

import com.example.profileservice.entity.ContactRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ContactRequestRepository extends JpaRepository<ContactRequest, UUID> {

    Optional<ContactRequest> findTopByCompanyIdAndUserIdAndJobIdOrderByCreatedAtDesc(UUID companyId, UUID userId, UUID jobId);

    Optional<ContactRequest> findTopByCompanyIdAndUserIdOrderByCreatedAtDesc(UUID companyId, UUID userId);

    Optional<ContactRequest> findTopByHrIdAndUserIdOrderByCreatedAtDesc(UUID hrId, UUID userId);

    List<ContactRequest> findByCompanyId(UUID companyId);

    List<ContactRequest> findByUserId(UUID userId);

    List<ContactRequest> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<ContactRequest> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, ContactRequest.ContactRequestStatus status);

    List<ContactRequest> findByStatus(ContactRequest.ContactRequestStatus status);

    @Query("SELECT COUNT(cr) FROM ContactRequest cr WHERE cr.hrId = :hrId AND cr.userId = :userId AND cr.status = 'APPROVED'")
    Long countApprovedRequestForHr(@Param("hrId") UUID hrId, @Param("userId") UUID userId);

    @Query("SELECT COUNT(cr) FROM ContactRequest cr WHERE cr.hrId = :hrId AND cr.userId = :userId AND cr.status = 'PENDING'")
    Long countPendingRequestForHr(@Param("hrId") UUID hrId, @Param("userId") UUID userId);

    @Query("SELECT DISTINCT cr.userId FROM ContactRequest cr WHERE cr.hrId = :hrId AND cr.userId IN :userIds AND cr.status = 'APPROVED'")
    List<UUID> findApprovedUserIdsByHrAndUsers(@Param("hrId") UUID hrId, @Param("userIds") java.util.Collection<UUID> userIds);

    @Query("SELECT cr FROM ContactRequest cr WHERE cr.userId = :userId AND cr.status = 'PENDING' ORDER BY cr.createdAt DESC")
    List<ContactRequest> findPendingByUserId(@Param("userId") UUID userId);
}