package com.example.jobservice.job;

import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class JobOwnershipGuard {
    private final JobRepository jobs;
    private final CompanyRepository companies;

    public JobOwnershipGuard(JobRepository jobs, CompanyRepository companies) {
        this.jobs = jobs;
        this.companies = companies;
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
        return jobs.findByIdAndCompanyId(jobId, principal.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));
    }

    public Job approvedHrJob(UUID jobId, UserPrincipal principal) {
        Job job = hrJob(jobId, principal);
        if (job.getStatus() != JobStatus.APPROVED) {
            throw new ForbiddenException("Chỉ được thao tác trên tin tuyển dụng đã được duyệt");
        }
        return job;
    }
}

