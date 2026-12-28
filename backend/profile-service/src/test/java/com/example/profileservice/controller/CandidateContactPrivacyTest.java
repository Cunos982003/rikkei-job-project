package com.example.profileservice.controller;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.SkillScoreSummaryItem;
import com.example.profileservice.client.AssessmentServiceClient.UserAssessmentSummary;
import com.example.profileservice.client.AuthClient;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.AuthUserDto;
import com.example.profileservice.dto.ContactRequestDto;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ContactRequest;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ContactAccessLogRepository;
import com.example.profileservice.repository.ContactRequestRepository;
import com.example.profileservice.service.ContactAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NT-08: Test chứng minh HR không nhận được email/phone trước khi được mở liên hệ
 * Áp dụng cho:
 * 1. GET /api/v1/candidates (tìm kiếm / danh sách ứng viên)
 * 2. GET /api/v1/candidates/{userId} (chi tiết ứng viên)
 * 3. GET /api/v1/candidates/{userId}/contact (lấy liên hệ khi chưa mở -> 403 CONTACT_LOCKED)
 * 4. GET /api/v1/candidates/{userId}/contact (sau khi được duyệt -> 200 có email, phone)
 */
class CandidateContactPrivacyTest {

    private CandidateProfileRepository profileRepository;
    private AssessmentServiceClient assessmentServiceClient;
    private ContactAccessService contactAccessService;

    private MockMvc candidateDirMvc;
    private MockMvc contactMvc;

    private final UUID candidateId = UUID.randomUUID();
    private final UUID hrId = UUID.randomUUID();
    private final UUID companyId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID skillId = UUID.randomUUID();

    private CandidateProfile profile;

