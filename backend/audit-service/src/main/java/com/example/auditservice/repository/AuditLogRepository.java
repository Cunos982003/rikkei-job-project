package com.example.auditservice.repository;

import com.example.auditservice.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {
    long countByCreatedAtGreaterThanEqual(OffsetDateTime since);

    long countByActorTypeIn(Collection<String> actorTypes);

    long countByActorType(String actorType);
}
