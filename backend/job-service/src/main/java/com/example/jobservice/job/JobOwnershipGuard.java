package com.example.jobservice.job;

import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class JobOwnershipGuard {
    public static final String PRIVATE_JD_OTHER_HR_MESSAGE =
            "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp";

    private final JobRepository jobs;
    private final CompanyRepository companies;

    public JobOwnershipGuard(JobRepository jobs, CompanyRepository companies) {
        this.jobs = jobs;
        this.companies = companies;
    }

    public static UUID resolveOwnerHrId(Job job) {
        if (job == null) {
            return null;
        }
        if (job.getOwnerHrId() != null) {
            return job.getOwnerHrId();
        }
        if (job.getProposalId() == null && job.getCreatedBy() != null) {
            try {
                return UUID.fromString(job.getCreatedBy().trim());
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    public boolean isAccessibleToHr(Job job, UUID hrUserId) {
        if (job == null || hrUserId == null) {
            return false;
        }
        if (job.getVisibility() != JobVisibility.PRIVATE) {
            return true;
        }
        UUID ownerHrId = resolveOwnerHrId(job);
        return ownerHrId == null || ownerHrId.equals(hrUserId);
    }

    public void verifyHrCanManageJob(Job job, UserPrincipal principal) {
        if (job == null || principal == null || principal.getId() == null) {
            return;
        }
        if (!isAccessibleToHr(job, principal.getId())) {
            throw new ForbiddenException(PRIVATE_JD_OTHER_HR_MESSAGE);
        }
    }

    public void ensureHrCompany(UserPrincipal principal) {
        if (principal.getCompanyId() == null) {
            throw new ForbiddenException("Bạn không thuộc doanh nghiệp nào");
        }
        Company company = companies.findById(principal.getCompanyId())
                .orElseThrow(() -> new ForbiddenException("Doanh nghiệp không tồn tại"));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ForbiddenException("Doanh nghiệp đang bị khoá, bạn không thể thực hiện thao tác này");
        }
    }

    public Job hrJob(UUID jobId, UserPrincipal principal) {
        ensureHrCompany(principal);
        Job job = jobs.findByIdAndCompanyId(jobId, principal.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
        verifyHrCanManageJob(job, principal);
        return job;
    }

    public Job approvedHrJob(UUID jobId, UserPrincipal principal) {
        Job job = hrJob(jobId, principal);
        if (job.getStatus() != JobStatus.APPROVED) {
            throw new ForbiddenException("Chỉ được thao tác trên tin tuyển dụng đã được duyệt");
        }
        return job;
    }
}