    @BeforeEach
    void setUp() {
        profileRepository = mock(CandidateProfileRepository.class);
        assessmentServiceClient = mock(AssessmentServiceClient.class);
        contactAccessService = mock(ContactAccessService.class);

        CandidateDirectoryController directoryController = new CandidateDirectoryController(
                profileRepository, assessmentServiceClient, contactAccessService);
        candidateDirMvc = MockMvcBuilders.standaloneSetup(directoryController).build();

        ContactController contactController = new ContactController(contactAccessService);
        contactMvc = MockMvcBuilders.standaloneSetup(contactController).build();

        profile = CandidateProfile.builder()
                .userId(candidateId)
                .fullName("Nguyễn Văn A")
                .email("nguyenvana@example.com")
                .phone("0912345678")
                .headline("Java Backend Developer")
                .program("Kỹ sư phần mềm")
                .visibility(Visibility.PUBLIC)
                .createdAt(OffsetDateTime.now())
                .build();

        when(profileRepository.findByVisibilityInOrderByCreatedAtDesc(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(profile));
        when(profileRepository.findByUserId(candidateId)).thenReturn(Optional.of(profile));
        UserAssessmentSummary summary = new UserAssessmentSummary(
                candidateId,
                85,
                "Nâng cao",
                List.of(new SkillScoreSummaryItem(skillId, "JAVA", "Java", (short) 85, (short) 80, "Nâng cao"))
        );
        when(assessmentServiceClient.getBatchUserAssessments(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(Map.of(candidateId, summary));
    }

    @Test
    @DisplayName("HR tìm kiếm ứng viên khi chưa mở liên hệ -> JSON không chứa email và phone (null)")
    void listCandidates_whenContactNotUnlocked_shouldHideEmailAndPhone() throws Exception {
        // canSeeContact = false
        when(contactAccessService.canSeeContact(eq(companyId), eq(hrId), eq(candidateId))).thenReturn(false);

        candidateDirMvc.perform(get("/api/v1/candidates")
                        .header("X-User-Id", hrId.toString())
                        .header("X-User-Role", "HR")
                        .header("X-Company-Id", companyId.toString())
                        .param("keyword", "Java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.data.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].phone").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].contactLocked").value(true));
    }

    @Test
    @DisplayName("HR xem chi tiết ứng viên khi chưa mở liên hệ -> JSON không chứa email và phone (null)")
    void getCandidateById_whenContactNotUnlocked_shouldHideEmailAndPhone() throws Exception {
        // canSeeContact = false
        when(contactAccessService.canSeeContact(eq(companyId), eq(hrId), eq(candidateId))).thenReturn(false);

        candidateDirMvc.perform(get("/api/v1/candidates/" + candidateId)
                        .header("X-User-Id", hrId.toString())
                        .header("X-User-Role", "HR")
                        .header("X-Company-Id", companyId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.phone").doesNotExist())
                .andExpect(jsonPath("$.data.contactLocked").value(true));
    }

    @Test
    @DisplayName("HR gọi API lấy thông tin liên hệ khi chưa mở liên hệ -> 403 Forbidden CONTACT_LOCKED")
    void getContact_whenContactLocked_shouldReturn403Forbidden() throws Exception {
        when(contactAccessService.getContact(eq(companyId), eq(hrId), eq(candidateId)))
                .thenThrow(new ContactAccessService.ContactAccessDeniedException("CONTACT_LOCKED"));

        contactMvc.perform(get("/api/v1/candidates/" + candidateId + "/contact")
                        .header("X-User-Id", hrId.toString())
                        .header("X-Company-Id", companyId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("CONTACT_LOCKED"));
    }

    @Test
    @DisplayName("HR gọi API lấy liên hệ SAU KHI ĐƯỢC DUYỆT -> 200 OK trả về đầy đủ email và phone")
    void getContact_whenApproved_shouldReturnEmailAndPhone() throws Exception {
        ContactAccessService.ContactResponse contactResponse = ContactAccessService.ContactResponse.builder()
                .email("nguyenvana@example.com")
                .phone("0912345678")
                .build();

        when(contactAccessService.getContact(eq(companyId), eq(hrId), eq(candidateId)))
                .thenReturn(contactResponse);

        contactMvc.perform(get("/api/v1/candidates/" + candidateId + "/contact")
                        .header("X-User-Id", hrId.toString())
                        .header("X-Company-Id", companyId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("nguyenvana@example.com"))
                .andExpect(jsonPath("$.data.phone").value("0912345678"));
    }

    @Test
    @DisplayName("HR xem chi tiết ứng viên SAU KHI ĐƯỢC DUYỆT mở liên hệ -> Trả về email và phone công khai")
    void getCandidateById_whenContactUnlocked_shouldReturnEmailAndPhone() throws Exception {
        when(contactAccessService.canSeeContact(eq(companyId), eq(hrId), eq(candidateId))).thenReturn(true);

        candidateDirMvc.perform(get("/api/v1/candidates/" + candidateId)
                        .header("X-User-Id", hrId.toString())
                        .header("X-User-Role", "HR")
                        .header("X-Company-Id", companyId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.data.email").value("nguyenvana@example.com"))
                .andExpect(jsonPath("$.data.phone").value("0912345678"))
                .andExpect(jsonPath("$.data.contactLocked").value(false));
    }

    @Test
    @DisplayName("getContactRequestDtos không giữ DB transaction trong lúc gọi HTTP resolveCompanyNamesMap và loadAuthUsersMap")
    void getContactRequestDtos_releasesDbTransactionBeforeHttpCalls() {
        ContactRequestRepository reqRepo = mock(ContactRequestRepository.class);
        ContactAccessLogRepository logRepo = mock(ContactAccessLogRepository.class);
        CandidateProfileRepository candRepo = mock(CandidateProfileRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);
        AuthClient authClient = mock(AuthClient.class);

        UUID dynamicCompanyId = UUID.randomUUID();
        ContactRequest req = ContactRequest.builder()
                .id(UUID.randomUUID())
                .companyId(dynamicCompanyId)
                .hrId(hrId)
                .userId(candidateId)
                .reason("Phỏng vấn Backend")
                .status(ContactRequest.ContactRequestStatus.PENDING)
                .build();

        AtomicBoolean txActiveDuringReqRead = new AtomicBoolean(false);
        AtomicBoolean txReadOnlyDuringReqRead = new AtomicBoolean(false);
        AtomicBoolean txActiveDuringProfileRead = new AtomicBoolean(false);

        when(reqRepo.findByStatus(ContactRequest.ContactRequestStatus.PENDING)).thenAnswer(inv -> {
            txActiveDuringReqRead.set(TransactionSynchronizationManager.isActualTransactionActive());
            txReadOnlyDuringReqRead.set(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
            return List.of(req);
        });
        when(candRepo.findAllById(List.of(candidateId))).thenAnswer(inv -> {
            txActiveDuringProfileRead.set(TransactionSynchronizationManager.isActualTransactionActive());
            return List.of(profile);
        });

        AtomicBoolean txActiveDuringJobHttp = new AtomicBoolean(true);
        AtomicBoolean txActiveDuringAuthHttp = new AtomicBoolean(true);

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.POST),
                any(HttpEntity.class),
                any(ParameterizedTypeReference.class)))
                .thenAnswer(inv -> {
                    txActiveDuringJobHttp.set(TransactionSynchronizationManager.isActualTransactionActive());
                    return ResponseEntity.ok(Map.of("data", Map.of(dynamicCompanyId.toString(), "Acme Tech")));
                });

        when(authClient.getUsersByIds(eq(List.of(hrId)), eq("internal-token")))
                .thenAnswer(inv -> {
                    txActiveDuringAuthHttp.set(TransactionSynchronizationManager.isActualTransactionActive());
                    return Map.of(hrId, new AuthUserDto(
                            hrId, null, "hr@acmetech.vn", "Trần HR", "HR", dynamicCompanyId, false, "ACTIVE"));
                });

        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:contact_tx_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        DataSourceTransactionManager txManager = new DataSourceTransactionManager(ds);

        ContactAccessService target = new ContactAccessService(reqRepo, logRepo, candRepo, restTemplate);
        ReflectionTestUtils.setField(target, "authClient", authClient);
        ReflectionTestUtils.setField(target, "transactionManager", txManager);
        ReflectionTestUtils.setField(target, "internalServiceToken", "internal-token");

        TransactionInterceptor txInterceptor = new TransactionInterceptor(
                txManager, new AnnotationTransactionAttributeSource());
        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.addAdvice(txInterceptor);
        ContactAccessService proxiedService = (ContactAccessService) proxyFactory.getProxy();

        List<ContactRequestDto> result = proxiedService.getContactRequestDtos(
                ContactRequest.ContactRequestStatus.PENDING);

        assertThat(txActiveDuringReqRead.get()).isTrue();
        assertThat(txReadOnlyDuringReqRead.get()).isTrue();
        assertThat(txActiveDuringProfileRead.get()).isTrue();
        assertThat(txActiveDuringJobHttp.get()).isFalse();
        assertThat(txActiveDuringAuthHttp.get()).isFalse();
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCompanyName()).isEqualTo("Acme Tech");
        assertThat(result.get(0).getHrName()).isEqualTo("Trần HR");
        assertThat(result.get(0).getHrEmail()).isEqualTo("hr@acmetech.vn");
        assertThat(result.get(0).getCandidateName()).isEqualTo("Nguyễn Văn A");
    }
}
