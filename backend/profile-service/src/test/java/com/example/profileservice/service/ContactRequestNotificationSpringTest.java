package com.example.profileservice.service;

import com.example.profileservice.client.LmsClient;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ContactAccessLog;
import com.example.profileservice.entity.ContactRequest;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ContactAccessLogRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.minio.enabled=false",
        "app.minio.endpoint=http://localhost:9000",
        "app.minio.access-key=minioadmin",
        "app.minio.secret-key=minioadmin",
        "app.minio.bucket=portfolio",
        "app.minio.region=us-east-1",
        "app.minio.secure=false",
        "app.minio.verify-bucket-on-startup=false",
        "app.lms.base-url=http://localhost:9000",
        "app.lms.service-key=dev-key",
        "app.lms.verify-endpoint=/lms/sso/verify",
        "app.lms.timeout-seconds=5",
        "app.lms.max-retries=2",
        "app.jwt.secret=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
        "app.jwt.expiration-seconds=28800",
        "app.sync.nightly-enabled=false",
        "app.internal.service-token=test-internal-token"
})
class ContactRequestNotificationSpringTest {

    private static HttpServer mockNotificationServer;
    private static volatile CountDownLatch requestLatch = new CountDownLatch(1);
    private static final AtomicReference<String> receivedPath = new AtomicReference<>();
    private static final AtomicReference<String> receivedToken = new AtomicReference<>();
    private static final AtomicReference<String> receivedBody = new AtomicReference<>();

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) throws IOException {
        if (mockNotificationServer == null) {
            mockNotificationServer = HttpServer.create(new InetSocketAddress(0), 0);
            mockNotificationServer.createContext("/api/v1/notifications/internal/send", exchange -> {
                receivedPath.set(exchange.getRequestURI().getPath());
                receivedToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
                receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] resp = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(201, resp.length);
                exchange.getResponseBody().write(resp);
                exchange.close();
                requestLatch.countDown();
            });
            mockNotificationServer.start();
        }
        String baseUrl = "http://127.0.0.1:" + mockNotificationServer.getAddress().getPort();
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:mem:contactnotif_" + UUID.randomUUID() + ";MODE=PostgreSQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1");
        registry.add("app.integrations.notification-service-url", () -> baseUrl);
        registry.add("app.integrations.auth-service-url", () -> baseUrl);
        registry.add("app.auth.base-url", () -> baseUrl);
    }

    @AfterAll
    static void tearDownServer() {
        if (mockNotificationServer != null) {
            mockNotificationServer.stop(0);
            mockNotificationServer = null;
        }
    }

    @MockitoBean
    private LmsClient lmsClient;

    @Autowired
    private ContactAccessService contactAccessService;

    @Autowired
    private CandidateProfileRepository candidateProfileRepository;

    @Autowired
    private ContactAccessLogRepository contactAccessLogRepository;

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        requestLatch = new CountDownLatch(1);
        receivedPath.set(null);
        receivedToken.set(null);
        receivedBody.set(null);
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void requestContactAccessSendsInAppNotificationAfterTransactionCommit() throws Exception {
        UUID companyId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        UUID hrId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();

        ContactRequest saved = contactAccessService.requestContactAccess(
                companyId,
                hrId,
                candidateId,
                null,
                "Muốn trao đổi cơ hội Backend Java");

        assertThat(saved.getId()).isNotNull();
        boolean delivered = requestLatch.await(5, TimeUnit.SECONDS);
        assertThat(delivered).isTrue();
        assertThat(receivedPath.get()).isEqualTo("/api/v1/notifications/internal/send");
        assertThat(receivedToken.get()).isEqualTo("test-internal-token");
        assertThat(receivedBody.get())
                .contains("\"userId\":\"" + candidateId + "\"")
                .contains("\"recipientRole\":\"CANDIDATE\"")
                .contains("\"type\":\"CONTACT_REQUEST_SUBMITTED\"")
                .contains("\"actionUrl\":\"/candidate/contact-requests\"");
    }

    @Test
    void createContactRequestEndpointTriggersCandidateInAppNotification() throws Exception {
        UUID companyId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        UUID hrId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/candidates/" + candidateId + "/contact-requests")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .header("X-User-Id", hrId.toString())
                        .header("X-User-Role", "HR")
                        .header("X-Company-Id", companyId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Trao đổi cơ hội thực tập Java\"}"))
                .andExpect(status().isCreated());

        boolean delivered = requestLatch.await(5, TimeUnit.SECONDS);
        assertThat(delivered).isTrue();
        assertThat(receivedPath.get()).isEqualTo("/api/v1/notifications/internal/send");
        assertThat(receivedToken.get()).isEqualTo("test-internal-token");
        assertThat(receivedBody.get())
                .contains("\"userId\":\"" + candidateId + "\"")
                .contains("\"recipientRole\":\"CANDIDATE\"")
                .contains("\"type\":\"CONTACT_REQUEST_SUBMITTED\"")
                .contains("\"actionUrl\":\"/candidate/contact-requests\"");
    }

    @Test
    void logAccessDoesNotSendInAppNotificationAndApprovalIsStrictlyPerRequestingHr() throws Exception {
        UUID companyA = UUID.fromString("11111111-1111-4111-8111-111111111111");
        UUID companyB = UUID.fromString("22222222-2222-4222-8222-222222222222");
        UUID hrA1 = UUID.randomUUID();
        UUID hrA2 = UUID.randomUUID();
        UUID hrB1 = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();

        candidateProfileRepository.save(CandidateProfile.builder()
                .userId(candidateId)
                .fullName("Nguyễn Văn Test")
                .email("cand@test.local")
                .phone("0900000000")
                .visibility(com.example.profileservice.common.domain.Visibility.PUBLIC)
                .build());

        ContactRequest saved = contactAccessService.requestContactAccess(
                companyA, hrA1, candidateId, null, "Xin liên hệ trao đổi");
        assertThat(requestLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(receivedBody.get()).contains("\"type\":\"CONTACT_REQUEST_SUBMITTED\"");

        // Ứng viên đồng ý yêu cầu của HR A1 -> phát sinh thông báo tới đúng HR A1
        requestLatch = new CountDownLatch(1);
        receivedBody.set(null);
        contactAccessService.approveRequestByCandidate(saved.getId(), candidateId);
        assertThat(requestLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(receivedBody.get()).contains("\"type\":\"CONTACT_REQUEST_RESOLVED\"");

        // Chỉ đúng HR A1 xem được liên hệ; HR A2 cùng công ty A và HR B1 công ty B đều vẫn bị khóa
        assertThat(contactAccessService.canSeeContact(companyA, hrA1, candidateId)).isTrue();
        assertThat(contactAccessService.canSeeContact(companyA, hrA2, candidateId)).isFalse();
        assertThat(contactAccessService.canSeeContact(companyB, hrB1, candidateId)).isFalse();
        assertThat(contactAccessService.resolveVisibleContactUserIds(companyA, hrA1, java.util.List.of(candidateId)))
                .containsExactly(candidateId);
        assertThat(contactAccessService.resolveVisibleContactUserIds(companyA, hrA2, java.util.List.of(candidateId)))
                .isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> contactAccessService.getContact(companyA, hrA2, candidateId))
                .isInstanceOf(ContactAccessService.ContactAccessDeniedException.class);

        // HR A2 cùng công ty vẫn có thể gửi yêu cầu riêng của chính mình
        requestLatch = new CountDownLatch(1);
        receivedBody.set(null);
        ContactRequest hrA2Request = contactAccessService.requestContactAccess(
                companyA, hrA2, candidateId, null, "HR A2 xin liên hệ riêng");
        assertThat(hrA2Request.getHrId()).isEqualTo(hrA2);
        assertThat(requestLatch.await(5, TimeUnit.SECONDS)).isTrue();

        // Mỗi lần HR A1 xem liên hệ chỉ ghi nhận access log, KHÔNG gửi thông báo in-app tới ứng viên
        requestLatch = new CountDownLatch(1);
        receivedBody.set(null);
        ContactAccessService.ContactResponse contact = contactAccessService.getContact(companyA, hrA1, candidateId);
        assertThat(contact.getEmail()).isEqualTo("cand@test.local");
        assertThat(contactAccessLogRepository.findByCompanyIdAndUserId(companyA, candidateId))
                .extracting(ContactAccessLog::getHrId)
                .contains(hrA1);
        assertThat(requestLatch.await(400, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(receivedBody.get()).isNull();
    }
}
