package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.InternComplaint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InternComplaintRepository extends JpaRepository<InternComplaint, UUID> {

    boolean existsByJobIdAndViolatingUserIdAndStatusNotIn(UUID jobId, UUID violatingUserId, Collection<String> terminalStatuses);

    List<InternComplaint> findByCompanyIdOrderByUpdatedAtDesc(UUID companyId);

    List<InternComplaint> findByCompanyIdAndJobIdOrderByUpdatedAtDesc(UUID companyId, UUID jobId);

    List<InternComplaint> findByMentorIdOrderByUpdatedAtDesc(UUID mentorId);

    List<InternComplaint> findAllByOrderByUpdatedAtDesc();
}
