package com.example.profileservice.service;

import com.example.profileservice.dto.CVDto;
import com.example.profileservice.entity.CV;
import com.example.profileservice.entity.CVSection;
import com.example.profileservice.entity.SectionType;
import com.example.profileservice.exception.ConflictException;
import com.example.profileservice.exception.InvalidFileException;
import com.example.profileservice.exception.ResourceNotFoundException;
import com.example.profileservice.repository.CVRepository;
import com.example.profileservice.repository.CVSectionRepository;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CVServiceTest {

    @Mock
    private CVRepository cvRepository;
    @Mock
    private CVSectionRepository sectionRepository;
    @Mock
    private ProfileDataService profileDataService;
    @Mock
    private MinioFileUploadService minioFileUploadService;

    @TempDir
    Path tempDir;

    private CVService cvService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        cvService = new CVService(cvRepository, sectionRepository, profileDataService, minioFileUploadService);
        ReflectionTestUtils.setField(cvService, "publicBaseUrl", "http://localhost:5173");
        ReflectionTestUtils.setField(cvService, "uploadDir", tempDir.toString());
        userId = UUID.randomUUID();
    }

    @Test
    void createCV_enforcesMax5LimitWithConflictException() {
        when(cvRepository.countByUserId(userId)).thenReturn(5L);

        CVDto.CreateCVRequest request = CVDto.CreateCVRequest.builder()
                .title("CV thứ 6")
                .build();

        assertThatThrownBy(() -> cvService.createCV(userId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("5");
    }

    @Test
    void createCV_initializesAll7TopCvSectionsFromProfile() {
        when(cvRepository.countByUserId(userId)).thenReturn(0L);
        when(cvRepository.existsByPublicToken(anyString())).thenReturn(false);
        when(cvRepository.saveAndFlush(any(CV.class))).thenAnswer(inv -> {
            CV cv = inv.getArgument(0);
            cv.setId(UUID.randomUUID());
            return cv;
        });
        when(profileDataService.getAllEducationIds(userId)).thenReturn(List.of("edu-1"));
        when(profileDataService.getAllSkillIds(userId)).thenReturn(List.of("skill-1"));
        when(profileDataService.getAllInternshipIds(userId)).thenReturn(List.of());
        when(profileDataService.getAllCertificateIds(userId)).thenReturn(List.of());
        when(profileDataService.getAllProjectIds(userId)).thenReturn(List.of("proj-1"));
        when(profileDataService.getAllBadgeIds(userId)).thenReturn(List.of("badge-1"));
        when(sectionRepository.save(any(CVSection.class))).thenAnswer(inv -> {
            CVSection s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        CVDto created = cvService.createCV(userId, CVDto.CreateCVRequest.builder()
                .title("CV Java Developer")
                .targetPosition("Java Developer")
                .isPublic(true)
                .build());

        assertThat(created.getTitle()).isEqualTo("CV Java Developer");
        assertThat(created.isPublic()).isTrue();
        assertThat(created.getSections()).hasSize(7);
        assertThat(created.getSections().stream().map(CVDto.CVSectionDto::getSectionType))
                .containsExactly(
                        SectionType.SUMMARY,
                        SectionType.EDUCATION,
                        SectionType.SKILLS,
                        SectionType.INTERNSHIP,
                        SectionType.CERTIFICATES,
                        SectionType.PROJECTS,
                        SectionType.BADGES
                );
    }

    @Test
    void generatePDF_rendersTopCvLayoutAndFallsBackToLocalStorageWhenMinioUnavailable() throws Exception {
        UUID cvId = UUID.randomUUID();
        CV cv = CV.builder()
                .id(cvId)
                .userId(userId)
                .title("CV Lê Tuấn Cường")
                .targetPosition("Java Developer")
                .publicToken("tok123abc")
                .isPublic(true)
                .build();

        CVSection summarySec = CVSection.builder()
                .id(UUID.randomUUID()).cv(cv).sectionType(SectionType.SUMMARY).included(true).sortOrder(0).itemIds(List.of())
                .build();
        UUID skillId = UUID.randomUUID();
        CVSection skillSec = CVSection.builder()
                .id(UUID.randomUUID()).cv(cv).sectionType(SectionType.SKILLS).included(true).sortOrder(1).itemIds(List.of(skillId.toString()))
                .build();
        UUID eduId = UUID.randomUUID();
        CVSection eduSec = CVSection.builder()
                .id(UUID.randomUUID()).cv(cv).sectionType(SectionType.EDUCATION).included(true).sortOrder(2).itemIds(List.of(eduId.toString()))
                .build();
        UUID badgeId = UUID.randomUUID();
        CVSection badgeSec = CVSection.builder()
                .id(UUID.randomUUID()).cv(cv).sectionType(SectionType.BADGES).included(true).sortOrder(3).itemIds(List.of(badgeId.toString()))
                .build();
        cv.setSections(List.of(summarySec, skillSec, eduSec, badgeSec));

        when(cvRepository.findByIdAndUserId(cvId, userId)).thenReturn(Optional.of(cv));
        when(cvRepository.save(any(CV.class))).thenAnswer(inv -> inv.getArgument(0));
        when(profileDataService.getProfileHeader(userId)).thenReturn(CVDto.ProfileHeader.builder()
                .fullName("Lê Tuấn Cường")
                .email("cuong@example.com")
                .phone("0399149270")
                .dob("09/08/2003")
                .address("Thạch Thất - Hà Nội")
                .headline("Java Developer")
                .build());
        when(profileDataService.getSummary(userId)).thenReturn(CVDto.SummaryPreview.builder()
                .summary("Lập trình viên Java có 2 năm kinh nghiệm Spring Boot.")
                .build());
        when(profileDataService.getSkills(userId, List.of(skillId))).thenReturn(List.of(
                CVDto.SkillPreview.builder()
                        .skillId(skillId).skillName("Java Spring Boot").level("Nâng cao")
                        .verifiedScore((short) 85).verificationStatus("Đã xác thực")
                        .build()
        ));
        when(profileDataService.getEducation(userId, List.of(eduId))).thenReturn(List.of(
                CVDto.EducationPreview.builder()
                        .id(eduId).school("FPT University").major("Software Engineer")
                        .fromDate("09/2021").toDate("06/2025").gpa("3.60")
                        .build()
        ));
        when(profileDataService.getBadges(userId, List.of(badgeId))).thenReturn(List.of(
                CVDto.BadgePreview.builder()
                        .id(badgeId).code("IOC_COMPLETED").name("Hoàn thành IOC")
                        .description("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0")
                        .grantedAt("20/12/2026")
                        .build()
        ));
        when(minioFileUploadService.store(anyString(), any(), anyString()))
                .thenThrow(new InvalidFileException("MinIO down"));

        CVDto.GeneratePDFResponse resp = cvService.generatePDF(userId, cvId, "https://rikkei.example.com");

        assertThat(resp.getPublicUrl()).isEqualTo("https://rikkei.example.com/p/tok123abc");
        assertThat(resp.getPdfUrl()).isEqualTo("cvs/" + cvId + ".pdf");

        Path localPdf = tempDir.resolve("cvs").resolve(cvId + ".pdf");
        assertThat(Files.exists(localPdf)).isTrue();
        byte[] pdfBytes = Files.readAllBytes(localPdf);
        assertThat(pdfBytes).startsWith(new byte[]{0x25, 0x50, 0x44, 0x46}); // %PDF

        try (PdfDocument pdfDoc = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdfBytes)))) {
            String pageText = PdfTextExtractor.getTextFromPage(pdfDoc.getPage(1));
            assertThat(pageText).contains("Lê Tuấn Cường");
            assertThat(pageText).contains("Java Developer");
            assertThat(pageText).contains("Mục tiêu nghề nghiệp");
            assertThat(pageText).contains("Học vấn");
            assertThat(pageText).contains("Kỹ năng");
            assertThat(pageText).contains("Huy hiệu");
            assertThat(pageText).contains("Hoàn thành IOC");
            assertThat(pageText).contains("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0");
            assertThat(pageText).contains("Quét để xem CV PDF");
        }
    }

    @Test
    void getOrGeneratePublicPdfBytes_rejectsPrivateCv() {
        CV privateCv = CV.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .title("Private CV")
                .publicToken("privtok")
                .isPublic(false)
                .build();
        when(cvRepository.findByPublicTokenWithSections("privtok")).thenReturn(Optional.of(privateCv));

        assertThatThrownBy(() -> cvService.getOrGeneratePublicPdfBytes("privtok", null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getPublicCVPreviewOptional_includesHeaderAndAllIncludedSections() {
        UUID cvId = UUID.randomUUID();
        CV publicCv = CV.builder()
                .id(cvId).userId(userId).title("Public CV").publicToken("pubtok").isPublic(true).build();
        CVSection summarySec = CVSection.builder()
                .id(UUID.randomUUID()).cv(publicCv).sectionType(SectionType.SUMMARY).included(true).sortOrder(0).itemIds(List.of()).build();
        CVSection hiddenSec = CVSection.builder()
                .id(UUID.randomUUID()).cv(publicCv).sectionType(SectionType.CERTIFICATES).included(false).sortOrder(1).itemIds(List.of()).build();
        publicCv.setSections(List.of(summarySec, hiddenSec));

        when(cvRepository.findByPublicTokenWithSections("pubtok")).thenReturn(Optional.of(publicCv));
        when(profileDataService.getProfileHeader(userId)).thenReturn(CVDto.ProfileHeader.builder()
                .fullName("Nguyễn Văn A").email("a@rikkei.vn").build());
        when(profileDataService.getSummary(userId)).thenReturn(CVDto.SummaryPreview.builder()
                .summary("Mục tiêu nghề nghiệp rõ ràng").build());

        CVDto.CVPreviewResponse preview = cvService.getPublicCVPreviewOptional("pubtok").orElseThrow();
        assertThat(preview.getHeader().getFullName()).isEqualTo("Nguyễn Văn A");
        assertThat(preview.getSections()).hasSize(1);
        assertThat(preview.getSections().get(0).getSectionType()).isEqualTo(SectionType.SUMMARY);
    }

    @Test
    void getCVByPublicToken_rejectsNonPublicProfileAndMasksHeaderOverridePii() {
        var profileRepo = org.mockito.Mockito.mock(com.example.profileservice.repository.CandidateProfileRepository.class);
        ReflectionTestUtils.setField(cvService, "candidateProfileRepository", profileRepo);

        CV publicCv = CV.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .title("Public CV")
                .publicToken("pubtok")
                .isPublic(true)
                .pdfUrl("cvs/private.pdf")
                .headerOverride(CVDto.ProfileHeader.builder()
                        .fullName("Nguyễn Văn A")
                        .email("secret@rikkei.vn")
                        .phone("0912345678")
                        .dob("01/01/2000")
                        .address("Hà Nội")
                        .build())
                .build();
        when(cvRepository.findByPublicTokenWithSections("pubtok")).thenReturn(Optional.of(publicCv));

        var privateProfile = com.example.profileservice.entity.CandidateProfile.builder()
                .userId(userId)
                .visibility(com.example.profileservice.common.domain.Visibility.PRIVATE)
                .build();
        when(profileRepo.findByUserId(userId)).thenReturn(Optional.of(privateProfile));
        assertThat(cvService.getCVByPublicToken("pubtok")).isEmpty();

        privateProfile.setVisibility(com.example.profileservice.common.domain.Visibility.PUBLIC);
        CVDto dto = cvService.getCVByPublicToken("pubtok").orElseThrow();
        assertThat(dto.getPdfUrl()).isNull();
        assertThat(dto.getHeaderOverride().getEmail()).isEqualTo("sec***@rikkei.vn");
        assertThat(dto.getHeaderOverride().getPhone()).isEqualTo("091***8");
        assertThat(dto.getHeaderOverride().getDob()).isNull();
        assertThat(dto.getHeaderOverride().getAddress()).isNull();
    }

    @Test
    void getOrGeneratePublicPdfBytes_masksPiiAndUsesSeparatePublicCache() throws Exception {
        UUID cvId = UUID.randomUUID();
        CV cv = CV.builder()
                .id(cvId)
                .userId(userId)
                .title("CV Public Mask")
                .targetPosition("Backend Developer")
                .publicToken("pubpdf1")
                .isPublic(true)
                .pdfUrl("cvs/" + cvId + ".pdf")
                .build();
        cv.setSections(List.of());

        when(cvRepository.findByIdAndUserId(cvId, userId)).thenReturn(Optional.of(cv));
        when(cvRepository.findByPublicTokenWithSections("pubpdf1")).thenReturn(Optional.of(cv));
        when(cvRepository.save(any(CV.class))).thenAnswer(inv -> inv.getArgument(0));
        when(profileDataService.getProfileHeader(userId)).thenReturn(CVDto.ProfileHeader.builder()
                .fullName("Nguyễn Văn A")
                .email("candidate_secret@rikkei.vn")
                .phone("0912345678")
                .dob("15/05/2001")
                .address("123 Cầu Giấy")
                .headline("Backend Developer")
                .build());
        when(minioFileUploadService.store(anyString(), any(), anyString()))
                .thenThrow(new InvalidFileException("MinIO down"));
        when(minioFileUploadService.getObject(anyString())).thenThrow(new InvalidFileException("Not found"));

        byte[] privatePdf = cvService.getOrGeneratePrivatePdfBytes(userId, cvId, "https://rikkei.example.com");
        byte[] publicPdf = cvService.getOrGeneratePublicPdfBytes("pubpdf1", "https://rikkei.example.com");

        try (PdfDocument privDoc = new PdfDocument(new PdfReader(new ByteArrayInputStream(privatePdf)))) {
            String text = PdfTextExtractor.getTextFromPage(privDoc.getPage(1));
            assertThat(text).contains("candidate_secret@rikkei.vn");
            assertThat(text).contains("0912345678");
        }
        try (PdfDocument pubDoc = new PdfDocument(new PdfReader(new ByteArrayInputStream(publicPdf)))) {
            String text = PdfTextExtractor.getTextFromPage(pubDoc.getPage(1));
            assertThat(text).doesNotContain("candidate_secret@rikkei.vn");
            assertThat(text).doesNotContain("0912345678");
            assertThat(text).doesNotContain("123 Cầu Giấy");
            assertThat(text).contains("can***@rikkei.vn");
            assertThat(text).contains("091***8");
        }
    }
}
