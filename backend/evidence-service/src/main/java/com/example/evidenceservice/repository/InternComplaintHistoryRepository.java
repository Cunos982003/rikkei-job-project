package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.InternComplaintHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InternComplaintHistoryRepository extends JpaRepository<InternComplaintHistory, UUID> {

    List<InternComplaintHistory> findByComplaintIdOrderByCreatedAtAsc(UUID complaintId);

    List<InternComplaintHistory> findByComplaintIdInOrderByCreatedAtAsc(Collection<UUID> complaintIds);
}
