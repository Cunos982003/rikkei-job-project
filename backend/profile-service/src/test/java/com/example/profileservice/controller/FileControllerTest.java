package com.example.profileservice.controller;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.common.exception.GlobalExceptionHandler;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.exception.InvalidFileException;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.service.CVService;
import com.example.profileservice.service.FileUploadService;
import com.example.profileservice.service.MinioFileUploadService;
import com.example.profileservice.service.ProfileVisibilityService;
import com.example.profileservice.service.SignedFileUrlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerTest {

    private static final String TEST_SIGNING_SECRET = "secret-test-key-32-chars-minimum!!";

    @TempDir
    Path uploadDir;

    FileUploadService fileUploadService;
    MinioFileUploadService minioFileUploadService;
    CVService cvService;
    SignedFileUrlService signedFileUrlService;
    MockMvc mockMvc;

    @BeforeEach
    void setup() {
        fileUploadService = new FileUploadService(uploadDir.toString());
        minioFileUploadService = mock(MinioFileUploadService.class);
        cvService = mock(CVService.class);
        signedFileUrlService = new SignedFileUrlService(TEST_SIGNING_SECRET);
        when(minioFileUploadService.getObject("/files/" + "test.pdf"))
                .thenThrow(new InvalidFileException("Not found"));
        when(cvService.canAccessCVPdf(any(), any())).thenReturn(true);

        FileController controller = new FileController(fileUploadService, minioFileUploadService, cvService);
        ReflectionTestUtils.setField(controller, "signedFileUrlService", signedFileUrlService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static byte[] pdfOfSize(int size) {
        byte[] content = new byte[Math.max(size, 9)];
        byte[] header = "%PDF-1.4\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        return content;
    }

    private static byte[] pngBytes() {
        return new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    }

    private JdbcTemplate createH2ProfileJdbcTemplate() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:file_ctrl_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS candidate_profiles (
                    user_id UUID PRIMARY KEY,
                    avatar_url VARCHAR(500),
                    visibility VARCHAR(20) NOT NULL DEFAULT 'PRIVATE'
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS certificates (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    name VARCHAR(200) NOT NULL,
                    file_url VARCHAR(500)
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS portfolio_projects (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    visible BOOLEAN NOT NULL DEFAULT TRUE
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS portfolio_media (
                    id UUID PRIMARY KEY,
                    project_id UUID NOT NULL,
                    url VARCHAR(500) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS cvs (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    is_public BOOLEAN NOT NULL DEFAULT FALSE,
                    header_json VARCHAR(4000)
                )
                """);
        return jdbc;
    }

    private MockMvc buildMvcWithDb(JdbcTemplate jdbcTemplate, CandidateProfileRepository profileRepo) {
        FileController controller = new FileController(fileUploadService, minioFileUploadService, cvService);
        ReflectionTestUtils.setField(controller, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(controller, "signedFileUrlService", signedFileUrlService);
        ReflectionTestUtils.setField(controller, "profileVisibilityService", new ProfileVisibilityService(profileRepo));
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void post_files_returns_url_for_valid_pdf() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "certificate.pdf", "application/pdf", pdfOfSize(1024));

        mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/api/v1/files/")));
    }

    @Test
    void post_files_returns_400_when_too_large() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "certificate.pdf", "application/pdf", pdfOfSize(6 * 1024 * 1024));

        mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void post_files_returns_400_when_content_is_not_an_allowed_type() throws Exception {
        byte[] peHeader = new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00};
        MockMultipartFile file = new MockMultipartFile(
                "file", "resume.pdf", "application/pdf", peHeader);

        mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isBadRequest());
    }

    @Test
    void post_files_returns_400_when_no_file_part() throws Exception {
        mockMvc.perform(multipart("/api/v1/files"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void get_files_returns_stored_content_with_pdf_content_type_when_signed() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "certificate.pdf", "application/pdf", pdfOfSize(512));
        String body = mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String rawUrl = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                .readTree(body).path("data").path("url").asText();
        String storedName = rawUrl.replaceFirst("^/api/v1/files/", "");
        String signedUrl = signedFileUrlService.createSignedUrl(storedName, 300);

        mockMvc.perform(get(signedUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(pdfOfSize(512)));
    }

    @Test
    void get_files_returns_400_when_stored_name_is_not_a_generated_uuid() throws Exception {
        String signedUrl = signedFileUrlService.createSignedUrl("not-a-uuid.pdf", 300);
        mockMvc.perform(get(signedUrl))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void get_files_returns_400_when_stored_name_escapes_the_upload_directory() throws Exception {
        mockMvc.perform(get("/api/v1/files/..%2F..%2Fetc%2Fpasswd"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void get_files_returns_400_when_file_does_not_exist() throws Exception {
        String missing = "00000000-0000-0000-0000-000000000000.pdf";
        String signedUrl = signedFileUrlService.createSignedUrl(missing, 300);
        mockMvc.perform(get(signedUrl))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void get_files_returns_403_when_jdbc_template_is_null_and_unsigned() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "certificate.pdf", "application/pdf", pdfOfSize(256));
        String body = mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String rawUrl = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                .readTree(body).path("data").path("url").asText();
        String storedName = rawUrl.replaceFirst("^/api/v1/files/", "");

        mockMvc.perform(get("/api/v1/files/" + storedName))
                .andExpect(status().isForbidden());

        String minioObj = UUID.randomUUID() + ".png";
        when(minioFileUploadService.getObject("/files/" + minioObj))
                .thenReturn(new ByteArrayInputStream(pngBytes()));
        mockMvc.perform(get("/api/v1/files/minio/" + minioObj))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_files_returns_403_when_filename_absent_from_all_tables() throws Exception {
        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);

        String localFile = UUID.randomUUID() + ".pdf";
        Files.write(uploadDir.resolve(localFile), pdfOfSize(128));
        String minioObj = UUID.randomUUID() + ".png";
        when(minioFileUploadService.getObject("/files/" + minioObj))
                .thenReturn(new ByteArrayInputStream(pngBytes()));

        securedMvc.perform(get("/api/v1/files/" + localFile))
                .andExpect(status().isForbidden());
        securedMvc.perform(get("/api/v1/files/minio/" + minioObj))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_files_does_not_match_sql_wildcards_in_stored_name() throws Exception {
        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        UUID ownerId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        when(profileRepo.findByUserId(ownerId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(ownerId).visibility(Visibility.PUBLIC).build()));

        String realCert = UUID.randomUUID() + ".pdf";
        jdbc.update("INSERT INTO certificates (id, user_id, name, file_url) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), ownerId, "Java Cert", "/api/v1/files/" + realCert);

        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);

        securedMvc.perform(get("/api/v1/files/{storedName}", "%.pdf")
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isForbidden());

        String underscoreMask = "____________________________________.pdf";
        securedMvc.perform(get("/api/v1/files/" + underscoreMask)
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_files_enforces_visibility_for_avatar_and_portfolio_media() throws Exception {
        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);

        UUID publicUserId = UUID.randomUUID();
        UUID privateUserId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();

        when(profileRepo.findByUserId(publicUserId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(publicUserId).visibility(Visibility.PUBLIC).build()));
        when(profileRepo.findByUserId(privateUserId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(privateUserId).visibility(Visibility.PRIVATE).build()));

        String publicAvatar = UUID.randomUUID() + ".png";
        String privateAvatar = UUID.randomUUID() + ".png";
        String visibleMedia = UUID.randomUUID() + ".png";
        String hiddenMedia = UUID.randomUUID() + ".png";

        jdbc.update("INSERT INTO candidate_profiles (user_id, avatar_url, visibility) VALUES (?, ?, ?)",
                publicUserId, "/api/v1/files/minio/" + publicAvatar, "PUBLIC");
        jdbc.update("INSERT INTO candidate_profiles (user_id, avatar_url, visibility) VALUES (?, ?, ?)",
                privateUserId, "/api/v1/files/minio/" + privateAvatar, "PRIVATE");

        UUID visibleProjectId = UUID.randomUUID();
        UUID hiddenProjectId = UUID.randomUUID();
        jdbc.update("INSERT INTO portfolio_projects (id, user_id, visible) VALUES (?, ?, ?)",
                visibleProjectId, publicUserId, true);
        jdbc.update("INSERT INTO portfolio_projects (id, user_id, visible) VALUES (?, ?, ?)",
                hiddenProjectId, publicUserId, false);
        jdbc.update("INSERT INTO portfolio_media (id, project_id, url) VALUES (?, ?, ?)",
                UUID.randomUUID(), visibleProjectId, "/api/v1/files/minio/" + visibleMedia);
        jdbc.update("INSERT INTO portfolio_media (id, project_id, url) VALUES (?, ?, ?)",
                UUID.randomUUID(), hiddenProjectId, "/api/v1/files/minio/" + hiddenMedia);

        when(minioFileUploadService.getObject("/files/" + publicAvatar))
                .thenAnswer(inv -> new ByteArrayInputStream(pngBytes()));
        when(minioFileUploadService.getObject("/files/" + privateAvatar))
                .thenAnswer(inv -> new ByteArrayInputStream(pngBytes()));
        when(minioFileUploadService.getObject("/files/" + visibleMedia))
                .thenAnswer(inv -> new ByteArrayInputStream(pngBytes()));
        when(minioFileUploadService.getObject("/files/" + hiddenMedia))
                .thenAnswer(inv -> new ByteArrayInputStream(pngBytes()));

        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);

        // PUBLIC avatar + visible portfolio media -> 200 when canViewProfile returns true
        securedMvc.perform(get("/api/v1/files/minio/" + publicAvatar)
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));

        securedMvc.perform(get("/api/v1/files/minio/" + visibleMedia)
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));

        // PRIVATE avatar -> 403 for other user, 200 for owner
        securedMvc.perform(get("/api/v1/files/minio/" + privateAvatar)
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isForbidden());

        securedMvc.perform(get("/api/v1/files/minio/" + privateAvatar)
                        .header("X-User-Id", privateUserId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk());

        // Hidden portfolio project media on PUBLIC profile -> 403 for other user, 200 for owner
        securedMvc.perform(get("/api/v1/files/minio/" + hiddenMedia)
                        .header("X-User-Id", viewerId.toString())
                        .header("X-User-Role", "HR"))
                .andExpect(status().isForbidden());

        securedMvc.perform(get("/api/v1/files/minio/" + hiddenMedia)
                        .header("X-User-Id", publicUserId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk());
    }

    @Test
    void sign_file_url_enforces_certificate_access_for_minio_images() throws Exception {
        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        UUID ownerId = UUID.randomUUID();
        UUID otherCandidateId = UUID.randomUUID();
        String certObject = UUID.randomUUID() + ".jpg";

        when(profileRepo.findByUserId(ownerId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(ownerId).visibility(Visibility.PRIVATE).build()));
        jdbc.update("INSERT INTO certificates (id, user_id, name, file_url) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), ownerId, "Cert Image", "/api/v1/files/minio/" + certObject);

        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);

        securedMvc.perform(get("/api/v1/files/sign")
                        .param("path", "/api/v1/files/minio/" + certObject)
                        .header("X-User-Id", otherCandidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden());

        securedMvc.perform(get("/api/v1/files/sign")
                        .param("path", "/api/v1/files/minio/" + certObject)
                        .header("X-User-Id", ownerId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.containsString("sig=")));
    }

    @Test
    void post_files_returns_signed_url_alongside_clean_url_for_immediate_preview() throws Exception {
        String storedName = "preview-" + UUID.randomUUID() + ".png";
        when(minioFileUploadService.store(any(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn("/api/v1/files/minio/" + storedName);
        when(minioFileUploadService.getObject("/files/" + storedName))
                .thenReturn(new ByteArrayInputStream(pngBytes()));

        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", pngBytes());
        String responseJson = mockMvc.perform(multipart("/api/v1/files").file(file).param("category", "avatar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("/api/v1/files/minio/" + storedName))
                .andExpect(jsonPath("$.data.signedUrl").value(org.hamcrest.Matchers.containsString("sig=")))
                .andReturn().getResponse().getContentAsString();

        String signedUrl = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                .readTree(responseJson).path("data").path("signedUrl").asText();

        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);
        securedMvc.perform(get(signedUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }

    @Test
    void cv_custom_avatar_in_header_json_allows_owner_sign_and_public_cv_but_blocks_strangers() throws Exception {
        JdbcTemplate jdbc = createH2ProfileJdbcTemplate();
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        UUID privateOwnerId = UUID.randomUUID();
        UUID publicOwnerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        String privateCvAvatar = "cv-priv-" + UUID.randomUUID() + ".png";
        String publicCvAvatar = "cv-pub-" + UUID.randomUUID() + ".png";
        String publicProfileAvatar = "prof-pub-" + UUID.randomUUID() + ".png";

        when(profileRepo.findByUserId(privateOwnerId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(privateOwnerId).visibility(Visibility.PRIVATE).build()));
        when(profileRepo.findByUserId(publicOwnerId)).thenReturn(Optional.of(
                CandidateProfile.builder().userId(publicOwnerId).visibility(Visibility.PUBLIC).build()));

        jdbc.update("INSERT INTO candidate_profiles (user_id, avatar_url, visibility) VALUES (?, ?, ?)",
                privateOwnerId, null, "PRIVATE");
        jdbc.update("INSERT INTO candidate_profiles (user_id, avatar_url, visibility) VALUES (?, ?, ?)",
                publicOwnerId, "/api/v1/files/minio/" + publicProfileAvatar, "PUBLIC");
        jdbc.update("INSERT INTO cvs (id, user_id, is_public, header_json) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), privateOwnerId, false, "{\"avatarUrl\":\"/api/v1/files/minio/" + privateCvAvatar + "\"}");
        jdbc.update("INSERT INTO cvs (id, user_id, is_public, header_json) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), publicOwnerId, true, "{\"avatarUrl\":\"/api/v1/files/minio/" + publicCvAvatar + "\"}");

        when(minioFileUploadService.getObject("/files/" + privateCvAvatar)).thenReturn(new ByteArrayInputStream(pngBytes()));
        when(minioFileUploadService.getObject("/files/" + publicCvAvatar)).thenReturn(new ByteArrayInputStream(pngBytes()));
        when(minioFileUploadService.getObject("/files/" + publicProfileAvatar)).thenReturn(new ByteArrayInputStream(pngBytes()));

        MockMvc securedMvc = buildMvcWithDb(jdbc, profileRepo);

        // Private CV custom avatar: anonymous and stranger -> 403; owner -> sign + 200
        securedMvc.perform(get("/api/v1/files/minio/" + privateCvAvatar)).andExpect(status().isForbidden());
        securedMvc.perform(get("/api/v1/files/minio/" + privateCvAvatar)
                        .header("X-User-Id", strangerId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden());

        String signJson = securedMvc.perform(get("/api/v1/files/sign")
                        .param("path", "/api/v1/files/minio/" + privateCvAvatar)
                        .header("X-User-Id", privateOwnerId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.containsString("sig=")))
                .andReturn().getResponse().getContentAsString();
        String signedCvAvatarUrl = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                .readTree(signJson).path("data").path("url").asText();
        securedMvc.perform(get(signedCvAvatarUrl)).andExpect(status().isOk());

        // PUBLIC profile avatar & PUBLIC CV avatar: anonymous <img> GET -> 200
        securedMvc.perform(get("/api/v1/files/minio/" + publicProfileAvatar)).andExpect(status().isOk());
        securedMvc.perform(get("/api/v1/files/minio/" + publicCvAvatar)).andExpect(status().isOk());
    }
}
