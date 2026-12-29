package com.example.profileservice.service;

import com.example.profileservice.dto.CVDto;
import com.example.profileservice.entity.CV;
import com.example.profileservice.entity.CVSection;
import com.example.profileservice.entity.SectionType;
import com.example.profileservice.exception.ConflictException;
import com.example.profileservice.exception.ResourceNotFoundException;
import com.example.profileservice.repository.CVRepository;
import com.example.profileservice.repository.CVSectionRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.events.Event;
import com.itextpdf.kernel.events.IEventHandler;
import com.itextpdf.kernel.events.PdfDocumentEvent;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfPage;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.property.BorderRadius;
import com.itextpdf.layout.property.HorizontalAlignment;
import com.itextpdf.layout.property.TextAlignment;
import com.itextpdf.layout.property.UnitValue;
import com.itextpdf.layout.property.VerticalAlignment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CVService {

    private final CVRepository cvRepository;
    private final CVSectionRepository sectionRepository;
    private final ProfileDataService profileDataService;
    private final MinioFileUploadService minioFileUploadService;

    @Value("${app.public-base-url:http://localhost:5173}")
    private String publicBaseUrl;

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    @Autowired(required = false)
    private com.example.profileservice.repository.CandidateProfileRepository candidateProfileRepository;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    private FileOwnershipService fileOwnershipService;

    private static final int MAX_CVS_PER_USER = 5;
    private static final SectionType[] VALID_SECTION_TYPES = SectionType.values();
    private static final Set<SectionType> LEFT_COLUMN_SECTIONS = EnumSet.of(SectionType.EDUCATION, SectionType.SKILLS);

    // TopCV warm dark-brown palette matching reference template
    private static final float PAGE_WIDTH = PageSize.A4.getWidth();   // ~595.28pt
    private static final float SIDEBAR_WIDTH = 202f;                  // ~34% of A4
    private static final float MAIN_WIDTH = PAGE_WIDTH - SIDEBAR_WIDTH;
    private static final float SIDEBAR_CONTENT_WIDTH = SIDEBAR_WIDTH - 32f; // 170pt
    private static final float MAIN_CONTENT_WIDTH = MAIN_WIDTH - 42f;       // ~351pt
    private static final DeviceRgb COLOR_SIDEBAR_BG = new DeviceRgb(70, 53, 50);       // #463532
    private static final DeviceRgb COLOR_SIDEBAR_PILL = new DeviceRgb(99, 77, 74);     // #634D4A
    private static final DeviceRgb COLOR_SIDEBAR_LINE = new DeviceRgb(125, 100, 96);   // #7D6460
    private static final DeviceRgb COLOR_SIDEBAR_TEXT = new DeviceRgb(245, 240, 239);  // #F5F0EF
    private static final DeviceRgb COLOR_SIDEBAR_MUTED = new DeviceRgb(218, 206, 203); // #DACECB
    private static final DeviceRgb COLOR_MAIN_PILL = new DeviceRgb(85, 64, 62);        // #55403E
    private static final DeviceRgb COLOR_MAIN_TEXT = new DeviceRgb(34, 34, 34);        // #222222
    private static final DeviceRgb COLOR_MAIN_MUTED = new DeviceRgb(95, 95, 95);       // #5F5F5F
    private static final DeviceRgb COLOR_VERIFIED_GREEN = new DeviceRgb(16, 185, 129); // #10B981
    private static final DeviceRgb COLOR_WHITE = new DeviceRgb(255, 255, 255);

    @Transactional(readOnly = true)
    public List<CVDto> getMyCVs(UUID userId) {
        return cvRepository.findByUserIdWithSectionsOrderByCreatedAtDesc(userId).stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public CVDto getMyCV(UUID userId, UUID cvId) {
        CV cv = findCvOwnedByUser(cvId, userId);
        return toDto(cv);
    }

    @Transactional(readOnly = true)
    public CV getCVEntity(UUID userId, UUID cvId) {
        return findCvOwnedByUser(cvId, userId);
    }

    private CV findCvOwnedByUser(UUID cvId, UUID userId) {
        return cvRepository.findByIdAndUserId(cvId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy CV"));
    }

    @Transactional(readOnly = true)
    public boolean existsByPublicToken(String publicToken) {
        return cvRepository.existsByPublicToken(publicToken);
    }

    @Transactional(readOnly = true)
    public Optional<CVDto> getCVByPublicToken(String publicToken) {
        return cvRepository.findByPublicTokenWithSections(publicToken)
                .filter(CV::isPublic)
                .filter(cv -> isProfilePublic(cv.getUserId()))
                .map(this::toPublicDto);
    }

    @Transactional(readOnly = true)
    public Optional<CVDto.CVPreviewResponse> getPublicCVPreviewOptional(String publicToken) {
        return cvRepository.findByPublicTokenWithSections(publicToken)
                .filter(CV::isPublic)
                .filter(cv -> isProfilePublic(cv.getUserId()))
                .map(this::buildPublicPreviewResponse);
    }

    private boolean isProfilePublic(UUID userId) {
        if (candidateProfileRepository == null || userId == null) {
            return true;
        }
        return candidateProfileRepository.findByUserId(userId)
                .map(p -> p.getVisibility() == com.example.profileservice.common.domain.Visibility.PUBLIC)
                .orElse(false);
    }

    private CVDto.ProfileHeader maskHeaderPii(CVDto.ProfileHeader header) {
        if (header == null) {
            return null;
        }
        return CVDto.ProfileHeader.builder()
                .fullName(header.getFullName())
                .avatarUrl(header.getAvatarUrl())
                .email(maskEmailValue(header.getEmail()))
                .phone(maskPhoneValue(header.getPhone()))
                .address(null)
                .dob(null)
                .gender(header.getGender())
                .headline(header.getHeadline())
                .program(header.getProgram())
                .classCode(header.getClassCode())
                .courseName(header.getCourseName())
                .githubUrl(header.getGithubUrl())
                .portfolioUrl(header.getPortfolioUrl())
                .build();
    }

    private String maskEmailValue(String email) {
        if (!hasText(email) || !email.contains("@")) return null;
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domain = email.substring(at);
        String prefix = local.length() <= 3 ? "" : local.substring(0, 3);
        return prefix + "***" + domain;
    }

    private String maskPhoneValue(String phone) {
        if (!hasText(phone) || phone.length() < 4) return null;
        return phone.substring(0, 3) + "***" + phone.charAt(phone.length() - 1);
    }

    private CVDto.CVPreviewResponse buildPublicPreviewResponse(CV cv) {
        List<CVSection> sortedSections = cv.getSections().stream()
                .sorted(Comparator.comparingInt(CVSection::getSortOrder))
                .collect(Collectors.toList());

        List<CVDto.SectionPreviewData> previewSections = sortedSections.stream()
                .filter(CVSection::isIncluded)
                .map(this::buildSectionPreview)
                .collect(Collectors.toList());

        CVDto.CVPreviewResponse response = new CVDto.CVPreviewResponse();
        response.setTitle(cv.getTitle());
        response.setTargetPosition(cv.getTargetPosition());
        response.setTemplate(cv.getTemplate());
        response.setPublicToken(cv.getPublicToken());
        response.setPublic(cv.isPublic());
        response.setHeader(maskHeaderPii(resolveProfileHeader(cv)));
        response.setSections(previewSections);
        return response;
    }

    @Transactional(readOnly = true)
    public boolean canAccessCVPdf(UUID userId, UUID cvId) {
        return cvRepository.findById(cvId)
                .map(cv -> userId != null && cv.getUserId().equals(userId))
                .orElse(false);
    }

    @Transactional
    public CVDto createCV(UUID userId, CVDto.CreateCVRequest request) {
        long count = cvRepository.countByUserId(userId);
        if (count >= MAX_CVS_PER_USER) {
            throw new ConflictException("Tối đa " + MAX_CVS_PER_USER + " CV mỗi người dùng");
        }

        CV cv = new CV();
        cv.setUserId(userId);
        cv.setTitle(request.getTitle());
        cv.setTargetPosition(request.getTargetPosition());
        cv.setTemplate(request.getTemplate() != null && !request.getTemplate().isBlank()
                ? request.getTemplate() : "RIKKEI_STANDARD");
        if (request.getIsPublic() != null) {
            cv.setPublic(request.getIsPublic());
        }
        cv.setPublicToken(generateUniquePublicToken());

        try {
            cv = cvRepository.saveAndFlush(cv);
        } catch (DataIntegrityViolationException e) {
            long newCount = cvRepository.countByUserId(userId);
            if (newCount >= MAX_CVS_PER_USER) {
                throw new ConflictException("Tối đa " + MAX_CVS_PER_USER + " CV mỗi người dùng");
            }
            throw e;
        }

        // Auto-initialize default TopCV sections populated from live profile data
        List<CVSection> defaultSections = createDefaultSections(cv, userId);
        cv.setSections(defaultSections);

        return toDto(cv);
    }

    private List<CVSection> createDefaultSections(CV cv, UUID userId) {
        List<CVSection> sections = new ArrayList<>();
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.SUMMARY)
                .itemIds(List.of())
                .included(true)
                .sortOrder(0)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.EDUCATION)
                .itemIds(profileDataService.getAllEducationIds(userId))
                .included(true)
                .sortOrder(1)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.SKILLS)
                .itemIds(profileDataService.getAllSkillIds(userId))
                .included(true)
                .sortOrder(2)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.INTERNSHIP)
                .itemIds(profileDataService.getAllInternshipIds(userId))
                .included(true)
                .sortOrder(3)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.CERTIFICATES)
                .itemIds(profileDataService.getAllCertificateIds(userId))
                .included(true)
                .sortOrder(4)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.PROJECTS)
                .itemIds(profileDataService.getAllProjectIds(userId))
                .included(true)
                .sortOrder(5)
                .build()));
        sections.add(sectionRepository.save(CVSection.builder()
                .cv(cv)
                .sectionType(SectionType.BADGES)
                .itemIds(profileDataService.getAllBadgeIds(userId))
                .included(true)
                .sortOrder(6)
                .build()));
        return sections;
    }

    @Transactional
    public CVDto updateCV(UUID userId, UUID cvId, CVDto.UpdateCVRequest request) {
        CV cv = findCvOwnedByUser(cvId, userId);
        if (request.getTitle() != null) cv.setTitle(request.getTitle());
        if (request.getTargetPosition() != null) cv.setTargetPosition(request.getTargetPosition());
        if (request.getTemplate() != null) cv.setTemplate(request.getTemplate());
        if (request.getIsPublic() != null) cv.setPublic(request.getIsPublic());
        if (Boolean.TRUE.equals(request.getClearHeaderOverride())) {
            cv.setHeaderOverride(null);
        } else if (request.getHeaderOverride() != null) {
            if (fileOwnershipService != null && request.getHeaderOverride().getAvatarUrl() != null) {
                fileOwnershipService.assertCanReferenceFileUrl(userId, request.getHeaderOverride().getAvatarUrl());
            }
            cv.setHeaderOverride(request.getHeaderOverride());
        }
        cv.setPdfUrl(null);
        cv = cvRepository.save(cv);
        deleteStoredPublicPdfAfterCommit(cv.getId());
        return toDto(cv);
    }

    @Transactional
    public void deleteCV(UUID userId, UUID cvId) {
        CV cv = findCvOwnedByUser(cvId, userId);
        UUID deletedCvId = cv.getId();
        String existingPdfUrl = cv.getPdfUrl();
        cvRepository.delete(cv);
        runAfterCommit(() -> {
            deleteStoredPdf(deletedCvId, existingPdfUrl);
            deleteStoredPublicPdf(deletedCvId);
        });
    }

    @Transactional
    public CVDto.CVSectionDto updateCVSection(UUID userId, UUID cvId, CVDto.UpdateCVSectionRequest request) {
        CV cv = findCvOwnedByUser(cvId, userId);
        if (!Arrays.asList(VALID_SECTION_TYPES).contains(request.getSectionType())) {
            throw new IllegalArgumentException("Loại section không hợp lệ");
        }

        CVSection section = sectionRepository.findByCvIdAndSectionType(cvId, request.getSectionType())
                .orElseGet(() -> {
                    CVSection s = new CVSection();
                    s.setCv(cv);
                    s.setSectionType(request.getSectionType());
                    int maxOrder = sectionRepository.findMaxSortOrderByCvId(cvId).orElse(-1);
                    s.setSortOrder(maxOrder + 1);
                    return s;
                });

        if (request.getItemIds() != null) {
            section.setItemIds(request.getItemIds());
        }
        if (request.getIncluded() != null) section.setIncluded(request.getIncluded());
        if (request.getSortOrder() != null) section.setSortOrder(request.getSortOrder());
        section = sectionRepository.save(section);

        cv.setPdfUrl(null);
        cvRepository.save(cv);
        deleteStoredPublicPdfAfterCommit(cv.getId());

        return toSectionDto(section);
    }

    @Transactional
    public void deleteCVSection(UUID userId, UUID cvId, SectionType sectionType) {
        CV cv = findCvOwnedByUser(cvId, userId);
        sectionRepository.deleteByCvIdAndSectionType(cvId, sectionType);
        cv.setPdfUrl(null);
        cvRepository.save(cv);
        deleteStoredPublicPdfAfterCommit(cv.getId());
    }

    @Transactional
    public void reorderCVSections(UUID userId, UUID cvId, CVDto.ReorderCVSectionsRequest request) {
        CV cv = findCvOwnedByUser(cvId, userId);
        List<CVSection> sections = sectionRepository.findByCvIdOrderBySortOrderAsc(cvId);
        List<UUID> sectionIds = sections.stream().map(CVSection::getId).collect(Collectors.toList());

        List<UUID> req = request.getSectionIds();
        Set<UUID> reqSet = new HashSet<>(req);

        if (req.size() != reqSet.size() || !reqSet.equals(new HashSet<>(sectionIds))) {
            throw new IllegalArgumentException("Danh sách section không hợp lệ");
        }
        for (int i = 0; i < req.size(); i++) {
            UUID id = req.get(i);
            CVSection section = sections.stream().filter(s -> s.getId().equals(id)).findFirst().orElse(null);
            if (section != null) {
                section.setSortOrder(i);
                sectionRepository.save(section);
            }
        }
        cv.setPdfUrl(null);
        cvRepository.save(cv);
        deleteStoredPublicPdfAfterCommit(cv.getId());
    }

    private String generateUniquePublicToken() {
        String token;
        do {
            token = UUID.randomUUID().toString().replace("-", "").substring(0, 32);
        } while (cvRepository.existsByPublicToken(token));
        return token;
    }

    private CVDto toDto(CV cv) {
        CVDto dto = new CVDto();
        dto.setId(cv.getId());
        dto.setTitle(cv.getTitle());
        dto.setTargetPosition(cv.getTargetPosition());
        dto.setTemplate(cv.getTemplate());
        dto.setPublicToken(cv.getPublicToken());
        dto.setPublic(cv.isPublic());
        dto.setPdfUrl(cv.getPdfUrl());
        dto.setHeaderOverride(cv.getHeaderOverride());
        dto.setCreatedAt(cv.getCreatedAt());
        dto.setUpdatedAt(cv.getUpdatedAt());
        List<CVSection> sections = cv.getSections() != null ? cv.getSections() : List.of();
        dto.setSections(sections.stream()
                .sorted(Comparator.comparingInt(CVSection::getSortOrder))
                .map(this::toSectionDto)
                .collect(Collectors.toList()));
        return dto;
    }

    private CVDto toPublicDto(CV cv) {
        CVDto dto = toDto(cv);
        dto.setPdfUrl(null);
        dto.setHeaderOverride(maskHeaderPii(cv.getHeaderOverride()));
        return dto;
    }

    public CVDto.CVSectionDto toSectionDto(CVSection section) {
        CVDto.CVSectionDto dto = new CVDto.CVSectionDto();
        dto.setId(section.getId());
        dto.setSectionType(section.getSectionType());
        dto.setItemIds(section.getItemIds());
        dto.setIncluded(section.isIncluded());
        dto.setSortOrder(section.getSortOrder());
        return dto;
    }

    @Transactional(readOnly = true)
    public CVDto.CVPreviewResponse getCVPreview(UUID userId, UUID cvId) {
        CV cv = findCvOwnedByUser(cvId, userId);

        List<CVSection> sortedSections = cv.getSections().stream()
                .sorted(Comparator.comparingInt(CVSection::getSortOrder))
                .collect(Collectors.toList());

        List<CVDto.SectionPreviewData> previewSections = sortedSections.stream()
                .filter(CVSection::isIncluded)
                .map(this::buildSectionPreview)
                .collect(Collectors.toList());

        CVDto.ProfileHeader header = resolveProfileHeader(cv);

        CVDto.CVPreviewResponse response = new CVDto.CVPreviewResponse();
        response.setId(cv.getId());
        response.setTitle(cv.getTitle());
        response.setTargetPosition(cv.getTargetPosition());
        response.setTemplate(cv.getTemplate());
        response.setPublicToken(cv.getPublicToken());
        response.setPublic(cv.isPublic());
        response.setSections(previewSections);
        response.setHeader(header);
        return response;
    }

    private CVDto.ProfileHeader resolveProfileHeader(CV cv) {
        CVDto.ProfileHeader header = buildProfileHeader(cv.getUserId());
        if (cv.getHeaderOverride() != null && cv.getHeaderOverride().getAvatarUrl() != null) {
            header.setAvatarUrl(cv.getHeaderOverride().getAvatarUrl());
        }
        return header;
    }

    private CVDto.ProfileHeader buildProfileHeader(UUID userId) {
        return profileDataService.getProfileHeader(userId);
    }

    private List<UUID> parseItemIds(List<String> itemIds) {
        if (itemIds == null) return List.of();
        return itemIds.stream()
                .filter(id -> {
                    try {
                        UUID.fromString(id);
                        return true;
                    } catch (IllegalArgumentException e) {
                        return false;
                    }
                })
                .map(UUID::fromString)
                .collect(Collectors.toList());
    }

    private CVDto.SectionPreviewData buildSectionPreview(CVSection section) {
        UUID userId = section.getCv().getUserId();
        List<UUID> uuidItemIds = parseItemIds(section.getItemIds());
        Object data = switch (section.getSectionType()) {
            case SUMMARY -> profileDataService.getSummary(userId);
            case SKILLS -> profileDataService.getSkills(userId, uuidItemIds);
            case EDUCATION -> profileDataService.getEducation(userId, uuidItemIds);
            case PROJECTS -> profileDataService.getProjects(userId, uuidItemIds);
            case CERTIFICATES -> profileDataService.getCertificates(userId, uuidItemIds);
            case INTERNSHIP -> profileDataService.getInternships(userId, uuidItemIds);
            case BADGES -> profileDataService.getBadges(userId, uuidItemIds);
        };

        CVDto.SectionPreviewData preview = new CVDto.SectionPreviewData();
        preview.setSectionType(section.getSectionType());
        preview.setIncluded(section.isIncluded());
        preview.setSortOrder(section.getSortOrder());
        preview.setData(data);
        return preview;
    }

    private record PdfRenderSnapshot(
            UUID cvId,
            String title,
            String targetPosition,
            String publicToken,
            String existingPdfUrl,
            CVDto.ProfileHeader header,
            List<CVDto.SectionPreviewData> leftSections,
            List<CVDto.SectionPreviewData> rightSections
    ) {}

    private <T> T executeInTx(boolean readOnly, java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void deleteStoredPublicPdfAfterCommit(UUID cvId) {
        runAfterCommit(() -> deleteStoredPublicPdf(cvId));
    }

    private PdfRenderSnapshot buildPdfRenderSnapshot(CV cv, boolean maskPii) {
        CVDto.ProfileHeader header = resolveProfileHeader(cv);
        if (maskPii) {
            header = maskHeaderPii(header);
        }
        List<CVSection> includedSections = (cv.getSections() != null ? cv.getSections() : List.<CVSection>of())
                .stream()
                .filter(CVSection::isIncluded)
                .sorted(Comparator.comparingInt(CVSection::getSortOrder))
                .toList();

        List<CVDto.SectionPreviewData> leftSections = includedSections.stream()
                .filter(s -> LEFT_COLUMN_SECTIONS.contains(s.getSectionType()))
                .map(this::buildSectionPreview)
                .toList();
        List<CVDto.SectionPreviewData> rightSections = includedSections.stream()
                .filter(s -> !LEFT_COLUMN_SECTIONS.contains(s.getSectionType()))
                .map(this::buildSectionPreview)
                .toList();

        return new PdfRenderSnapshot(
                cv.getId(),
                cv.getTitle(),
                cv.getTargetPosition(),
                cv.getPublicToken(),
                cv.getPdfUrl(),
                header,
                leftSections,
                rightSections
        );
    }

    public CVDto.GeneratePDFResponse generatePDF(UUID userId, UUID cvId) throws IOException {
        return generatePDF(userId, cvId, null);
    }

    public CVDto.GeneratePDFResponse generatePDF(UUID userId, UUID cvId, String baseUrlOverride) throws IOException {
        PdfRenderSnapshot snapshot = executeInTx(true, () -> {
            CV cv = findCvOwnedByUser(cvId, userId);
            return buildPdfRenderSnapshot(cv, false);
        });
        String effectiveBase = resolvePublicBaseUrl(baseUrlOverride);
        String publicUrl = effectiveBase + "/p/" + snapshot.publicToken();

        byte[] pdfBytes = renderTopCvPdfBytes(snapshot, publicUrl);
        String objectName = storePdfBytes(snapshot.cvId(), pdfBytes);
        deleteStoredPublicPdf(snapshot.cvId());

        executeInTx(false, () -> {
            CV cv = findCvOwnedByUser(cvId, userId);
            cv.setPdfUrl(objectName);
            cvRepository.save(cv);
            return null;
        });

        return CVDto.GeneratePDFResponse.builder()
                .cvId(snapshot.cvId())
                .pdfUrl(objectName)
                .publicUrl(publicUrl)
                .build();
    }

    public byte[] getOrGeneratePrivatePdfBytes(UUID userId, UUID cvId, String baseUrlOverride) throws IOException {
        PdfRenderSnapshot snapshot = executeInTx(true, () -> {
            CV cv = findCvOwnedByUser(cvId, userId);
            return buildPdfRenderSnapshot(cv, false);
        });
        byte[] existing = loadStoredPdfBytes(snapshot.cvId(), snapshot.existingPdfUrl());
        if (existing != null) {
            return existing;
        }
        String publicUrl = resolvePublicBaseUrl(baseUrlOverride) + "/p/" + snapshot.publicToken();
        byte[] generated = renderTopCvPdfBytes(snapshot, publicUrl);
        String objectName = storePdfBytes(snapshot.cvId(), generated);
        executeInTx(false, () -> {
            CV cv = findCvOwnedByUser(cvId, userId);
            cv.setPdfUrl(objectName);
            cvRepository.save(cv);
            return null;
        });
        return generated;
    }

    public byte[] getOrGeneratePublicPdfBytes(String publicToken, String baseUrlOverride) throws IOException {
        PdfRenderSnapshot snapshot = executeInTx(true, () -> {
            CV cv = cvRepository.findByPublicTokenWithSections(publicToken)
                    .filter(CV::isPublic)
                    .filter(found -> isProfilePublic(found.getUserId()))
                    .orElseThrow(() -> new ResourceNotFoundException("CV không tồn tại hoặc không công khai"));
            return buildPdfRenderSnapshot(cv, true);
        });
        byte[] existing = loadStoredPublicPdfBytes(snapshot.cvId());
        if (existing != null) {
            return existing;
        }
        String publicUrl = resolvePublicBaseUrl(baseUrlOverride) + "/p/" + snapshot.publicToken();
        byte[] generated = renderTopCvPdfBytes(snapshot, publicUrl);
        storePublicPdfBytes(snapshot.cvId(), generated);
        return generated;
    }

    private String resolvePublicBaseUrl(String override) {
        if (override != null && !override.isBlank()) {
            String trimmed = override.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
            }
        }
        String fallback = (publicBaseUrl != null && !publicBaseUrl.isBlank()) ? publicBaseUrl.trim() : "http://localhost:5173";
        return fallback.endsWith("/") ? fallback.substring(0, fallback.length() - 1) : fallback;
    }

    private String storePdfBytes(UUID cvId, byte[] pdfBytes) throws IOException {
        String objectName = "cvs/" + cvId + ".pdf";
        try {
            minioFileUploadService.store(objectName, new ByteArrayInputStream(pdfBytes), "application/pdf");
            return objectName;
        } catch (Exception minioEx) {
            log.warn("MinIO unavailable while storing CV PDF {}, falling back to local storage: {}", cvId, minioEx.getMessage());
            Path localPath = resolveLocalPdfPath(cvId);
            Files.createDirectories(localPath.getParent());
            Files.write(localPath, pdfBytes);
            return objectName;
        }
    }

    private byte[] loadStoredPdfBytes(UUID cvId, String pdfUrl) {
        if (pdfUrl != null && !pdfUrl.isBlank()) {
            try (InputStream is = minioFileUploadService.getObject(pdfUrl)) {
                return is.readAllBytes();
            } catch (Exception ignored) {
                // Fall back to local disk
            }
        }
        Path localPath = resolveLocalPdfPath(cvId);
        if (Files.exists(localPath)) {
            try {
                return Files.readAllBytes(localPath);
            } catch (IOException e) {
                log.warn("Failed reading local CV PDF {}: {}", localPath, e.getMessage());
            }
        }
        return null;
    }

    private void deleteStoredPdf(UUID cvId, String pdfUrl) {
        if (pdfUrl != null && !pdfUrl.isBlank()) {
            try {
                minioFileUploadService.delete(pdfUrl);
            } catch (Exception e) {
                log.debug("Could not delete PDF from MinIO {}: {}", pdfUrl, e.getMessage());
            }
        }
        try {
            Files.deleteIfExists(resolveLocalPdfPath(cvId));
        } catch (IOException e) {
            log.debug("Could not delete local PDF for CV {}: {}", cvId, e.getMessage());
        }
    }

    private Path resolveLocalPdfPath(UUID cvId) {
        Path root = Paths.get(uploadDir != null && !uploadDir.isBlank() ? uploadDir : "uploads")
                .toAbsolutePath()
                .normalize();
        return root.resolve("cvs").resolve(cvId + ".pdf");
    }

    private Path resolveLocalPublicPdfPath(UUID cvId) {
        Path root = Paths.get(uploadDir != null && !uploadDir.isBlank() ? uploadDir : "uploads")
                .toAbsolutePath()
                .normalize();
        return root.resolve("cvs").resolve(cvId + "-public.pdf");
    }

    private String storePublicPdfBytes(UUID cvId, byte[] pdfBytes) throws IOException {
        String objectName = "cvs/" + cvId + "-public.pdf";
        try {
            minioFileUploadService.store(objectName, new ByteArrayInputStream(pdfBytes), "application/pdf");
            return objectName;
        } catch (Exception minioEx) {
            log.warn("MinIO unavailable while storing public CV PDF {}, falling back to local storage: {}", cvId, minioEx.getMessage());
            Path localPath = resolveLocalPublicPdfPath(cvId);
            Files.createDirectories(localPath.getParent());
            Files.write(localPath, pdfBytes);
            return objectName;
        }
    }

    private byte[] loadStoredPublicPdfBytes(UUID cvId) {
        String objectName = "cvs/" + cvId + "-public.pdf";
        try (InputStream is = minioFileUploadService.getObject(objectName)) {
            return is.readAllBytes();
        } catch (Exception ignored) {
            // Fall back to local disk
        }
        Path localPath = resolveLocalPublicPdfPath(cvId);
        if (Files.exists(localPath)) {
            try {
                return Files.readAllBytes(localPath);
            } catch (IOException e) {
                log.warn("Failed reading local public CV PDF {}: {}", localPath, e.getMessage());
            }
        }
        return null;
    }

    private void deleteStoredPublicPdf(UUID cvId) {
        try {
            minioFileUploadService.delete("cvs/" + cvId + "-public.pdf");
        } catch (Exception e) {
            log.debug("Could not delete public PDF from MinIO for CV {}: {}", cvId, e.getMessage());
        }
        try {
            Files.deleteIfExists(resolveLocalPublicPdfPath(cvId));
        } catch (IOException e) {
            log.debug("Could not delete local public PDF for CV {}: {}", cvId, e.getMessage());
        }
    }

    // ==================== TopCV PDF Rendering ====================

    private byte[] renderTopCvPdfBytes(PdfRenderSnapshot snapshot, String publicUrl) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = new PdfWriter(baos);
        PdfDocument pdfDoc = new PdfDocument(writer);
        pdfDoc.setDefaultPageSize(PageSize.A4);

        // Paint left dark-brown TopCV sidebar across the full height of every page
        pdfDoc.addEventHandler(PdfDocumentEvent.START_PAGE, new SidebarBackgroundHandler());

        Document document = new Document(pdfDoc, PageSize.A4);
        // Reserve bottom margin 92pt so right-column text never overlaps QR code footer
        document.setMargins(22f, 0f, 92f, 0f);

        PdfFont regularFont = loadFont("fonts/DejaVuSans.ttf", "fonts/NotoSans-Vietnamese.ttf");
        PdfFont boldFont = loadFont("fonts/DejaVuSans-Bold.ttf", "fonts/NotoSans-Vietnamese.ttf");
        document.setFont(regularFont);

        CVDto.ProfileHeader header = snapshot.header();
        List<CVDto.SectionPreviewData> leftSections = snapshot.leftSections();
        List<CVDto.SectionPreviewData> rightSections = snapshot.rightSections();

        Table layoutTable = new Table(new UnitValue[]{
                UnitValue.createPointValue(SIDEBAR_WIDTH),
                UnitValue.createPointValue(MAIN_WIDTH)
        });
        layoutTable.setWidth(UnitValue.createPointValue(PAGE_WIDTH));
        layoutTable.setMargin(0);

        Cell leftCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPaddingTop(0f)
                .setPaddingBottom(8f)
                .setPaddingLeft(16f)
                .setPaddingRight(16f)
                .setVerticalAlignment(VerticalAlignment.TOP);

        populateLeftSidebar(leftCell, snapshot.title(), snapshot.targetPosition(), header, leftSections, regularFont, boldFont);

        Cell rightCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPaddingTop(0f)
                .setPaddingBottom(8f)
                .setPaddingLeft(20f)
                .setPaddingRight(22f)
                .setVerticalAlignment(VerticalAlignment.TOP);

        populateRightMainColumn(rightCell, rightSections, regularFont, boldFont);

        layoutTable.addCell(leftCell);
        layoutTable.addCell(rightCell);
        document.add(layoutTable);

        addQRCodeToDocument(document, pdfDoc, publicUrl, regularFont, boldFont);

        document.close();
        return baos.toByteArray();
    }

    private PdfFont loadFont(String primaryClasspath, String fallbackClasspath) {
        try (InputStream is = new ClassPathResource(primaryClasspath).getInputStream()) {
            return PdfFontFactory.createFont(is.readAllBytes(), PdfEncodings.IDENTITY_H, true);
        } catch (IOException primaryEx) {
            try (InputStream is = new ClassPathResource(fallbackClasspath).getInputStream()) {
                return PdfFontFactory.createFont(is.readAllBytes(), PdfEncodings.IDENTITY_H, true);
            } catch (IOException fallbackEx) {
                throw new IllegalStateException("Required Vietnamese font not available in classpath.", fallbackEx);
            }
        }
    }

    private void populateLeftSidebar(
            Cell leftCell,
            String cvTitle,
            String targetPosition,
            CVDto.ProfileHeader header,
            List<CVDto.SectionPreviewData> leftSections,
            PdfFont regularFont,
            PdfFont boldFont
    ) {
        // Circular Avatar
        byte[] circularAvatar = buildCircularAvatarPng(header != null ? header.getAvatarUrl() : null, header != null ? header.getFullName() : cvTitle);
        if (circularAvatar != null) {
            Image avatarImg = new Image(ImageDataFactory.create(circularAvatar))
                    .setWidth(84f)
                    .setHeight(84f)
                    .setHorizontalAlignment(HorizontalAlignment.CENTER)
                    .setMarginBottom(10f);
            leftCell.add(avatarImg);
        }

        // Candidate Name
        String displayName = (header != null && hasText(header.getFullName())) ? header.getFullName() : cvTitle;
        leftCell.add(new Paragraph(displayName)
                .setFont(boldFont)
                .setFontSize(14f)
                .setFontColor(COLOR_WHITE)
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(3f));

        // Position / Headline
        String roleTitle = hasText(targetPosition) ? targetPosition : (header != null ? header.getHeadline() : null);
        if (hasText(roleTitle)) {
            leftCell.add(new Paragraph(roleTitle)
                    .setFont(regularFont)
                    .setFontSize(9.5f)
                    .setFontColor(COLOR_SIDEBAR_TEXT)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginBottom(10f));
        } else {
            leftCell.add(new Paragraph("").setMarginBottom(8f));
        }

        // Divider
        leftCell.add(createDividerLine(COLOR_SIDEBAR_LINE, 0.75f, 8f));

        // Contact Info Block
        if (header != null) {
            addSidebarContactRow(leftCell, "SĐT", header.getPhone(), regularFont, boldFont);
            addSidebarContactRow(leftCell, "Ngày sinh", header.getDob(), regularFont, boldFont);
            addSidebarContactRow(leftCell, "Email", header.getEmail(), regularFont, boldFont);
            addSidebarContactRow(leftCell, "GitHub", header.getGithubUrl(), regularFont, boldFont);
            addSidebarContactRow(leftCell, "Portfolio", header.getPortfolioUrl(), regularFont, boldFont);
            addSidebarContactRow(leftCell, "Địa chỉ", header.getAddress(), regularFont, boldFont);
        }

        // Left Sections (EDUCATION, SKILLS)
        for (CVDto.SectionPreviewData section : leftSections) {
            switch (section.getSectionType()) {
                case EDUCATION -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.EducationPreview> educations = (List<CVDto.EducationPreview>) section.getData();
                    if (educations != null && !educations.isEmpty()) {
                        leftCell.add(createTopCvSectionHeader("Học vấn", COLOR_SIDEBAR_PILL, COLOR_SIDEBAR_LINE, boldFont, 9.5f, 12f, SIDEBAR_CONTENT_WIDTH));
                        for (CVDto.EducationPreview edu : educations) {
                            if (hasText(edu.getMajor())) {
                                leftCell.add(new Paragraph(edu.getMajor())
                                        .setFont(boldFont)
                                        .setFontSize(9f)
                                        .setFontColor(COLOR_WHITE)
                                        .setMarginBottom(1f));
                            }
                            String range = formatDateRange(edu.getFromDate(), edu.getToDate());
                            if (hasText(range)) {
                                leftCell.add(new Paragraph(range)
                                        .setFont(boldFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_SIDEBAR_TEXT)
                                        .setMarginBottom(1f));
                            }
                            if (hasText(edu.getSchool())) {
                                leftCell.add(new Paragraph(edu.getSchool())
                                        .setFont(regularFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_SIDEBAR_MUTED)
                                        .setMarginBottom(1f));
                            }
                            if (hasText(edu.getGpa())) {
                                leftCell.add(new Paragraph("GPA: " + edu.getGpa())
                                        .setFont(regularFont)
                                        .setFontSize(8f)
                                        .setFontColor(COLOR_SIDEBAR_MUTED)
                                        .setMarginBottom(1f));
                            }
                            if (hasText(edu.getNote())) {
                                leftCell.add(new Paragraph(edu.getNote())
                                        .setFont(regularFont)
                                        .setFontSize(8f)
                                        .setFontColor(COLOR_SIDEBAR_MUTED)
                                        .setMarginBottom(6f));
                            } else {
                                leftCell.add(new Paragraph("").setMarginBottom(5f));
                            }
                        }
                    }
                }
                case SKILLS -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.SkillPreview> skills = (List<CVDto.SkillPreview>) section.getData();
                    if (skills != null && !skills.isEmpty()) {
                        leftCell.add(createTopCvSectionHeader("Kỹ năng", COLOR_SIDEBAR_PILL, COLOR_SIDEBAR_LINE, boldFont, 9.5f, 12f, SIDEBAR_CONTENT_WIDTH));
                        for (CVDto.SkillPreview skill : skills) {
                            boolean verified = skill.isVerified();
                            Paragraph p = new Paragraph()
                                    .add(new Text(skill.getSkillName()).setFont(boldFont).setFontSize(8.5f).setFontColor(COLOR_WHITE))
                                    .add(new Text("  •  " + skill.getLevel() + " ").setFont(regularFont).setFontSize(8f).setFontColor(COLOR_SIDEBAR_MUTED))
                                    .add(new Text(verified ? "[Đã xác thực]" : "[Tự khai]")
                                            .setFont(boldFont)
                                            .setFontSize(7.5f)
                                            .setFontColor(verified ? COLOR_VERIFIED_GREEN : COLOR_SIDEBAR_MUTED))
                                    .setMarginBottom(4f);
                            leftCell.add(p);
                        }
                    }
                }
                default -> { }
            }
        }
    }

    private void populateRightMainColumn(
            Cell rightCell,
            List<CVDto.SectionPreviewData> rightSections,
            PdfFont regularFont,
            PdfFont boldFont
    ) {
        boolean isFirst = true;

        for (CVDto.SectionPreviewData section : rightSections) {
            float topGap = isFirst ? 0f : 12f;

            switch (section.getSectionType()) {
                case SUMMARY -> {
                    CVDto.SummaryPreview summary = (CVDto.SummaryPreview) section.getData();
                    if (summary != null && hasText(summary.getSummary())) {
                        rightCell.add(createTopCvSectionHeader("Mục tiêu nghề nghiệp", COLOR_MAIN_PILL, COLOR_MAIN_PILL, boldFont, 10f, topGap, MAIN_CONTENT_WIDTH));
                        isFirst = false;
                        for (String line : summary.getSummary().split("\\r?\\n")) {
                            String trimmed = line.trim();
                            if (trimmed.isEmpty()) continue;
                            String text = (trimmed.startsWith("•") || trimmed.startsWith("-")) ? trimmed : "• " + trimmed;
                            rightCell.add(new Paragraph(text)
                                    .setFont(regularFont)
                                    .setFontSize(9f)
                                    .setFontColor(COLOR_MAIN_TEXT)
                                    .setMultipliedLeading(1.35f)
                                    .setMarginBottom(3f));
                        }
                    }
                }
                case INTERNSHIP -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.InternshipPreview> internships = (List<CVDto.InternshipPreview>) section.getData();
                    if (internships != null && !internships.isEmpty()) {
                        rightCell.add(createTopCvSectionHeader("Kinh nghiệm làm việc / Thực tập", COLOR_MAIN_PILL, COLOR_MAIN_PILL, boldFont, 10f, topGap, MAIN_CONTENT_WIDTH));
                        isFirst = false;
                        for (CVDto.InternshipPreview intern : internships) {
                            String title = hasText(intern.getTopicName()) ? intern.getTopicName()
                                    : (hasText(intern.getBatchName()) ? intern.getBatchName() : "Thực tập");
                            String dateRange = formatDateRange(intern.getStartDate(), intern.getEndDate());
                            rightCell.add(createSplitRow(title, dateRange, boldFont, 9.5f, COLOR_MAIN_TEXT));

                            StringBuilder sub = new StringBuilder();
                            if (hasText(intern.getBatchName()) && !intern.getBatchName().equals(title)) {
                                sub.append(intern.getBatchName());
                            }
                            if (hasText(intern.getGroupName())) {
                                if (!sub.isEmpty()) sub.append(" • ");
                                sub.append("Nhóm: ").append(intern.getGroupName());
                            }
                            if (hasText(intern.getFinalScore())) {
                                if (!sub.isEmpty()) sub.append(" • ");
                                sub.append("Điểm: ").append(intern.getFinalScore());
                            }
                            if (!sub.isEmpty()) {
                                rightCell.add(new Paragraph(sub.toString())
                                        .setFont(regularFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_MAIN_MUTED)
                                        .setMarginBottom(3f));
                            }
                            if (intern.getTasks() != null) {
                                for (CVDto.InternshipTaskPreview task : intern.getTasks()) {
                                    String taskText = "• " + (task.getTitle() != null ? task.getTitle() : "")
                                            + (hasText(task.getAcceptedScore()) ? " (Điểm: " + task.getAcceptedScore() + ")" : "");
                                    rightCell.add(new Paragraph(taskText)
                                            .setFont(regularFont)
                                            .setFontSize(8.5f)
                                            .setFontColor(COLOR_MAIN_TEXT)
                                            .setMultipliedLeading(1.3f)
                                            .setMarginBottom(2f));
                                }
                            }
                            rightCell.add(new Paragraph("").setMarginBottom(6f));
                        }
                    }
                }
                case CERTIFICATES -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.CertificatePreview> certificates = (List<CVDto.CertificatePreview>) section.getData();
                    if (certificates != null && !certificates.isEmpty()) {
                        rightCell.add(createTopCvSectionHeader("Chứng chỉ", COLOR_MAIN_PILL, COLOR_MAIN_PILL, boldFont, 10f, topGap, MAIN_CONTENT_WIDTH));
                        isFirst = false;
                        for (CVDto.CertificatePreview cert : certificates) {
                            Table row = new Table(new UnitValue[]{
                                    UnitValue.createPercentValue(24f),
                                    UnitValue.createPercentValue(76f)
                            }).useAllAvailableWidth().setMarginBottom(4f);

                            String dateText = hasText(cert.getIssuedAt()) ? cert.getIssuedAt() : "";
                            row.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0)
                                    .add(new Paragraph(dateText).setFont(boldFont).setFontSize(8.5f).setFontColor(COLOR_MAIN_TEXT)));

                            Cell infoCell = new Cell().setBorder(Border.NO_BORDER).setPadding(0);
                            Paragraph certTitle = new Paragraph(cert.getName() != null ? cert.getName() : "")
                                    .setFont(boldFont)
                                    .setFontSize(9f)
                                    .setFontColor(COLOR_MAIN_TEXT)
                                    .setMarginBottom(1f);
                            infoCell.add(certTitle);
                            if (hasText(cert.getIssuer())) {
                                infoCell.add(new Paragraph(cert.getIssuer())
                                        .setFont(regularFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_MAIN_MUTED));
                            }
                            row.addCell(infoCell);
                            rightCell.add(row);
                        }
                    }
                }
                case PROJECTS -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.ProjectPreview> projects = (List<CVDto.ProjectPreview>) section.getData();
                    if (projects != null && !projects.isEmpty()) {
                        rightCell.add(createTopCvSectionHeader("Dự án", COLOR_MAIN_PILL, COLOR_MAIN_PILL, boldFont, 10f, topGap, MAIN_CONTENT_WIDTH));
                        isFirst = false;
                        for (CVDto.ProjectPreview proj : projects) {
                            String leftRole = hasText(proj.getRole()) ? proj.getRole() : proj.getName();
                            String dateRange = formatDateRange(proj.getStartDate(), proj.getEndDate());
                            rightCell.add(createSplitRow(leftRole, dateRange, boldFont, 9.5f, COLOR_MAIN_TEXT));

                            if (hasText(proj.getName()) && !proj.getName().equals(leftRole)) {
                                rightCell.add(new Paragraph(proj.getName())
                                        .setFont(boldFont)
                                        .setFontSize(9f)
                                        .setFontColor(COLOR_MAIN_TEXT)
                                        .setMarginBottom(2f));
                            }
                            if (hasText(proj.getRepoUrl())) {
                                rightCell.add(new Paragraph()
                                        .add(new Text("Link Project: ").setFont(boldFont).setFontSize(8.5f))
                                        .add(new Text(proj.getRepoUrl()).setFont(regularFont).setFontSize(8.5f))
                                        .setFontColor(COLOR_MAIN_TEXT)
                                        .setMarginBottom(2f));
                            }
                            if (hasText(proj.getDemoUrl())) {
                                rightCell.add(new Paragraph()
                                        .add(new Text("Demo: ").setFont(boldFont).setFontSize(8.5f))
                                        .add(new Text(proj.getDemoUrl()).setFont(regularFont).setFontSize(8.5f))
                                        .setFontColor(COLOR_MAIN_TEXT)
                                        .setMarginBottom(2f));
                            }
                            if (hasText(proj.getTechStack())) {
                                rightCell.add(new Paragraph()
                                        .add(new Text("Công nghệ sử dụng: ").setFont(boldFont).setFontSize(8.5f))
                                        .add(new Text(proj.getTechStack()).setFont(regularFont).setFontSize(8.5f))
                                        .setFontColor(COLOR_MAIN_TEXT)
                                        .setMarginBottom(2f));
                            }
                            if (hasText(proj.getDescription())) {
                                rightCell.add(new Paragraph("Mô tả dự án:")
                                        .setFont(boldFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_MAIN_TEXT)
                                        .setMarginBottom(1f));
                                for (String line : proj.getDescription().split("\\r?\\n")) {
                                    String trimmed = line.trim();
                                    if (trimmed.isEmpty()) continue;
                                    rightCell.add(new Paragraph(trimmed)
                                            .setFont(regularFont)
                                            .setFontSize(8.5f)
                                            .setFontColor(COLOR_MAIN_TEXT)
                                            .setMultipliedLeading(1.3f)
                                            .setMarginBottom(2f));
                                }
                            }
                            rightCell.add(new Paragraph("").setMarginBottom(6f));
                        }
                    }
                }
                case BADGES -> {
                    @SuppressWarnings("unchecked")
                    List<CVDto.BadgePreview> badges = (List<CVDto.BadgePreview>) section.getData();
                    if (badges != null && !badges.isEmpty()) {
                        rightCell.add(createTopCvSectionHeader("Huy hiệu", COLOR_MAIN_PILL, COLOR_MAIN_PILL, boldFont, 10f, topGap, MAIN_CONTENT_WIDTH));
                        isFirst = false;
                        for (CVDto.BadgePreview badge : badges) {
                            Table row = new Table(new UnitValue[]{
                                    UnitValue.createPercentValue(24f),
                                    UnitValue.createPercentValue(76f)
                            }).useAllAvailableWidth().setMarginBottom(4f);

                            String dateText = hasText(badge.getGrantedAt()) ? badge.getGrantedAt() : "";
                            row.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0)
                                    .add(new Paragraph(dateText).setFont(boldFont).setFontSize(8.5f).setFontColor(COLOR_MAIN_TEXT)));

                            Cell infoCell = new Cell().setBorder(Border.NO_BORDER).setPadding(0);
                            infoCell.add(new Paragraph(badge.getName() != null ? badge.getName() : "")
                                    .setFont(boldFont)
                                    .setFontSize(9f)
                                    .setFontColor(COLOR_MAIN_TEXT)
                                    .setMarginBottom(1f));
                            if (hasText(badge.getDescription())) {
                                infoCell.add(new Paragraph(badge.getDescription())
                                        .setFont(regularFont)
                                        .setFontSize(8.5f)
                                        .setFontColor(COLOR_MAIN_MUTED)
                                        .setMultipliedLeading(1.3f));
                            }
                            row.addCell(infoCell);
                            rightCell.add(row);
                        }
                    }
                }
                default -> { }
            }
        }
    }

    private void addSidebarContactRow(Cell cell, String label, String value, PdfFont regularFont, PdfFont boldFont) {
        if (!hasText(value)) return;
        Paragraph p = new Paragraph()
                .add(new Text(label + ": ").setFont(boldFont).setFontSize(8f).setFontColor(COLOR_SIDEBAR_MUTED))
                .add(new Text(value).setFont(regularFont).setFontSize(8.5f).setFontColor(COLOR_WHITE))
                .setMarginBottom(4f)
                .setMultipliedLeading(1.25f);
        cell.add(p);
    }

    private Table createTopCvSectionHeader(
            String title,
            DeviceRgb pillColor,
            DeviceRgb lineColor,
            PdfFont boldFont,
            float fontSize,
            float marginTop,
            float availableWidth
    ) {
        float textWidth = boldFont.getWidth(title, fontSize);
        float pillWidth = Math.min(textWidth + 24f, availableWidth - 18f);
        float lineWidth = Math.max(12f, availableWidth - pillWidth);

        Table headerTable = new Table(new UnitValue[]{
                UnitValue.createPointValue(pillWidth),
                UnitValue.createPointValue(lineWidth)
        }).setWidth(UnitValue.createPointValue(availableWidth))
                .setMarginTop(marginTop)
                .setMarginBottom(7f);

        Paragraph pill = new Paragraph(title)
                .setFont(boldFont)
                .setFontSize(fontSize)
                .setFontColor(COLOR_WHITE)
                .setBackgroundColor(pillColor)
                .setBorderRadius(new BorderRadius(10f))
                .setTextAlignment(TextAlignment.CENTER)
                .setPaddingTop(3f)
                .setPaddingBottom(3f)
                .setPaddingLeft(10f)
                .setPaddingRight(10f)
                .setMargin(0);

        Cell pillCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(0)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .setKeepTogether(true)
                .add(pill);

        Table line = new Table(1).useAllAvailableWidth().setMarginLeft(6f);
        line.addCell(new Cell()
                .setBorder(Border.NO_BORDER)
                .setBorderBottom(new SolidBorder(lineColor, 1f))
                .setHeight(2f)
                .setPadding(0));

        Cell lineCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(0)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(line);

        headerTable.addCell(pillCell);
        headerTable.addCell(lineCell);
        return headerTable;
    }

    private Table createSplitRow(String leftText, String rightText, PdfFont boldFont, float fontSize, DeviceRgb textColor) {
        Table row = new Table(new UnitValue[]{
                UnitValue.createPercentValue(70f),
                UnitValue.createPercentValue(30f)
        }).useAllAvailableWidth().setMarginBottom(2f);

        row.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0)
                .add(new Paragraph(leftText != null ? leftText : "")
                        .setFont(boldFont).setFontSize(fontSize).setFontColor(textColor)));
        row.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0)
                .add(new Paragraph(rightText != null ? rightText : "")
                        .setFont(boldFont).setFontSize(fontSize - 0.5f).setFontColor(textColor)
                        .setTextAlignment(TextAlignment.RIGHT)));
        return row;
    }

    private Table createDividerLine(DeviceRgb color, float thickness, float marginBottom) {
        Table line = new Table(1).useAllAvailableWidth().setMarginBottom(marginBottom);
        line.addCell(new Cell()
                .setBorder(Border.NO_BORDER)
                .setBorderBottom(new SolidBorder(color, thickness))
                .setPadding(0)
                .setHeight(1f));
        return line;
    }

    private byte[] buildCircularAvatarPng(String avatarUrl, String fullName) {
        BufferedImage sourceImage = loadAvatarImage(avatarUrl);
        int size = 180;
        BufferedImage output = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = output.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        int stroke = 5;
        int inner = size - stroke * 2;
        Ellipse2D.Double clip = new Ellipse2D.Double(stroke, stroke, inner, inner);

        if (sourceImage != null) {
            int minDim = Math.min(sourceImage.getWidth(), sourceImage.getHeight());
            int cropX = (sourceImage.getWidth() - minDim) / 2;
            int cropY = (sourceImage.getHeight() - minDim) / 2;
            BufferedImage cropped = sourceImage.getSubimage(cropX, cropY, minDim, minDim);

            g2.setClip(clip);
            g2.drawImage(cropped, stroke, stroke, inner, inner, null);
            g2.setClip(null);
        } else {
            g2.setColor(new Color(99, 77, 74));
            g2.fill(clip);
            g2.setColor(Color.WHITE);
            String initials = extractInitials(fullName);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 56));
            FontMetrics fm = g2.getFontMetrics();
            int tx = (size - fm.stringWidth(initials)) / 2;
            int ty = (size - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(initials, tx, ty);
        }

        g2.setComposite(AlphaComposite.SrcOver);
        g2.setColor(new Color(214, 206, 204));
        g2.setStroke(new BasicStroke(stroke));
        g2.draw(new Ellipse2D.Double(stroke / 2.0, stroke / 2.0, size - stroke, size - stroke));
        g2.dispose();

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(output, "PNG", baos);
            return baos.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private BufferedImage loadAvatarImage(String avatarUrl) {
        if (!hasText(avatarUrl)) return null;
        String trimmed = avatarUrl.trim();
        try {
            if (trimmed.startsWith("data:image/") && trimmed.contains(",")) {
                String base64Data = trimmed.substring(trimmed.indexOf(',') + 1);
                if (base64Data.length() > 3_000_000) {
                    log.warn("Blocked oversized Base64 avatar data ({} chars)", base64Data.length());
                    return null;
                }
                byte[] decoded = java.util.Base64.getDecoder().decode(base64Data);
                if (decoded.length > 2 * 1024 * 1024) {
                    return null;
                }
                try (InputStream is = new java.io.ByteArrayInputStream(decoded)) {
                    return ImageIO.read(is);
                }
            }

            // Normalize full URLs pointing to our own /api/v1/files/... or /files/... endpoints
            String pathCandidate = trimmed;
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                String uriPath = URI.create(trimmed).getPath();
                if (uriPath != null && (uriPath.contains("/api/v1/files/") || uriPath.startsWith("/files/"))) {
                    int idx = uriPath.indexOf("/api/v1/files/");
                    pathCandidate = idx >= 0 ? uriPath.substring(idx) : uriPath;
                }
            }

            if (pathCandidate.startsWith("/api/v1/files/minio/") || pathCandidate.startsWith("/files/minio/")) {
                String minioKey = pathCandidate.startsWith("/files/minio/")
                        ? "/api/v1" + pathCandidate
                        : pathCandidate;
                try (InputStream is = minioFileUploadService.getObject(minioKey)) {
                    return ImageIO.read(is);
                }
            }
            if (pathCandidate.startsWith("/api/v1/files/") || pathCandidate.startsWith("/files/")) {
                String storedName = pathCandidate.substring(pathCandidate.lastIndexOf('/') + 1);
                // Accept both 32-char (no hyphens) and 36-char (with hyphens) UUIDs, case-insensitive extension
                if (storedName.matches("(?i)[0-9a-fA-F-]{32,36}\\.(jpg|jpeg|png)")) {
                    Path root = Paths.get(uploadDir != null && !uploadDir.isBlank() ? uploadDir : "uploads")
                            .toAbsolutePath().normalize();
                    Path filePath = root.resolve(storedName).normalize();
                    if (filePath.startsWith(root) && Files.exists(filePath)) {
                        return ImageIO.read(filePath.toFile());
                    }
                }
            }
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                return fetchExternalAvatarImage(trimmed, 2);
            }
        } catch (Exception e) {
            log.warn("Could not load avatar image '{}': {}", avatarUrl, e.getMessage());
        }
        return null;
    }

    private BufferedImage fetchExternalAvatarImage(String url, int redirectsLeft) throws IOException {
        URI uri = URI.create(url);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) || !hasText(host)) {
            throw new IOException("Blocked invalid avatar URL");
        }
        java.net.InetAddress[] addresses = java.net.InetAddress.getAllByName(host);
        if (addresses.length == 0) {
            throw new IOException("Could not resolve avatar host");
        }
        for (java.net.InetAddress addr : addresses) {
            if (isBlockedAddress(addr)) {
                throw new IOException("Blocked private or internal avatar address");
            }
        }

        HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; RikkeiJobs/1.0)");
        int status = conn.getResponseCode();
        if (status >= 300 && status < 400 && redirectsLeft > 0) {
            String location = conn.getHeaderField("Location");
            conn.disconnect();
            if (hasText(location)) {
                String nextUrl = uri.resolve(location).toString();
                return fetchExternalAvatarImage(nextUrl, redirectsLeft - 1);
            }
        }
        try (InputStream is = conn.getInputStream()) {
            byte[] bytes = is.readNBytes(2 * 1024 * 1024 + 1);
            if (bytes.length > 2 * 1024 * 1024) {
                throw new IOException("External avatar exceeds 2MB limit");
            }
            return ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        } finally {
            conn.disconnect();
        }
    }

    private boolean isBlockedAddress(java.net.InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] raw = addr.getAddress();
        if (raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            // Carrier-grade NAT 100.64.0.0/10
            if (b0 == 100 && b1 >= 64 && b1 <= 127) {
                return true;
            }
        } else if (raw.length == 16) {
            // IPv6 Unique Local Address fc00::/7
            int b0 = raw[0] & 0xFE;
            if (b0 == 0xFC) {
                return true;
            }
        }
        return false;
    }

    private String extractInitials(String fullName) {
        if (!hasText(fullName)) return "CV";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    private void addQRCodeToDocument(Document document, PdfDocument pdfDoc, String publicUrl, PdfFont regularFont, PdfFont boldFont) {
        try {
            QRCodeWriter qrCodeWriter = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix bitMatrix = qrCodeWriter.encode(publicUrl, BarcodeFormat.QR_CODE, 220, 220, hints);
            ByteArrayOutputStream qrOutputStream = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(bitMatrix, "PNG", qrOutputStream);

            Image qrImage = new Image(ImageDataFactory.create(qrOutputStream.toByteArray()))
                    .setWidth(58f)
                    .setHeight(58f);

            int pageCount = pdfDoc.getNumberOfPages();
            float rightMargin = 22f;
            float qrSize = 58f;
            float qrX = PAGE_WIDTH - rightMargin - qrSize;
            float qrY = 22f;

            qrImage.setFixedPosition(pageCount, qrX, qrY, qrSize);

            Paragraph qrLabel = new Paragraph("Quét để xem CV PDF")
                    .setFont(regularFont)
                    .setFontSize(7.5f)
                    .setTextAlignment(TextAlignment.RIGHT)
                    .setFontColor(COLOR_MAIN_MUTED)
                    .setFixedPosition(pageCount, qrX - 60f, 10f, qrSize + 60f);

            Paragraph brandMark = new Paragraph("© rikkei-jobs")
                    .setFont(boldFont)
                    .setFontSize(7.5f)
                    .setFontColor(COLOR_MAIN_MUTED)
                    .setFixedPosition(pageCount, SIDEBAR_WIDTH + 20f, 10f, 120f);

            document.add(qrImage);
            document.add(qrLabel);
            document.add(brandMark);
        } catch (Exception e) {
            log.error("Error generating QR code: {}", e.getMessage(), e);
        }
    }

    private static boolean hasText(String val) {
        return val != null && !val.isBlank();
    }

    private String formatDateRange(String from, String to) {
        if (from == null || from.isBlank()) return "";
        if (to == null || to.isBlank()) return from + " - Hiện tại";
        return from + " - " + to;
    }

    private static class SidebarBackgroundHandler implements IEventHandler {
        @Override
        public void handleEvent(Event event) {
            PdfDocumentEvent docEvent = (PdfDocumentEvent) event;
            PdfPage page = docEvent.getPage();
            Rectangle pageSize = page.getPageSize();
            PdfCanvas canvas = new PdfCanvas(page.newContentStreamBefore(), page.getResources(), docEvent.getDocument());
            canvas.saveState()
                    .setFillColor(COLOR_SIDEBAR_BG)
                    .rectangle(0, 0, SIDEBAR_WIDTH, pageSize.getHeight())
                    .fill()
                    .restoreState();
        }
    }
}
