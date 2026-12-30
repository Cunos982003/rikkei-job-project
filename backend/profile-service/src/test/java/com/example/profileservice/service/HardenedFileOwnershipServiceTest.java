package com.example.profileservice.service;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.CertificateDto;
import com.example.profileservice.dto.UpdateProfileRequest;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.CertificateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HardenedFileOwnershipServiceTest {

    private JdbcTemplate jdbcTemplate;
    private FileOwnershipService fileOwnershipService;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:file_own_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        jdbcTemplate = new JdbcTemplate(ds);
        jdbcTemplate.execute("""
                CREATE TABLE files (
                    id UUID DEFAULT RANDOM_UUID() PRIMARY KEY,
                    user_id UUID NOT NULL,
                    filename VARCHAR(255) NOT NULL,
                    content_type VARCHAR(100) NOT NULL,
                    size_bytes BIGINT NOT NULL,
                    storage_path VARCHAR(500) NOT NULL,
                    purpose VARCHAR(30) NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE candidate_profiles (
                    user_id UUID PRIMARY KEY,
                    avatar_url VARCHAR(500),
                    visibility VARCHAR(20) NOT NULL DEFAULT 'PRIVATE'
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE certificates (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    name VARCHAR(200) NOT NULL,
                    file_url VARCHAR(500)
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE portfolio_projects (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    visible BOOLEAN NOT NULL DEFAULT TRUE
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE portfolio_media (
                    id UUID PRIMARY KEY,
                    project_id UUID NOT NULL,
                    url VARCHAR(500) NOT NULL
                )
                """);
        fileOwnershipService = new FileOwnershipService(jdbcTemplate);
    }

    @Test
    void certificateAndProfileServices_blockCrossUserFileHijacking() {
        UUID victimId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        String victimCertPath = "/api/v1/files/" + UUID.randomUUID() + ".pdf";
        String victimAvatarPath = "/api/v1/files/minio/" + UUID.randomUUID() + ".png";

        fileOwnershipService.recordUploadedFile(
                victimId, victimCertPath, "secret.pdf", "application/pdf", 1200L, "CERTIFICATE");
        fileOwnershipService.recordUploadedFile(
                victimId, victimAvatarPath, "avatar.png", "image/png", 800L, "AVATAR");

        CertificateRepository certRepo = mock(CertificateRepository.class);
        CertificateService certificateService = new CertificateService(certRepo);
        ReflectionTestUtils.setField(certificateService, "fileOwnershipService", fileOwnershipService);

        CertificateDto spoofCert = CertificateDto.builder()
                .name("Hijacked Cert")
                .fileUrl(victimCertPath + "?sig=tampered")
                .build();
        assertThatThrownBy(() -> certificateService.createCertificate(attackerId, spoofCert))
                .isInstanceOf(AccessDeniedException.class);

        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        LmsProfileService lmsService = mock(LmsProfileService.class);
        ProfileCommandService commandService = new ProfileCommandService(profileRepo, lmsService);
        ReflectionTestUtils.setField(commandService, "fileOwnershipService", fileOwnershipService);

        when(profileRepo.findByUserId(attackerId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(attackerId).visibility(Visibility.PUBLIC).build()));

        UpdateProfileRequest avatarSpoof = new UpdateProfileRequest();
        avatarSpoof.setAvatarUrl("https://evil.example/api/v1/files/minio/"
                + victimAvatarPath.substring("/api/v1/files/minio/".length()));
        assertThatThrownBy(() -> commandService.updateProfile(attackerId, avatarSpoof))
                .isInstanceOf(AccessDeniedException.class);

        // Victim owns the file and can attach it normally
        fileOwnershipService.assertCanReferenceFileUrl(victimId, victimCertPath);
        assertThat(fileOwnershipService.isStillReferencedAfterErasure(victimCertPath)).isTrue();
    }

    @Test
    void blocksCrossUserReferenceEvenWhenAssetOnlyExistsInCertificatesTable() {
        UUID victimId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        String legacyCertPath = "/api/v1/files/" + UUID.randomUUID() + ".pdf";
        jdbcTemplate.update(
                "INSERT INTO certificates (id, user_id, name, file_url) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), victimId, "Legacy Cert", legacyCertPath);

        assertThatThrownBy(() -> fileOwnershipService.assertCanReferenceFileUrl(attackerId, legacyCertPath))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> fileOwnershipService.assertCanReferenceFileUrl(
                attackerId, "/api/v1/files/minio/cvs/" + UUID.randomUUID() + ".pdf"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void gdprErasureDeletesHrContactRequestsAndQueuesOutboxRetryOnDownstreamFailure() {
        jdbcTemplate.execute("""
                CREATE TABLE contact_requests (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    hr_id UUID NOT NULL
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE gdpr_erasure_jobs (
                    user_id UUID PRIMARY KEY,
                    status VARCHAR(32) NOT NULL,
                    pending_services TEXT,
                    last_error TEXT,
                    attempts INT NOT NULL DEFAULT 0,
                    next_retry_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """);

        UUID hrUserId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO contact_requests (id, user_id, hr_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), hrUserId);

        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        LmsProfileService lmsService = mock(LmsProfileService.class);
        var erasureClient = mock(com.example.profileservice.client.GdprErasureClient.class);
        when(erasureClient.eraseAuthAccount(hrUserId)).thenReturn(true);
        when(erasureClient.allDownstreamServiceNames()).thenReturn(java.util.List.of("auth-service", "job-service"));
        when(erasureClient.eraseAllDownstream(hrUserId)).thenReturn(java.util.List.of("job-service"));
        when(profileRepo.findByUserId(hrUserId)).thenReturn(Optional.empty());

        GdprErasureOutboxService outboxService = new GdprErasureOutboxService(jdbcTemplate, erasureClient);
        ProfileCommandService commandService = new ProfileCommandService(profileRepo, lmsService);
        ReflectionTestUtils.setField(commandService, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(commandService, "gdprErasureClient", erasureClient);
        ReflectionTestUtils.setField(commandService, "gdprErasureOutboxService", outboxService);

        assertThatThrownBy(() -> commandService.eraseProfile(hrUserId))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

        Integer remainingContactReq = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM contact_requests WHERE hr_id = ?", Integer.class, hrUserId);
        assertThat(remainingContactReq).isZero();
        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM gdpr_erasure_jobs WHERE user_id = ?", String.class, hrUserId);
        assertThat(status).isEqualTo(GdprErasureOutboxService.STATUS_RETRY_PENDING);

        // Make outbox row due immediately and recover downstream
        jdbcTemplate.update(
                "UPDATE gdpr_erasure_jobs SET next_retry_at = DATEADD('MINUTE', -5, CURRENT_TIMESTAMP) WHERE user_id = ?",
                hrUserId);
        when(erasureClient.eraseDownstreamService("job-service", hrUserId)).thenReturn(true);
        outboxService.retryPendingErasureJobs();

        String finalStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM gdpr_erasure_jobs WHERE user_id = ?", String.class, hrUserId);
        assertThat(finalStatus).isEqualTo(GdprErasureOutboxService.STATUS_COMPLETED);
    }
}
