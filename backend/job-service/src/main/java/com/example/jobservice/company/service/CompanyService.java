package com.example.jobservice.company.service;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.audit.JobAuditClient;
import com.example.jobservice.common.exception.BadGatewayException;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.*;
import com.example.jobservice.company.dto.*;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.security.UserPrincipal;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class CompanyService {

    private static final Logger log = LoggerFactory.getLogger(CompanyService.class);

    private static final Pattern TAX_CODE_PATTERN = Pattern.compile("^(\\d{10}|\\d{13})$");

    private static final long MAX_LOGO_SIZE = 2 * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/png",
            "image/jpeg",
            "image/jpg",
            "image/pjpeg",
            "application/octet-stream");

    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 0x50, 0x4E, 0x47,
            0x0D, 0x0A, 0x1A, 0x0A
    };

    private static final byte[] JPEG_SIGNATURE = {
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF
    };

    private static final String INVALID_IMAGE_MESSAGE = "Chỉ chấp nhận ảnh định dạng JPG hoặc PNG";

    private final CompanyRepository companyRepository;
    private final AuthClient authClient;
    private final String uploadDir;
    private final CompanyActionRepository companyActionRepository;
    private final JobRepository jobRepository;
    private NotificationClient notificationClient;
    private JobAuditClient jobAuditClient;

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setJobAuditClient(JobAuditClient jobAuditClient) {
        this.jobAuditClient = jobAuditClient;
    }

    @Autowired
    public CompanyService(
            CompanyRepository companyRepository,
            AuthClient authClient,
            @Value("${app.upload.dir:uploads/logos}") String uploadDir,
            CompanyActionRepository companyActionRepository,
            JobRepository jobRepository) {
        this.companyRepository = companyRepository;
        this.authClient = authClient;
        this.uploadDir = uploadDir;
        this.companyActionRepository = companyActionRepository;
        this.jobRepository = jobRepository;
    }

    public CompanyService(
            CompanyRepository companyRepository,
            AuthClient authClient,
            String uploadDir) {
        this(companyRepository, authClient, uploadDir, null, null);
    }

    @Transactional
    public CompanyResponse createCompany(
            CreateCompanyRequest request,
            String createdBy) {

        String taxCode = request.taxCode() != null
                ? request.taxCode().trim()
                : "";

        if (!TAX_CODE_PATTERN.matcher(taxCode).matches()) {
            throw new BadRequestException(
                    "Mã số thuế phải gồm 10 hoặc 13 chữ số");
        }

        if (companyRepository.existsByTaxCode(taxCode)) {
            throw new ConflictException(
                    "Mã số thuế " + taxCode + " đã tồn tại trên hệ thống");
        }

        Company company = new Company();

        company.setName(request.name().trim());
        company.setTaxCode(taxCode);
        company.setIndustry(request.industry());
        company.setSize(request.size());
        company.setAddress(request.address());
        company.setCity(request.city());
        company.setWebsite(request.website());
        company.setDescription(request.description());
        company.setStatus(CompanyStatus.ACTIVE);
        company.setCreatedBy(
                createdBy != null ? createdBy : "staff");

        Company saved = companyRepository.save(company);

        return CompanyResponse.fromEntity(saved);
    }

    public HrAccountResponse createHrAccount(
            UUID companyId,
            CreateHrAccountRequest request) {

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ConflictException("Doanh nghiệp đang bị khóa, không thể thêm tài khoản HR mới");
        }

        String email = request.email() != null
                ? request.email().trim().toLowerCase(Locale.ROOT)
                : "";
        String fullName = request.fullName() != null
                ? request.fullName().trim()
                : "";

        AuthHrAccount authAccount = authClient.createHrAccount(email, fullName, companyId);

        String message = authAccount.emailSent()
                ? "Tạo tài khoản HR thành công. Thông tin đăng nhập đã được gửi tới email " + authAccount.email()
                : "Đã tạo tài khoản nhưng gửi email thất bại, hãy gửi mật khẩu tạm thủ công";

        return new HrAccountResponse(
                authAccount.id(),
                authAccount.email(),
                authAccount.fullName(),
                "ROLE_HR",
                authAccount.companyId(),
                authAccount.mustChangePassword(),
                authAccount.temporaryPassword(),
                authAccount.emailSent(),
                message);
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyForCurrentHr(
            UserPrincipal principal) {

        Company company = findCompanyOfHr(principal);

        return CompanyResponse.fromEntity(company);
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyById(UUID companyId) {

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));

        return CompanyResponse.fromEntity(company);
    }

    @Transactional(readOnly = true)
    public PageResult<CompanyListItemResponse> getStaffCompanies(
            String q,
            String statusStr,
            int page,
            int size) {

        int validPage = Math.max(page, 0);
        int validSize = size > 0 ? Math.min(size, 100) : 10;
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        CompanyStatus filterStatus = null;
        if (statusStr != null && !statusStr.trim().isEmpty()) {
            try {
                filterStatus = CompanyStatus.valueOf(statusStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Trạng thái không hợp lệ: " + statusStr);
            }
        }

        final CompanyStatus finalFilterStatus = filterStatus;
        Specification<Company> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (q != null && !q.trim().isEmpty()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                Predicate nameLike = cb.like(cb.lower(root.get("name")), pattern);
                Predicate taxLike = cb.like(root.get("taxCode"), pattern);
                predicates.add(cb.or(nameLike, taxLike));
            }

            if (finalFilterStatus != null) {
                predicates.add(cb.equal(root.get("status"), finalFilterStatus));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Company> companyPage = companyRepository.findAll(spec, pageable);
        List<UUID> companyIds = companyPage.getContent().stream().map(Company::getId).toList();

        Map<UUID, Long> hrCounts = new HashMap<>();
        if (!companyIds.isEmpty()) {
            try {
                hrCounts = authClient.countHrAccounts(companyIds);
            } catch (Exception e) {
                log.warn("Failed to get HR counts from auth service: {}", e.getMessage());
            }
        }

        Map<UUID, Long> jdCounts = new HashMap<>();
        if (jobRepository != null && !companyIds.isEmpty()) {
            for (Object[] row : jobRepository.countNonDraftJobsByCompanyIds(companyIds)) {
                if (row != null && row.length >= 2 && row[0] instanceof UUID cid && row[1] instanceof Number cnt) {
                    jdCounts.put(cid, cnt.longValue());
                }
            }
        }

        Map<UUID, Long> finalHrCounts = hrCounts != null ? hrCounts : Map.of();
        List<CompanyListItemResponse> items = companyPage.getContent().stream()
                .map(comp -> CompanyListItemResponse.fromEntity(
                        comp,
                        finalHrCounts.getOrDefault(comp.getId(), 0L),
                        jdCounts.getOrDefault(comp.getId(), 0L)))
                .toList();

        PageResult.PaginationMeta meta = new PageResult.PaginationMeta(
                companyPage.getNumber(),
                companyPage.getSize(),
                companyPage.getTotalElements(),
                companyPage.getTotalPages(),
                companyPage.isFirst(),
                companyPage.isLast(),
                companyPage.hasNext(),
                companyPage.hasPrevious());

        return new PageResult<>(items, meta);
    }

    @Transactional(readOnly = true)
    public StaffCompanyDetailResponse getStaffCompanyDetail(UUID companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));

        List<AuthHrAccount> hrUsers = authClient.listHrAccounts(companyId);
        List<StaffHrAccountResponse> hrAccounts = new ArrayList<>();
        if (hrUsers != null) {
            for (AuthHrAccount hr : hrUsers) {
                AuthHrAccount effective = hr;
                if (company.getStatus() == CompanyStatus.LOCKED
                        && effective != null
                        && "ACTIVE".equalsIgnoreCase(effective.status())) {
                    try {
                        AuthHrAccount synced = authClient.lockHrAccount(
                                effective.id(),
                                "[COMPANY_LOCK] Doanh nghiệp đang bị khóa");
                        if (synced != null) {
                            effective = synced;
                        }
                    } catch (Exception ex) {
                        log.warn("Không đồng bộ khóa HR {} thuộc doanh nghiệp đã khóa {}: {}",
                                effective.id(), companyId, ex.getMessage());
                    }
                }
                if (effective != null) {
                    hrAccounts.add(StaffHrAccountResponse.fromAuthHrAccount(effective));
                }
            }
        }

        return StaffCompanyDetailResponse.fromEntity(company, hrAccounts);
    }

    public StaffHrAccountResponse lockHrAccount(UUID hrId, String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new BadRequestException("Lý do khóa tài khoản không được để trống");
        }

        AuthHrAccount account = authClient.lockHrAccount(hrId, reason.trim());
        emitAudit("STAFF", null, "STAFF_LOCK_HR_ACCOUNT", "HR_ACCOUNT", hrId,
                Map.of("reason", reason.trim(), "summary", "Khóa tài khoản HR"));
        return StaffHrAccountResponse.fromAuthHrAccount(account);
    }

    public StaffHrAccountResponse unlockHrAccount(UUID hrId) {
        AuthHrAccount existing = authClient.getHrAccount(hrId);
        if (existing != null && existing.companyId() != null) {
            Company company = companyRepository.findById(existing.companyId()).orElse(null);
            if (company != null && company.getStatus() == CompanyStatus.LOCKED) {
                throw new ConflictException("Doanh nghiệp chủ quản đang bị khóa, vui lòng mở khóa doanh nghiệp trước");
            }
        }
        AuthHrAccount account = authClient.unlockHrAccount(hrId);
        emitAudit("STAFF", null, "STAFF_UNLOCK_HR_ACCOUNT", "HR_ACCOUNT", hrId,
                Map.of("summary", "Mở khóa tài khoản HR"));
        return StaffHrAccountResponse.fromAuthHrAccount(account);
    }

    private String resolveStaffDisplayName(UserPrincipal staff) {
        if (staff == null) {
            return "Hệ thống";
        }
        if (staff.getFullName() != null && !staff.getFullName().isBlank()) {
            return staff.getFullName();
        }
        if (staff.getEmail() != null && !staff.getEmail().isBlank()) {
            return staff.getEmail();
        }
        return staff.getId() != null ? staff.getId().toString() : "Hệ thống";
    }

    @Transactional
    public void deleteHrAccount(UUID hrUserId) {
        authClient.deleteHrAccount(hrUserId);
    }

    @Transactional
    public CompanyResponse lockCompany(UUID companyId, String reason, UserPrincipal staff) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new BadRequestException("Vui lòng nhập lý do khoá công ty");
        }
        if (reason.trim().length() > 500) {
            throw new BadRequestException("Lý do khoá không được vượt quá 500 ký tự");
        }

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));

        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ConflictException("Doanh nghiệp đã bị khoá");
        }

        company.setStatus(CompanyStatus.LOCKED);
        Company saved = companyRepository.save(company);

        // Lock all ACTIVE HR accounts (with compensation on partial failure to avoid split-brain - JOB-05)
        List<UUID> newlyLockedHrIds = new ArrayList<>();
        try {
            List<AuthHrAccount> hrAccounts = authClient.listHrAccounts(companyId);
            if (hrAccounts != null) {
                for (AuthHrAccount hr : hrAccounts) {
                    if ("ACTIVE".equalsIgnoreCase(hr.status())) {
                        authClient.lockHrAccount(hr.id(), "[COMPANY_LOCK] " + reason.trim());
                        newlyLockedHrIds.add(hr.id());
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to lock HR accounts for company {}: {}", companyId, e.getMessage(), e);
            for (UUID hrId : newlyLockedHrIds) {
                try {
                    authClient.unlockHrAccount(hrId);
                } catch (Exception compEx) {
                    log.warn("Compensation unlock failed for HR {}: {}", hrId, compEx.getMessage());
                }
            }
            throw new BadGatewayException("Dịch vụ xác thực tạm thời không khả dụng");
        }

        // Record action
        if (companyActionRepository != null) {
            String staffId = resolveStaffDisplayName(staff);
            CompanyAction action = new CompanyAction();
            action.setCompanyId(companyId);
            action.setAction(CompanyActionType.LOCK);
            action.setTargetId(null);
            action.setReason(reason.trim());
            action.setStaffId(staffId);
            companyActionRepository.save(action);
        }

        emitAudit("STAFF", staff != null ? staff.getId() : null, "STAFF_LOCK_COMPANY", "COMPANY", companyId,
                Map.of("companyName", saved.getName(), "reason", reason.trim(),
                        "summary", "Khóa doanh nghiệp: " + saved.getName()));

        return CompanyResponse.fromEntity(saved);
    }

    @Transactional
    public CompanyResponse unlockCompany(UUID companyId, UserPrincipal staff) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));

        if (company.getStatus() == CompanyStatus.ACTIVE) {
            throw new ConflictException("Doanh nghiệp đang hoạt động, không cần mở khoá");
        }

        company.setStatus(CompanyStatus.ACTIVE);
        Company saved = companyRepository.save(company);

        // Unlock only HR accounts locked with [COMPANY_LOCK] prefix (with compensation on partial failure)
        List<AuthHrAccount> newlyUnlockedHrs = new ArrayList<>();
        try {
            List<AuthHrAccount> hrAccounts = authClient.listHrAccounts(companyId);
            if (hrAccounts != null) {
                for (AuthHrAccount hr : hrAccounts) {
                    if ("LOCKED".equalsIgnoreCase(hr.status())
                            && hr.lockedReason() != null
                            && hr.lockedReason().startsWith("[COMPANY_LOCK]")) {
                        authClient.unlockHrAccount(hr.id());
                        newlyUnlockedHrs.add(hr);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to unlock HR accounts for company {}: {}", companyId, e.getMessage(), e);
            for (AuthHrAccount hr : newlyUnlockedHrs) {
                try {
                    authClient.lockHrAccount(hr.id(), hr.lockedReason());
                } catch (Exception compEx) {
                    log.warn("Compensation re-lock failed for HR {}: {}", hr.id(), compEx.getMessage());
                }
            }
            throw new BadGatewayException("Dịch vụ xác thực tạm thời không khả dụng");
        }

        // Record action
        if (companyActionRepository != null) {
            String staffId = resolveStaffDisplayName(staff);
            CompanyAction action = new CompanyAction();
            action.setCompanyId(companyId);
            action.setAction(CompanyActionType.UNLOCK);
            action.setTargetId(null);
            action.setReason(null);
            action.setStaffId(staffId);
            companyActionRepository.save(action);
        }

        emitAudit("STAFF", staff != null ? staff.getId() : null, "STAFF_UNLOCK_COMPANY", "COMPANY", companyId,
                Map.of("companyName", saved.getName(),
                        "summary", "Mở khóa doanh nghiệp: " + saved.getName()));

        return CompanyResponse.fromEntity(saved);
    }

    private void emitAudit(String actorType, UUID actorId, String action, String targetType, UUID targetId, Map<String, Object> detail) {
        if (jobAuditClient != null) {
            jobAuditClient.recordEvent(actorType, actorId, action, targetType, targetId, detail);
        }
    }

    @Transactional(readOnly = true)
    public PageResult<CompanyActionResponse> getCompanyHistory(UUID companyId, int page, int size) {
        if (!companyRepository.existsById(companyId)) {
            throw new ResourceNotFoundException("Không tìm thấy doanh nghiệp có id: " + companyId);
        }

        int validPage = Math.max(page, 0);
        int validSize = size > 0 ? Math.min(size, 100) : 10;
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<CompanyAction> actionPage;
        if (companyActionRepository != null) {
            actionPage = companyActionRepository.findByCompanyId(companyId, pageable);
        } else {
            actionPage = Page.empty(pageable);
        }

        List<UUID> targetIds = actionPage.getContent().stream()
                .map(CompanyAction::getTargetId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, String> targetTitles = new HashMap<>();
        if (jobRepository != null && !targetIds.isEmpty()) {
            List<Job> jobs = jobRepository.findByIdIn(targetIds);
            for (Job j : jobs) {
                targetTitles.put(j.getId(), j.getTitle());
            }
        }

        List<CompanyActionResponse> items = actionPage.getContent().stream()
                .map(a -> new CompanyActionResponse(
                        a.getId(),
                        a.getAction().name(),
                        a.getTargetId(),
                        a.getTargetId() != null ? targetTitles.get(a.getTargetId()) : null,
                        a.getReason(),
                        a.getStaffId(),
                        a.getCreatedAt()))
                .toList();

        PageResult.PaginationMeta meta = new PageResult.PaginationMeta(
                actionPage.getNumber(),
                actionPage.getSize(),
                actionPage.getTotalElements(),
                actionPage.getTotalPages(),
                actionPage.isFirst(),
                actionPage.isLast(),
                actionPage.hasNext(),
                actionPage.hasPrevious());

        return new PageResult<>(items, meta);
    }

    @Transactional
    public CompanyResponse updateCompanyForCurrentHr(
            UserPrincipal principal,
            UpdateCompanyRequest request) {

        Company company = findCompanyOfHr(principal);
        checkCompanyNotLockedForHr(company);

        applyCompanyUpdates(company, request);

        Company updated = companyRepository.save(company);

        return CompanyResponse.fromEntity(updated);
    }

    @Transactional
    public CompanyResponse updateCompanyById(
            UUID targetCompanyId,
            UserPrincipal principal,
            UpdateCompanyRequest request) {

        Company company = companyRepository.findById(targetCompanyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: "
                                + targetCompanyId));

        if ("ROLE_HR".equals(principal.getRole())
                || "HR".equals(principal.getRole())) {
            UUID hrCompanyId = principal.getCompanyId();

            if (hrCompanyId == null
                    || !hrCompanyId.equals(targetCompanyId)) {
                throw new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: "
                                + targetCompanyId);
            }
            checkCompanyNotLockedForHr(company);
        }

        applyCompanyUpdates(company, request);

        Company updated = companyRepository.save(company);

        if (principal != null && !("ROLE_HR".equals(principal.getRole()) || "HR".equals(principal.getRole()))) {
            notifyCompanyHrsProfileUpdated(updated, resolveStaffDisplayName(principal));
        }

        return CompanyResponse.fromEntity(updated);
    }

    private void notifyCompanyHrsProfileUpdated(Company company, String staffName) {
        if (notificationClient == null || authClient == null || company == null || company.getId() == null) {
            return;
        }
        try {
            List<AuthHrAccount> hrs = authClient.listHrAccounts(company.getId());
            if (hrs == null || hrs.isEmpty()) return;
            for (AuthHrAccount hr : hrs) {
                if (hr == null || hr.id() == null) continue;
                boolean locked = hr.lockedAt() != null
                        || (hr.status() != null && ("LOCKED".equalsIgnoreCase(hr.status())
                                || "INACTIVE".equalsIgnoreCase(hr.status())
                                || "DELETED".equalsIgnoreCase(hr.status())
                                || "DISABLED".equalsIgnoreCase(hr.status())));
                if (locked) continue;
                notificationClient.sendNotification(
                        hr.id(),
                        "HR",
                        "ACCOUNT_SECURITY",
                        "Thông tin doanh nghiệp vừa được cập nhật bởi quản trị",
                        staffName + " đã cập nhật hồ sơ doanh nghiệp \"" + company.getName() + "\". Vui lòng kiểm tra lại thông tin.",
                        "/hr/company",
                        Map.of("kind", "COMPANY_PROFILE_UPDATED", "companyId", company.getId().toString()),
                        null
                );
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo cập nhật hồ sơ doanh nghiệp {} tới HR: {}", company.getId(), ex.getMessage());
        }
    }

    @Transactional
    public LogoUploadResponse uploadLogo(
            UserPrincipal principal,
            MultipartFile file) {

        Company company = findCompanyOfHr(principal);
        checkCompanyNotLockedForHr(company);
        return uploadLogoForCompany(company, file);
    }

    @Transactional
    public LogoUploadResponse uploadCompanyLogoById(
            UUID companyId,
            MultipartFile file) {

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy doanh nghiệp có id: " + companyId));

        return uploadLogoForCompany(company, file);
    }

    private void checkCompanyNotLockedForHr(Company company) {
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new ForbiddenException("Doanh nghiệp đang bị khoá, bạn không thể thực hiện thao tác này");
        }
    }

    private LogoUploadResponse uploadLogoForCompany(
            Company company,
            MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new BadRequestException(
                    "Tệp tải lên không được để trống");
        }

        if (file.getSize() > MAX_LOGO_SIZE) {
            throw new BadRequestException(
                    "Kích thước tệp logo không được vượt quá 2MB");
        }

        String contentType = file.getContentType();

        if (contentType == null
                || !ALLOWED_IMAGE_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException(INVALID_IMAGE_MESSAGE);
        }

        byte[] content;

        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException(
                    "Không thể đọc tệp tải lên");
        }

        String extension = detectImageExtension(content);

        if (extension == null) {
            throw new BadRequestException(INVALID_IMAGE_MESSAGE);
        }

        try {
            Path targetDir = Paths.get(uploadDir);

            Files.createDirectories(targetDir);

            String filename = "company-"
                    + company.getId()
                    + "-"
                    + UUID.randomUUID()
                    + "."
                    + extension;

            String previousLogoUrl = company.getLogoUrl();
            Files.write(targetDir.resolve(filename), content);

            String logoUrl = "/uploads/logos/" + filename;

            company.setLogoUrl(logoUrl);

            companyRepository.save(company);

            if (previousLogoUrl != null && previousLogoUrl.startsWith("/uploads/logos/")) {
                String oldName = previousLogoUrl.substring("/uploads/logos/".length());
                if (!oldName.isBlank() && !oldName.contains("..") && !oldName.equals(filename)) {
                    try {
                        Files.deleteIfExists(targetDir.resolve(oldName).normalize());
                    } catch (IOException ignored) {}
                }
            }

            return new LogoUploadResponse(
                    logoUrl,
                    "Tải lên logo thành công");

        } catch (IOException e) {
            throw new BadRequestException(
                    "Không thể lưu tệp tải lên");
        }
    }

    private Company findCompanyOfHr(UserPrincipal principal) {

        UUID companyId = principal.getCompanyId();

        if (companyId == null) {
            throw new ResourceNotFoundException(
                    "Tài khoản HR chưa được gán cho doanh nghiệp nào");
        }

        return companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy thông tin doanh nghiệp"));
    }

    private void applyCompanyUpdates(
            Company company,
            UpdateCompanyRequest request) {

        if (request.name() != null && !request.name().isBlank()) {
            company.setName(request.name().trim());
        }

        if (request.industry() != null) {
            company.setIndustry(request.industry().trim());
        }

        if (request.size() != null) {
            company.setSize(request.size().trim());
        }

        if (request.address() != null) {
            company.setAddress(request.address().trim());
        }

        if (request.city() != null) {
            company.setCity(request.city().trim());
        }

        if (request.website() != null) {
            company.setWebsite(request.website().trim());
        }

        if (request.description() != null) {
            company.setDescription(request.description().trim());
        }
    }

    private String detectImageExtension(byte[] content) {

        if (startsWith(content, PNG_SIGNATURE)) {
            return "png";
        }

        if (startsWith(content, JPEG_SIGNATURE)) {
            return "jpg";
        }

        return null;
    }

    private boolean startsWith(byte[] data, byte[] signature) {

        if (data.length < signature.length) {
            return false;
        }

        for (int i = 0; i < signature.length; i++) {
            if (data[i] != signature[i]) {
                return false;
            }
        }

        return true;
    }
}