# Kế Hoạch Rà Soát & Sửa Lỗi Toàn Diện Hệ Thống (11 Microservices + 5 Trục Liên Service)

> **Phạm vi:**
> - **Phần I:** Rà soát chuyên sâu từng dòng mã nguồn của 11 microservice (`api-gateway`, `auth-service`, `profile-service`, `evidence-service`, `assessment-service`, `learning-service`, `job-service`, `recruitment-service`, `audit-service`, `notification-service`, `ai_career_service`).
> - **Phần II:** Rà soát chuyên sâu theo chiều ngang trên **5 trục tương tác liên service** (Contract/Gateway, Tuyển dụng & Offer, Thực tập IOC & Khiếu nại 2 vòng, Đồng bộ LMS/Chấm điểm/Learning/AI, Vòng đời tài khoản/GDPR & Topology phụ thuộc vòng).  
> **Tổng số hạng mục đã xác minh:** **171** (**22 Critical** · **67 High** · **60 Medium** · **22 Low**).  
> **Tiến độ:** `42 / 171` hoàn tất *(đã triển khai xong 7 Contract liên service + 4 hạng mục `api-gateway` `GW-01..04` + 14 hạng mục `auth-service` `AUTH-01..14` + 8 hạng mục `notification-service` `NOTI-01..08`)*.

---

## Mục Lục Nhanh

- [Bảng Tổng Hợp & Theo Dõi Tiến Độ](#bang-tong-hop)
- **Phần I — Rà Soát Từng Service (137 mục)**
  - [1. `ai_career_service` (23 mục)](#sec-ai-career)
  - [2. `api-gateway` (4 mục)](#sec-api-gateway)
  - [3. `auth-service` (14 mục)](#sec-auth)
  - [4. `profile-service` (18 mục)](#sec-profile)
  - [5. `evidence-service` (9 mục)](#sec-evidence)
  - [6. `assessment-service` (15 mục)](#sec-assessment)
  - [7. `learning-service` (12 mục)](#sec-learning)
  - [8. `job-service` (15 mục)](#sec-job)
  - [9. `recruitment-service` (14 mục)](#sec-recruitment)
  - [10. `audit-service` (5 mục)](#sec-audit)
  - [11. `notification-service` (8 mục)](#sec-notification)
- **Phần II — Rà Soát 5 Trục Tương Tác Liên Service (34 mục)**
  - [Trục 1 — Contract, Routing & API Gateway (6 mục)](#sec-axis-1)
  - [Trục 2 — Luồng Tuyển Dụng Trọn Vòng Đời & Offer (6 mục)](#sec-axis-2)
  - [Trục 3 — Luồng Thực Tập IOC, JD Nội Bộ & Khiếu Nại 2 Vòng (10 mục)](#sec-axis-3)
  - [Trục 4 — Luồng Đồng Bộ LMS/EXAM/PM, Chấm Điểm, Learning & AI Career (7 mục)](#sec-axis-4)
  - [Trục 5 — Vòng Đời Tài Khoản, GDPR Erasure & Service Topology (5 mục)](#sec-axis-5)
- [Lộ Trình Thực Thi Đề Xuất (Đợt A1 → A2 → B1–B4 → C)](#sec-roadmap)
- [Phân Công Công Việc Cho 4 Người](#sec-team-assignment)
- [5 Điểm Contract Liên Service Đã Chốt & Đã Triển Khai](#sec-frozen-contracts)
- [Tiêu Chí Nghiệm Thu Sau Mỗi Đợt](#sec-acceptance)

---

<a id="bang-tong-hop"></a>
## Bảng Tổng Hợp Theo Service

| # | Service / Trục | Critical | High | Medium | Low | Tổng | Tiến độ |
| :-: | :--- | :-: | :-: | :-: | :-: | :-: | :-: |
| 1 | [`ai_career_service`](#sec-ai-career) | 1 | 7 | 11 | 4 | **23** | `0 / 23` |
| 2 | [`api-gateway`](#sec-api-gateway) | 0 | 1 | 2 | 1 | **4** | `4 / 4` |
| 3 | [`auth-service`](#sec-auth) | 1 | 5 | 4 | 4 | **14** | `14 / 14` |
| 4 | [`profile-service`](#sec-profile) | 3 | 8 | 7 | 0 | **18** | `1 / 18` |
| 5 | [`evidence-service`](#sec-evidence) | 1 | 3 | 3 | 2 | **9** | `1 / 9` |
| 6 | [`assessment-service`](#sec-assessment) | 2 | 6 | 7 | 0 | **15** | `0 / 15` |
| 7 | [`learning-service`](#sec-learning) | 1 | 6 | 5 | 0 | **12** | `0 / 12` |
| 8 | [`job-service`](#sec-job) | 2 | 6 | 4 | 3 | **15** | `1 / 15` |
| 9 | [`recruitment-service`](#sec-recruitment) | 1 | 5 | 5 | 3 | **14** | `0 / 14` |
| 10 | [`audit-service`](#sec-audit) | 0 | 2 | 2 | 1 | **5** | `0 / 5` |
| 11 | [`notification-service`](#sec-notification) | 0 | 3 | 4 | 1 | **8** | `8 / 8` |
| | **Tổng Phần I (Đơn lẻ từng service)** | **12** | **52** | **54** | **19** | **137** | `29 / 137` |
| 12 | [**Phần II — Trục 1: Contract & API Gateway**](#sec-axis-1) | 1 | 2 | 2 | 1 | **6** | `2 / 6` |
| 13 | [**Phần II — Trục 2: Luồng Tuyển dụng & Offer**](#sec-axis-2) | 1 | 4 | 0 | 1 | **6** | `0 / 6` |
| 14 | [**Phần II — Trục 3: Luồng IOC, JD Nội bộ & Khiếu nại 2 vòng**](#sec-axis-3) | 3 | 5 | 2 | 0 | **10** | `4 / 10` |
| 15 | [**Phần II — Trục 4: Luồng LMS, Chấm điểm, Learning & AI**](#sec-axis-4) | 3 | 2 | 1 | 1 | **7** | `4 / 7` |
| 16 | [**Phần II — Trục 5: Vòng đời Tài khoản, GDPR & Topology**](#sec-axis-5) | 2 | 2 | 1 | 0 | **5** | `3 / 5` |
| | **Tổng Phần II (Liên service mới, đã lọc trùng)** | **10** | **15** | **6** | **3** | **34** | `13 / 34` |
| | **TỔNG TOÀN DỰ ÁN** | **22** | **67** | **60** | **22** | **171** | `42 / 171` |

---

<a id="sec-ai-career"></a>
## 1. `ai_career_service` (23 mục: 1 Critical · 7 High · 11 Medium · 4 Low)

### Critical
- [ ] **AI-01** `[CRITICAL]` **HikariCP Deadlock do HTTP/LLM trong `@Transactional` + `REQUIRES_NEW`**: `ConversationService.java:116-197`, `InterviewPracticeService.java:124-401`, `AIDraftService.java:117-140`, `AiUsageService.java:118-137`, `AiGatewayService.java:256-259`. Tách HTTP/LLM ra khỏi `@Transactional`, chỉ mở transaction ngắn quanh DB read/write và đẩy notification ra `afterCommit`.

### High
- [ ] **AI-02** `[HIGH]` **Mất oan quota khi LLM lỗi / JSON CV Draft hỏng**: `AiGatewayService.java:180-239`, `AIDraftService.java:212-246`. Bổ sung `refundQuota` / `refundDraftQuota` khi provider thất bại hoặc parse JSON lỗi `502`.
- [ ] **AI-03** `[HIGH]` **`@CreationTimestamp` trên `JobRecommendation.createdAt` làm hỏng vĩnh viễn cache 24h**: `JobRecommendation.java:45-47`, `CareerService.java:118-175`. Bỏ `@CreationTimestamp`, dùng `@PrePersist` để cho phép cập nhật `created_at` khi refresh cache (hết warning `HHH000502`).
- [ ] **AI-04** `[HIGH]` **Cho phép nộp lại đáp án vô hạn trong 300s & bỏ qua timer câu 2–5 trong Chat Interview**: `InterviewPracticeService.java:212-336`, `ConversationService.java:377-391`. Chặn nộp lại khi `alreadyAnswered == true`; tự động start timer câu `N+1` ngay khi phát câu tiếp theo.
- [ ] **AI-05** `[HIGH]` **`AiPiiMasker` che nhầm từ tiếng Việt thông dụng**: `AiPiiMasker.java:60-61` (`STREET_ADDRESS_PATTERN` biến *"con đường sự nghiệp"*, *"mạng xã hội"*, *"liên quan đến"* thành `[ADDRESS_DETAIL]`). Thêm word boundary Unicode và ngữ cảnh địa chỉ rõ ràng.
- [ ] **AI-06** `[HIGH]` **Thiếu HTTP Connect/Read Timeout trên `RestClient` ở 4 class**: `CandidateContextService.java:41-48`, `InterviewPracticeService.java:89-93`, `HttpAIDraftDataSource.java:42-49`, `HttpAIDraftCvWriter.java:31-34`. Gắn `SimpleClientHttpRequestFactory` (connect 3s / read 8s).
- [ ] **AI-07** `[HIGH]` **OOM risk tại `AdminAiService.getUsageSummary`**: `AdminAiService.java:125-184` tải toàn bộ `AiLog` (cả cột `TEXT` `prompt_masked`, `response`) lên RAM, không giới hạn ngày. Chuyển sang JPQL/SQL aggregate projection + giới hạn tối đa 90 ngày.
- [ ] **AI-08** `[HIGH]` **Race condition quota ở `InterviewPracticeService` & `AiUsageService`**: `InterviewPracticeService.java:124-150`, `AiUsageService.java:118-174`. Dùng atomic DB upsert/conditional update cho `AiUsage`/`AiDraftUsage` và khóa khi tạo phiên luyện phỏng vấn.

### Medium
- [ ] **AI-09** `[MEDIUM]` `CareerService.java:114` dùng `jobs.size() <= 5` thay vì `index < 5` → mặc định `limit=10` không bao giờ gọi AI giải thích.
- [ ] **AI-10** `[MEDIUM]` `CareerService.java:142-175` lưu nhầm thông báo bảo trì / fallback tạm thời vào cache 24h.
- [ ] **AI-11** `[MEDIUM]` `CareerService.java:162-175` race condition unique constraint `uk_job_recommendations_user_job` gây HTTP 500 khi 2 tab tải song song.
- [ ] **AI-12** `[MEDIUM]` `PromptInjectionGuard.java:28` chặn nhầm dòng `Developer:`, `System:`, `Assistant:` trong CV/JD hợp lệ (400 + cảnh báo Admin giả).
- [ ] **AI-13** `[MEDIUM]` `AiPiiMasker.maskJson()` (`AiPiiMasker.java:113-135`) bỏ lọt PII dạng cặp key-value JSON (`dob`, `gender`, `studentId`, `bankAccount`).
- [ ] **AI-14** `[MEDIUM]` `InternalAiStatsController.java:68-86` trộn counter `AiMetrics` cộng dồn lifetime với cửa sổ `windowHours`, làm sai `fallbackRatePercent`.
- [ ] **AI-15** `[MEDIUM]` `AiConfigService.java:83-163` mượn DB connection cả khi cache hit 30s; cập nhật cache & gửi thông báo trước commit (`finishPractice` tương tự).
- [ ] **AI-16** `[MEDIUM]` `AIDraftService.java:142-155` `accept`/`discard` thiếu `@Transactional` và khóa trạng thái (nguy cơ ghi đè CV 2 lần).
- [ ] **AI-17** `[MEDIUM]` `ConversationService.java:232-265` chạy `Thread.sleep(15)` trên `aiExecutor` chung với `CareerService`; `AiGatewayService.java:135-137` gọi lặp `GET /api/v1/profiles/me` nhiều lần mỗi request.
- [ ] **AI-18** `[MEDIUM]` `GeminiProvider.java:48-53` không escape regex `Matcher.quoteReplacement`; `UpdateAiConfigRequest.model` thiếu `@Size(max=120)` + allowlist; `AIProviderConfiguration.java:36-43` bỏ qua `app.ai.gemini.model`; `HttpRecommendationDataSource.isExpired()` (`:228-246`) lệch UTC+7; `AbstractHttpAIProvider.java:58-76` NPE khi `userPrompt == null`.
- [ ] **AI-19** `[MEDIUM]` `SubmitAnswerRequest.java:3-5` thiếu `@Size` cho `answer`; `JwtTokenProvider.java:25-56` chưa `.trim()` secret và chưa chặn `tokenUse=refresh`.

### Low
- [ ] **AI-20** `[LOW]` `ConversationService.splitIntoChunks` (`:500-508`) cắt theo `char` làm hỏng emoji UTF-16.
- [ ] **AI-21** `[LOW]` `RecommendationExplanation.limitWords` (`:46-53`) chỉ giới hạn 60 từ, chưa chặn `<= 1000` ký tự của `VARCHAR(1000)`.
- [ ] **AI-22** `[LOW]` `AiMetrics.java:108-119` rò rỉ cardinality Micrometer theo tag `date`; thiếu index FK `chat_conversations(practice_id)` (`V2:10`).
- [ ] **AI-23** `[LOW]` `MockProvider.java:104` tìm `"kỹ năng đạt"` thay vì `"kỹ năng khớp"`; `RecruitmentMatchScoreController.java:58-66` chưa `.trim()` internal token; `HttpAIDraftDataSource.java:95-177` bọc đè `ResponseStatusException`; `InterviewPracticeService.java:287` set `timedOut=true` dù `autoSubmitted` trước `deadlineAt`.

---

<a id="sec-api-gateway"></a>
## 2. `api-gateway` (4 mục: 0 Critical · 1 High · 2 Medium · 1 Low)

### High
- [x] **GW-01** `[HIGH]` **Thiếu Downstream HTTP Connect/Read Timeout**: `application.yaml:22-302`, `ApiGatewayApplication.java:10-18`. Cấu hình `spring.cloud.gateway.server.webmvc.http-client.connect-timeout` & `read-timeout` để 1 service bị treo không làm cạn kiệt Tomcat thread pool của cả gateway.

### Medium
- [x] **GW-02** `[MEDIUM]` **Trùng 2 Trace Filter ở `HIGHEST_PRECEDENCE` (`TraceCorrelationFilter` + `TraceContextFilter`)**: `TraceCorrelationFilter.java:29-142`, `TraceContextFilter.java:27-160`. Gây ghi đè `X-Correlation-Id`/`traceparent`, double-log, mất MDC và cho phép spoofing `X-User-Id`/`X-User-Role` vào log trước khi JWT được xác thực.
- [x] **GW-03** `[MEDIUM]` **`POST /api/v1/auth/refresh` bị lọt khỏi bucket Rate Limit nhạy cảm (20 req/phút)**: `RateLimitFilter.java:41-44, 239-248`. Bổ sung `/api/v1/auth/refresh` và `/auth/refresh` vào `SENSITIVE_AUTH_PATH`.

### Low
- [x] **GW-04** `[LOW]` `MaintenanceModeFilter.java:35-62` cho phép mọi request `/api/v1/admin/**` bỏ qua cổng bảo trì 503 kể cả khi chưa đăng nhập hoặc không phải `ADMIN`.

---

<a id="sec-auth"></a>
## 3. `auth-service` (14 mục: 1 Critical · 5 High · 4 Medium · 4 Low)

### Critical
- [x] **AUTH-01** `[CRITICAL]` **Refresh Token Rotation không thu hồi token cũ (Replay vô hạn 7 ngày)**: `AuthController.java:176-240`. Bắt buộc gọi `tokenRevocationService.revokeRefreshToken(jti, claims.getExpiration())` ngay khi cấp cặp token mới.

### High
- [x] **AUTH-02** `[HIGH]` **TTL key Redis `auth:revoked-before` chỉ 8h trong khi Refresh Token sống 7 ngày**: `TokenRevocationService.java:42-62`, `JwtTokenProvider.java:32`. Tăng TTL của `auth:revoked-before:<userId>` lên bằng tối thiểu `refreshExpirationSeconds` (7 ngày) để token đã thu hồi không "sống lại" sau 8 giờ.
- [x] **AUTH-03** `[HIGH]` **HTTP & SMTP đồng bộ bên trong `@Transactional` (cạn pool & giữ row lock)**: `SsoService.java:70-88` (`lmsClient.verifyTicket`), `HrAuthService.java:76-152, 233-253` (`PESSIMISTIC_WRITE` + Argon2 + `notificationTemplateClient` + SMTP `mailSender.send`). Tách các lời gọi mạng/SMTP ra ngoài transaction.
- [x] **AUTH-04** `[HIGH]` **`REQUIRES_NEW` lồng trong `@Transactional` ở `SsoService` (nguy cơ Deadlock HikariCP)**: `SsoService.java:70, 111, 146, 165`, `SsoTicketConsumptionService.java:32`, `LoginHistoryService.java:59`. Bỏ `@Transactional` bao ngoài ở `authenticateWithTicket` và gom DB write vào transaction ngắn sau khi verify ticket.
- [x] **AUTH-05** `[HIGH]` **`GET /api/v1/auth/internal/settings/{key}` không thể gọi bằng Internal Token (luôn 401)**: *(Đã xong theo Contract 1)* `InternalUserLookupController.java:58-66`, `JwtAuthenticationFilter.java`, `SecurityConfig.java`. Đã bổ sung `/api/v1/auth/internal/settings/**` vào whitelist internal token.
- [x] **AUTH-06** `[HIGH]` **Side-effect (Redis revocation/settings, email, notification) chạy trước khi DB commit**: `HrAuthService.java:176-322`, `UserAccountAdminService.java:219-425`, `HrAccountAdminService.java:159-296`, `SystemSettingService.java:111-150`. Đẩy toàn bộ sang `TransactionSynchronization.afterCommit()`.

### Medium
- [x] **AUTH-07** `[MEDIUM]` `InternalUserLookupController.issueMentorSession` (`:207-249`): NPE/`StringIndexOutOfBoundsException` nếu email thiếu `@`, thiếu `nextValidIssuedAt`, không kiểm tra hết hạn `lockedUntil`.
- [x] **AUTH-08** `[MEDIUM]` `UserAccountAdminService.java:255-258, 381-384`: Kiểm tra "không được khóa/hạ quyền Admin cuối cùng" không atomic (2 request đồng thời có thể khóa cả 2 Admin cuối).
- [x] **AUTH-09** `[MEDIUM]` `AuthController.java:48, 52, 369-388`: Cookie `rikkei_refresh_token` hardcode `Path=/api/v1/auth`, làm hỏng refresh/logout khi gọi qua `/auth/*`.
- [x] **AUTH-10** `[MEDIUM]` Production hardening: `application.yaml:25-31, 69-70, 152-167` (`ddl-auto: update` không override sang `validate` ở `prod`, `show-details: always`), `SecurityConfig.java:135-138` mở `/actuator/**` & `/h2-console/**` ở mọi profile.

### Low
- [x] **AUTH-11** `[LOW]` `SsoService.java:144-167` chặn vĩnh viễn user bị khóa tạm 15 phút dù `lockedUntil` đã hết hạn.
- [x] **AUTH-12** `[LOW]` `JwtTokenProvider.validateToken()` (`:139-149`) chưa từ chối token `type == "grafana-sso"`.
- [x] **AUTH-13** `[LOW]` `CompletableFuture.runAsync` kèm `Thread.sleep` chạy trên `ForkJoinPool.commonPool()` (`AuditLogClient`, `InAppNotificationClient`, `SmtpEmailService`, `HrAccountAdminService`, `UserAccountAdminService`).
- [x] **AUTH-14** `[LOW]` Thiếu lịch dọn định kỳ cho `used_sso_tickets`, `password_reset_tokens`, `login_history`.

---

<a id="sec-profile"></a>
## 4. `profile-service` (18 mục: 3 Critical · 8 High · 7 Medium · 0 Low)

### Critical
- [ ] **PROF-01** `[CRITICAL]` **Thiếu `@GeneratedValue` / `@PrePersist` trên `ContactRequest` và `ContactAccessLog`**: `ContactRequest.java:14-16`, `ContactAccessLog.java:14-16`, `ContactAccessService.java:126-189`. Gây crash `IdentifierGenerationException` trên mọi yêu cầu mở khóa/xem liên hệ!
- [ ] **PROF-02** `[CRITICAL]` **Public CV & Public Internship làm lộ PII thô (`email`, `phone`, `address`, `dob`) và bỏ qua `CandidateProfile.visibility`**: `CVService.java:159-192, 502-516, 651-656`, `ProfileDataService.java:46-76`, `InternshipSyncService.java:260-273`. Che/ẩn PII trên Public CV theo chính sách UT-03 và chặn truy cập khi `visibility != PUBLIC`.
- [ ] **PROF-03** `[CRITICAL]` **`DataSyncService.syncAllCandidates` giữ 1 `@Transactional` khổng lồ cho toàn bộ ứng viên + HTTP + self-invocation**: `DataSyncService.java:72-269`. Tách transaction theo từng user và tách lời gọi `ExternalMockClient` / `AssessmentServiceClient` / `NotificationClient` ra ngoài transaction.

### High
- [ ] **PROF-04** `[HIGH]` **Lỗ hổng phân quyền tải file chứng chỉ & MinIO (fail-open + bỏ qua ảnh JPG/PNG)**: `FileController.java:108-220`, `SecurityConfig.java:98`. Sửa fail-open thành fail-closed, kiểm tra quyền cho mọi object MinIO (không chỉ `cvs/*.pdf`), không cho HR/Mentor tùy tiện tải chứng chỉ của hồ sơ `PRIVATE`.
- [ ] **PROF-05** `[HIGH]` **`ContactAccessService.requestContactAccess` crash `IncorrectResultSizeDataAccessException` sau khi có đơn `REJECTED` + thiếu lock**: `ContactAccessService.java:115-160`, `ContactRequestRepository.java:14`. Đổi sang `findTopBy...OrderByCreatedAtDesc` hoặc partial unique index + thêm `@Version`.
- [ ] **PROF-06** `[HIGH]` **`ContactAccessService.canSeeContact` / `getContact` gọi HTTP đồng bộ trong `@Transactional` (và gọi đúp `hasApplication`)**: `ContactAccessService.java:86-113, 162-179`.
- [ ] **PROF-07** `[HIGH]` **`CandidateDirectoryController.listCandidates` dùng `findAll()` + N+1 HTTP/DB calls cho từng hồ sơ**: `CandidateDirectoryController.java:70-90`. Chuyển sang query phân trang DB + batch check contact access.
- [ ] **PROF-08** `[HIGH]` **`LmsClient` & `AuthClient` thiếu HTTP timeout + `ProfileCommandService.getOrCreateProfile` gọi `.block()` trong `@Transactional`**: `LmsClient.java:18-42`, `LmsProfileService.java:26-37`, `AuthClient.java:24-45`, `ProfileCommandService.java:46-81`.
- [ ] **PROF-09** `[HIGH]` **`CVService` tạo PDF giữ `@Transactional` qua HTTP/MinIO/iText + decode Base64 `data:image/` không giới hạn dung lượng**: `CVService.java:473-516, 1083-1089, 1126-1166`.
- [ ] **PROF-10** `[HIGH]` **Unbounded `findAll()` ở `StaffSyncController` (`:149-154`), `ContactAccessService` (`:361, 391, 395`), `InternalCandidateSearchController` (`:63-68`)**: Bổ sung phân trang DB và chunking `IN` clause.
- [ ] **PROF-11** `[HIGH]` **CORS `*` + `allowCredentials=true` và `/actuator/**` mở công khai với `show-details: always` ở `prod`**: `SecurityConfig.java:53-62, 101`, `application.yaml:98, 122-145`.

### Medium
- [ ] **PROF-12** `[MEDIUM]` `ContactController.java:164-166` fallback `companyId = hrId` khi thiếu header `X-Company-Id`.
- [ ] **PROF-13** `[MEDIUM]` Thực tập trạng thái `REMOVED` vẫn lọt vào CV preview, AI CV snapshot, danh sách Mentor và trang chi tiết: `InternalAssessmentBridgeController.java:240-315`, `InternalCvDraftController.java:203-208`, `ProfileDataService.java:105-161`, `InternshipSyncService.java:209, 255`.
- [ ] **PROF-14** `[MEDIUM]` `DataSyncService.java:204-224, 362, 459`: Không chống chạy trùng `triggerBackgroundSyncIfStale` cho cùng user; lệch thang điểm LMS (`* 10` vs `<= 10 ? * 10 : score`).
- [ ] **PROF-15** `[MEDIUM]` `InternshipController.java:58-92` bỏ qua `X-User-Role` khi gọi `visibility.canViewProfile`, khiến `STAFF`/`ADMIN` bị 404 với hồ sơ chưa công khai.
- [x] **PROF-16** `[MEDIUM]` `ProfileCommandService.eraseProfile`: *(Đã xong theo Contract 2)* Đã bổ sung xóa toàn bộ các bảng dữ liệu hồ sơ (`internships`, `internship_tasks`, `external_records`, `manual_overrides`, `contact_requests`, `contact_access_logs`, `mentor_candidate_assignments`, `profile_reviews`, `profile_edits`, `files`).
- [ ] **PROF-17** `[MEDIUM]` HTTP calls bên trong `@Transactional` ở `InternshipSyncService.java:46-119`, `VisibilityService.java:152-265`, `InternalCvDraftController.java:41-70`.
- [ ] **PROF-18** `[MEDIUM]` Race condition giới hạn `MAX_CVS_PER_USER` ở `CVService.createCV` (`:199-229`); `PortfolioService.java:133-265` không kiểm tra ID trùng khi reorder + N+1 media query.

---

<a id="sec-evidence"></a>
## 5. `evidence-service` (9 mục: 1 Critical · 3 High · 3 Medium · 2 Low)

### Critical
- [ ] **EVID-01** `[CRITICAL]` **PostgreSQL CHECK constraint của `evidence_reports.status` từ chối `'FORWARDED_TO_MENTOR'`**: `V1__init_evidence.sql:11`, `V4__add_mentor_forwarding_to_evidence_reports.sql`, `EvidenceReportService.java:132`. Tạo Flyway migration cập nhật `CHECK (status IN ('OPEN', 'FORWARDED_TO_MENTOR', 'RESOLVED', 'REJECTED'))` — hiện toàn bộ luồng Admin chuyển báo sai cho Mentor bị lỗi `23514` trên PostgreSQL!

### High
- [ ] **EVID-02** `[HIGH]` **Thiếu `@Version` / khóa ghi & race condition trùng đơn báo sai ở `EvidenceReport` / `ViolationReport`**: `EvidenceReport.java`, `ViolationReport.java`, `EvidenceReportService.java:55-360`. Thêm `@Version`, partial unique index cho báo sai đang mở, tránh double-mutation sang `assessment-service` / `job-service` / `auth-service`.
- [ ] **EVID-03** `[HIGH]` **HTTP đồng bộ (kèm retry `Thread.sleep`) bên trong `@Transactional` gây cạn pool & split-brain khi rollback**: `EvidenceReportService.java:119-402`, `InternComplaintService.java:48-589`, `AuditEventClient.java:101-125`, `NotificationClient.java:85-115`. Đẩy audit & notification sang `afterCommit` async, tách bước gọi downstream khỏi transaction mở dài.
- [ ] **EVID-04** `[HIGH]` **`InternComplaintService` dùng `findAllByOrderByUpdatedAtDesc()` không phân trang + N+1 query lịch sử**: `InternComplaintService.java:399-424, 591-656`. Chuyển sang Specification + Pageable DB và batch-load histories theo `complaintId IN (...)`.

### Medium
- [ ] **EVID-05** `[MEDIUM]` `EvidenceReportService.createEvidenceReport` (`:43-49`) fail-open khi `assessment-service` lỗi/404, cho phép ứng viên tạo báo sai cho `evidenceId` không thuộc về mình.
- [ ] **EVID-06** `[MEDIUM]` `InternComplaintController.cancelComplaint` (`:160`) thiếu `@Valid` trên `@RequestBody CancelComplaintRequest`.
- [ ] **EVID-07** `[MEDIUM]` `InternComplaintService.mentorProposeResolution` (`:220-231`) âm thầm chấp nhận `replacementUserId` không tồn tại.

### Low
- [x] **EVID-08** `[LOW]` `InternalEvidenceErasureController.java:41-61`: *(Đã xong theo Contract 2)* Đã ẩn danh `actor_name` / `replacement_user_name` trong `intern_complaint_histories`.
- [ ] **EVID-09** `[LOW]` `InternComplaintService.java:147-502` hardcode `actorRole = "STAFF"` trong history kể cả khi người thao tác là `ADMIN`.

---

<a id="sec-assessment"></a>
## 6. `assessment-service` (15 mục: 2 Critical · 6 High · 7 Medium · 0 Low)

### Critical
- [ ] **ASSESS-01** `[CRITICAL]` **IDOR — Bất kỳ Mentor nào cũng có thể tạo & nộp phiếu đánh giá `TEMPLATE` cho bất kỳ ứng viên nào**: `MentorEvaluationService.java:160-241`. Bổ sung kiểm tra quan hệ phân công Mentor–Candidate cho chế độ `TEMPLATE` giống như `JD_SKILL`.
- [ ] **ASSESS-02** `[CRITICAL]` **`AdminScoreWeightService.updateWeights` chạy recompute toàn hệ thống + `3 * N` HTTP đồng bộ trong 1 `@Transactional`**: `AdminScoreWeightService.java:55-102`, `SkillRecomputeService.java:28, 113-121`, `BadgeEvaluationService.java:56-100, 254-301` (gọi đúp `getInternshipSummary` 2 lần/user!). Tách recompute toàn hệ thống sang tác vụ nền bất đồng bộ theo batch sau khi commit trọng số và gộp 2 lần gọi `getInternshipSummary` thành 1.

### High
- [ ] **ASSESS-03** `[HIGH]` **IDOR — Bất kỳ Mentor nào cũng đọc được toàn bộ phiếu đánh giá của ứng viên không thuộc mình quản lý (kể cả hồ sơ `PRIVATE`)**: `CompetencyProfileController.java:97-108`, `MentorEvaluationService.java:594-612`.
- [ ] **ASSESS-04** `[HIGH]` **Mất kết nối tạm thời tới `profile-service` tự động thu hồi nhầm toàn bộ huy hiệu `AUTO` đang có**: `ProfileServiceClient.java:173-189`, `BadgeEvaluationService.java:95-137`. Phân biệt rõ lỗi kết nối/timeout (`Optional.empty()` → bỏ qua đánh giá lại rule IOC) với trạng thái thực sự không có task thực tập.
- [ ] **ASSESS-05** `[HIGH]` **HTTP đồng bộ trước DB commit trong `@Transactional`**: `SkillRecomputeService.java:118-120`, `AdminSkillAdjustmentController.java:114-178`, `AdminBadgeService.java:125-133`, `MentorEvaluationService.java:160-838`. Đẩy `markStaleForUser` ra `afterCommit` và tách HTTP read ra trước transaction.
- [ ] **ASSESS-06** `[HIGH]` **Race condition ở Self-Assessment cooldown 7 ngày, Evaluation Submit, và Badge Auto-Grant**: `SelfAssessmentService.java:125-134`, `MentorEvaluationService.java:185-440`, `BadgeEvaluationService.java:118-131` (xung đột unique index `uq_profile_badges_active` làm rollback cả recompute điểm!).
- [ ] **ASSESS-07** `[HIGH]` **Bỏ qua kiểm tra quyền sở hữu Mentor trong `InternalEvidenceController` khi `sourceRef` null/không parse được**: `InternalEvidenceController.java:118-121, 211-225` (sửa thành fail-closed).
- [ ] **ASSESS-08** `[HIGH]` **`initializeDefaultWeights` và `updateSingleWeight` luôn lỗi do DB trigger `trg_score_weights_sum` (`SUM=100`)**: `AdminScoreWeightService.java:134-171`, `V3__scoring_and_adjustments_schema.sql:20-32`. Dùng batch insert 1 câu lệnh (hoặc `DEFERRABLE INITIALLY DEFERRED` constraint trigger) và bỏ/chặn sửa đơn lẻ vi phạm tổng 100.

### Medium
- [ ] **ASSESS-09** `[MEDIUM]` N+1 query ở `SkillProfileController.java:105-111`, `InternalAssessmentController.java:169-182`, `InternalSkillScoreController.java:66-76`.
- [ ] **ASSESS-10** `[MEDIUM]` `MentorTaskService.java:352, 384-385`: Tính sai `acceptedTasks` (1/10 task có điểm báo 100%) và bỏ qua tham số `batchId`.
- [ ] **ASSESS-11** `[MEDIUM]` `AdminSkillService.java:87-105` & `AdminEvaluationTemplateService.java:352-377`: Thiếu kiểm tra đủ bảng FK trước khi hard-delete (gây lỗi FK 409 thay vì soft-deactivate).
- [ ] **ASSESS-12** `[MEDIUM]` `AdminEvaluationTemplateService.java:111-130, 454-471`: Cho phép tạo/xóa để lại template `active=true` có 0 tiêu chí.
- [ ] **ASSESS-13** `[MEDIUM]` Lỗi phân biệt hoa/thường khi validate trùng ở `AdminSkillService.java:41, 67` & `AdminScoreWeightService.java:188, 198`.
- [ ] **ASSESS-14** `[MEDIUM]` `AdminChangeLogService.java:115-131`: Lọc `adminName` in-memory sau khi phân trang DB làm sai `totalElements`/`totalPages`.
- [ ] **ASSESS-15** `[MEDIUM]` *(Phần GDPR `score_adjustments` & `evaluations` đã xong theo Contract 2; còn lại:)* `InternalEvidenceController.java:176-198` thiếu validate `score` (0..100) & `courseId` length.

---

<a id="sec-learning"></a>
## 7. `learning-service` (12 mục: 1 Critical · 6 High · 5 Medium · 0 Low)

### Critical
- [ ] **LEARN-01** `[CRITICAL]` **Nested `REQUIRES_NEW` (`analyzeGap`) bên trong `@Transactional` + HTTP đồng bộ (`LearningNotificationClient` retry `Thread.sleep`) → HikariCP Deadlock & Side-effect trước commit**: `LearningPathServiceImpl.java:58-211`, `CourseSuggestionServiceImpl.java:71-411`, `GapAnalysisServiceImpl.java:50-60`, `LearningNotificationClient.java:42-99`. Tách HTTP/LMS/notification khỏi transaction và bỏ lồng `REQUIRES_NEW`.

### High
- [ ] **LEARN-02** `[HIGH]` **Race condition ở `generateLearningPath` tạo 2 row `ACTIVE` làm hỏng vĩnh viễn `GET /learning-path` (HTTP 500)**: `LearningPathServiceImpl.java:97-182`, `V4__init_dt03_learning_paths.sql`. Thêm partial unique index `(user_id) WHERE status = 'ACTIVE'` + khóa/xử lý idempotent.
- [ ] **LEARN-03** `[HIGH]` **TOCTOU race ở `enrollCourse` → ghi danh đúp sang LMS & trả HTTP 500**: `CourseSuggestionServiceImpl.java:228-252`, `GlobalHandleException.java:22-105`. Thêm handler `DataIntegrityViolationException` → `409 Conflict` và khóa theo `(userId, lmsCourseId)`.
- [ ] **LEARN-04** `[HIGH]` **Race condition `refreshEnrollments` giữa user bấm thủ công và `DailyEnrollmentSyncJob`**: `CourseSuggestionServiceImpl.java:296-411`, `DailyEnrollmentSyncJob.java:29-63`. Dùng khóa bi quan (`FOR UPDATE`) hoặc conditional status update để chống bắn đúp `syncLmsSkillEvidence` & notification.
- [ ] **LEARN-05** `[HIGH]` **Unbounded `findAll()` + phân trang in-memory ở `StaffUpskillingServiceImpl`**: `StaffUpskillingServiceImpl.java:118-145, 297-305`. Chuyển sang phân trang DB & aggregate query.
- [ ] **LEARN-06** `[HIGH]` **Dữ liệu `gap_results` cũ không xóa khi đổi target / phân tích JD làm sai lệch báo cáo Staff & Top Missing Skills**: `GapAnalysisServiceImpl.java:138`, `StaffUpskillingServiceImpl.java:136-339`, `GapResultRepository.java:22`. Lọc theo `targetId` hiện tại và dùng `COUNT(DISTINCT g.userId)`.
- [ ] **LEARN-07** `[HIGH]` **Tính sai Readiness (0% hoặc 100% `COMPLETED` cho người chưa từng phân tích gap) & đếm thiếu `ENROLLED` ở `StaffUpskillingServiceImpl`**: `StaffUpskillingServiceImpl.java:237-321`.

### Medium
- [ ] **LEARN-08** `[MEDIUM]` `MentorLearningPathController.java:42-48`, `JobServiceClient.java:103-138`: Mentor thực tập IOC bị 403 khi xem lộ trình học vì chỉ kiểm tra danh sách Private JD từ `job-service` mà bỏ qua phân công IOC ở `profile-service`.
- [ ] **LEARN-09** `[MEDIUM]` `CourseSuggestionServiceImpl.java:354-366`: Không bao giờ đồng bộ trạng thái `FAILED` hay `ENROLLED -> IN_PROGRESS` từ LMS.
- [ ] **LEARN-10** `[MEDIUM]` NPE tiềm ẩn ở `StaffUpskillingServiceImpl.java:233` (sort `fullName` null) và `CourseSuggestionServiceImpl.java:319` (`toMap` key null).
- [ ] **LEARN-11** `[MEDIUM]` N+1 lazy-loading `entity.getSkills()` ở `TargetPositionServiceImpl.getAllPositions` (`:24-28`).
- [ ] **LEARN-12** `[MEDIUM]` `UserContextHelper.java:42, 85, 121` chỉ đọc claim `"role"` số ít, bỏ qua mảng `"roles"`.

---

<a id="sec-job"></a>
## 8. `job-service` (15 mục: 2 Critical · 6 High · 4 Medium · 3 Low)

### Critical
- [ ] **JOB-01** `[CRITICAL]` **`JobService.approveJob()` gửi nhầm thông báo `JOB_REJECTED` ("bị từ chối ... Lý do: null") cho HR & Mentor trên MỌI lần duyệt tin!**: `JobService.java:1260-1296` (lỗi copy-paste từ `rejectJob()`). Xóa ngay khối thông báo `JOB_REJECTED` thừa trong `approveJob()`.
- [x] **JOB-02** `[CRITICAL]` **API nội bộ khóa công ty (`POST /api/v1/jobs/internal/companies/{id}/lock`) luôn thất bại khi công ty có ≥ 1 HR đang hoạt động**: *(Đã xong theo Contract 1)* `RestAuthClient.lockHrAccount` và `unlockHrAccount` đã đổi sang `allowInternalToken = true`.

### High
- [ ] **JOB-03** `[HIGH]` **IDOR vượt rào `targetHrId` trong `InternalProposalService`**: `InternalProposalService.java:679-804, 1245-1255` (`by-job/{jobId}` và `postMessage` không kiểm tra `targetHrId`; `postMessage` còn bắn notification trước khi `getProposalDetail` ném 404).
- [ ] **JOB-04** `[HIGH]` **HR sửa được danh sách ứng viên trên Private JD đang `PENDING` và vượt qua kiểm tra `targetHrId` / `hrModified`**: `JobService.java:1762-1784`. Chặn trạng thái `PENDING` và gọi `verifyHrCanManageProposedJob` + `markProposalHrModified`.
- [ ] **JOB-05** `[HIGH]` **Split-brain giữa `job-service` và `auth-service` khi khóa/mở khóa công ty gặp lỗi giữa chừng**: `CompanyService.java:344-454`. Tách HTTP gọi `auth-service` khỏi transaction dài và bổ sung cơ chế bù/retry an toàn.
- [ ] **JOB-06** `[HIGH]` **Nhiễm độc cache `match_scores = 0.0` (`stale=false`) khi `profile-service` lỗi tạm thời + race condition PK trả 409 trên GET**: `CandidateSearchService.java:89-106, 250-291`, `RestPublicCandidateClient.java:129-146`. Không ghi cache `0.0` khi upstream lỗi và dùng upsert an toàn cho `match_scores`.
- [ ] **JOB-07** `[HIGH]` **Internal match endpoint (`GET /api/v1/jobs/internal/{id}/match/{userId}`) luôn trả 404 với `PRIVATE` JD**: `MatchController.java:55-74`, `MatchService.java:103-147`. Cho phép internal call tính điểm cho Private JD.
- [ ] **JOB-08** `[HIGH]` **Hàng loạt HTTP đồng bộ & notification trước commit bên trong `@Transactional`**: `JobService.java`, `InternalProposalService.java`, `InvitationService.java`, `ComplaintExecutionService.java`, `CompanyService.java`, `MatchService.java`. Chuyển notification sang `afterCommit` async và tách HTTP read/write khỏi DB transaction.

### Medium
- [ ] **JOB-09** `[MEDIUM]` Thiếu `@Version` / khóa hàng cho chuyển trạng thái `Job`, `InternalProposal`, `ComplaintExecution` (`JobService.java:1228-1370`, `ComplaintExecutionService.java:201-268`, `InternalProposalService.java:466-828`).
- [ ] **JOB-10** `[MEDIUM]` Lỗ hổng nghiệp vụ: `approveJob` không kiểm tra `Company != LOCKED`; `applyMentorAssignment` (`:1933-1945`) fail-open khi mentor không tồn tại; `InvitationService.invite` (`:67-86`) không chặn `PRIVATE` JD / JD quá hạn; `closeJob` (`:871-880`) không kiểm tra `verifyHrCanManageProposedJob`.
- [ ] **JOB-11** `[MEDIUM]` Thiếu `flush()` giữa `jobSkillRepository.deleteByJobId(...)` và `saveJobSkills(...)` (`JobService.java:456-457, 554-555`).
- [ ] **JOB-12** `[MEDIUM]` OOM & N+1: `JobViewRepositoryImpl.findViewTimestamps` tải toàn bộ `viewed_at` vào RAM thay vì `GROUP BY`; `CandidateSearchService.java:294` không chunk `IN (:userIds)`; N+1 ở `getHrJobs`, `listStaffJobs`, `mapProposalList`, `getCandidateJds`, `JobSummaryService`, `SavedJobService`, `InvitationService`.

### Low
- [ ] **JOB-13** `[LOW]` Rò rỉ `ThreadLocal` `MatchService.LAST_COMPUTE_SOURCE` ở `MatchController.matchCandidate` & `matchCandidateInternal` (`:72, 113`).
- [ ] **JOB-14** `[LOW]` `/actuator/**` mở công khai với `show-details: always` (`SecurityConfig.java:46`, `application.yaml:83, 146`).
- [ ] **JOB-15** `[LOW]` Rác file logo cũ trên ổ đĩa khi thay logo hoặc rollback (`CompanyService.java:659-676`).

---

<a id="sec-recruitment"></a>
## 9. `recruitment-service` (14 mục: 1 Critical · 5 High · 5 Medium · 3 Low)

### Critical
- [ ] **REC-01** `[CRITICAL]` **Link đánh giá không xác thực (`GET /evaluate/{token}`) cho phép replay cấp `MENTOR` JWT vô hạn 7 ngày + fallback `PM_SERVICE_KEY:pm-service-key` ở `prod`**: `SecurityConfig.java:50-52`, `EvaluationLinkService.java:132-182`, `application.yaml:82, 147-170`. Bắt buộc `PM_SERVICE_KEY` không có default ở `prod`, thu hồi/vô hiệu hóa link sau khi sử dụng hoặc giới hạn scope token chỉ cho phép đúng phiếu đánh giá đó.

### High
- [ ] **REC-02** `[HIGH]` **Race condition đặt trùng ca phỏng vấn (Double-Booking)**: `InterviewScheduleService.java:461-618`, `InterviewRound.java`, `InterviewSlot.java`, `V2`. Khóa bi quan `PESSIMISTIC_WRITE` trên `InterviewRound` / `InterviewSlot` + thêm partial unique index `(round_id) WHERE status = 'SCHEDULED'` và unique trên `slot_id`.
- [ ] **REC-03** `[HIGH]` **Ứng viên vẫn chọn được ca phỏng vấn trên đơn đã `WITHDRAWN` hoặc `REJECTED`**: `InterviewScheduleService.java:461-516`, `RecruitmentService.java:386-508`. Hủy cả `OPEN` slots khi withdraw/reject và bắt buộc `pickSlot` kiểm tra `recruitment.status == INTERVIEW`.
- [ ] **REC-04** `[HIGH]` **Lệch trạng thái Recruitment–Offer (chuyển thẳng `OFFER -> HIRED/REJECTED` để lại Offer `SENT`, ứng viên có thể bấm `declineOffer` đảo `HIRED -> REJECTED`)**: `RecruitmentTransitionPolicy.java:16`, `RecruitmentService.java:394-447`, `OfferService.java:306-371`. Đồng bộ trạng thái Offer + chặn `declineOffer` nếu `recruitment.status != OFFER`.
- [ ] **REC-05** `[HIGH]` **Tin cậy và chuyển tiếp nguyên văn header `X-User-Id` / `X-User-Role` từ client sang `job-service`**: `RecruitmentController.java`, `BoardController.java`, `HrJobApplicantsController.java`, `OfferController.java`, `InterviewScheduleController.java`, `JobServiceClient.java:61-66`. Luôn lấy `actor.id()` / `actor.role()` từ JWT `UserPrincipal` đã xác thực.
- [ ] **REC-06** `[HIGH]` **HTTP, SMTP, ghi file disk 10–200MB và side-effect (PM enrollment, notification) bên trong `@Transactional` trước commit**: `OfferService.java`, `InterviewScheduleService.java`, `RecruitmentService.java`, `InternshipPlacementService.java`, `InternshipBatchService.java`, `EvaluationLinkService.java`, `InterviewRecordingService.java`. Tách I/O nặng & HTTP/SMTP ra ngoài transaction, xử lý batch `expireOverdueOffers` độc lập từng offer.

### Medium
- [ ] **REC-07** `[MEDIUM]` Race condition ở `InterviewRecordingService.finalizeRecording` (`:345-397`) có thể ghi đè bản ghi `READY` thành `FAILED`.
- [ ] **REC-08** `[MEDIUM]` Full-table scan xuyên tenant & N+1 HTTP/DB: `InternshipPlacementService.getCompanyInterns` (`:460-544`) tải toàn bộ `PLACED` mọi công ty + 2N HTTP calls; `getPlacementHistory` (`:400`) không phân trang; `OfferService.listCandidateOffers` (`:207-218`) N+1; `RestUserClient.fetchUser` (`:164`) nuốt exception làm liệt circuit breaker; `BoardService.getBoard` gọi đúp `getJob`.
- [ ] **REC-09** `[MEDIUM]` Lệch timezone (`ZoneId.systemDefault()` vs `UTC`) & tải không giới hạn vào RAM ở `RecruitmentReportService.java:94-249`.
- [ ] **REC-10** `[MEDIUM]` Hủy/đổi lịch/xóa vòng phỏng vấn không đóng phòng WebSocket đang mở (`signalingHandler.closeRoom`): `RecruitmentService.java:699-717`, `InterviewScheduleService.java:351-357, 1168-1182`.
- [ ] **REC-11** `[MEDIUM]` Rò rỉ bộ nhớ `scheduleLocks` (`ConcurrentHashMap` không bao giờ evict) ở `InterviewRecordingService.java:146, 190, 345, 396`.

### Low
- [ ] **REC-12** `[LOW]` `AdminDashboardService.java:97-262, 402-404`: Phễu xu hướng đếm thiếu ứng viên đã phỏng vấn/nhận offer nhưng sau đó bị `REJECTED`/`WITHDRAWN`; pool 4 thread dùng chung gây timeout giả.
- [ ] **REC-13** `[LOW]` `GET /api/v1/me/interviews` và `GET /api/v1/companies/me/interview-invitations` (`InterviewScheduleService.java:410-420, 673-686`) sửa DB và gửi HTTP notification trong request `GET`.
- [ ] **REC-14** `[LOW]` `InterviewRoomSignalingHandler.closeRoom` (`:663-684`) thao tác map không đồng bộ `synchronized (room)`.

---

<a id="sec-audit"></a>
## 10. `audit-service` (5 mục: 0 Critical · 2 High · 2 Medium · 1 Low)

### High
- [ ] **AUD-01** `[HIGH]` **Hỏng idempotency `eventId` & lỗi PostgreSQL `current transaction is aborted` trong `AuditLogService.recordEvent()`**: `AuditLogService.java:68-135`. `save()` hoãn `INSERT` tới lúc commit (vượt ra ngoài `try/catch`), và nếu có `flush()` thì `findByEventId` trong cùng transaction đã abort vẫn lỗi. Dùng `INSERT ... ON CONFLICT (event_id) DO NOTHING` hoặc bắt exception ở lớp ngoài transaction.
- [ ] **AUD-02** `[HIGH]` **N+1 HTTP đồng bộ trên `ForkJoinPool.commonPool()` (tối đa 5.000 call khi export) + xóa sạch cache không nguyên tử**: `AuditLogService.java:203-219, 315-349`, `AuthUserClient.java:23-86`. Bổ sung batch lookup user ở `auth-service`, dùng bounded executor riêng, negative-cache 404 và giới hạn kích thước cache bằng eviction hợp lý.

### Medium
- [ ] **AUD-03** `[MEDIUM]` **CSV Formula Injection trong `AuditLogService.exportCsvBytes()` / `csvCell()`**: `AuditLogService.java:221-255`. Neutralize các giá trị bắt đầu bằng `=`, `+`, `-`, `@`, `\t`, `\r` (thêm tiền tố `'`).
- [ ] **AUD-04** `[MEDIUM]` **Thiếu index `audit_logs(created_at DESC)` & `cb.upper(...)` vô hiệu hóa index**: `V1__init_audit.sql`, `AuditLogService.java:271-298`. Thêm migration index `created_at DESC` và bỏ `cb.upper` với các cột đã chuẩn hóa chữ hoa.

### Low
- [ ] **AUD-05** `[LOW]` `JwtTokenProvider.validateToken()` (`:41-52`) chưa từ chối `tokenUse == "refresh"`.

---

<a id="sec-notification"></a>
## 11. `notification-service` (8 mục: 0 Critical · 3 High · 4 Medium · 1 Low)

### High
- [x] **NOTI-01** `[HIGH]` **Chấp nhận Refresh Token như Access Token với quyền tự gán `ROLE_CANDIDATE` (Auth Bypass)**: `JwtTokenProvider.java:42-88`, `SecurityConfig.java:88`. Từ chối `tokenUse == "refresh"` trong `validateToken()` và không tự gán `ROLE_CANDIDATE` khi thiếu claim role.
- [x] **NOTI-02** `[HIGH]` **HTML/Phishing Injection qua biến Email Template, Second-Order Substitution & lỗi lưu template làm hỏng `href="{{resetLink}}"`**: `TemplateValidationService.java:18-123`, `EmailTemplateService.java:67-68, 97`. Escape HTML cho mọi giá trị biến trước khi chèn vào body, thay thế 1 lượt bằng `Matcher.appendReplacement` (chống second-order + hỗ trợ `{{ var }}`), bảo toàn placeholder URL hợp lệ khi lưu template, bỏ HTML-encode trên `subject` và strip `\r`/`\n` chống CRLF injection.
- [x] **NOTI-03** `[HIGH]` **Unbounded broadcast fetch + Full-table scan idempotency mỗi chunk 500 + `ForkJoinPool.commonPool()` starvation + treo trạng thái `SENDING`**: `SystemAnnouncementService.java:45-212`, `AuthServiceClient.java:36-94`, `NotificationService.java:172-240`, `NotificationRepository.java:32-33`, `V3`. Phân trang fetch user theo role, thêm index/query kèm `user_id` cho idempotency, dùng bounded executor riêng và bổ sung recovery cho `SENDING`/`FAILED`.

### Medium
- [x] **NOTI-04** `[MEDIUM]` `SystemAnnouncementService.previewRecipients` (`:108-130`) giữ `@Transactional(readOnly=true)` khi gọi HTTP (và âm thầm trả `0` khi `auth-service` lỗi); `NotificationService.createNotification` (`:158`) gọi `auditLogClient` retry đồng bộ trên Tomcat thread.
- [x] **NOTI-05** `[MEDIUM]` CORS `*` + `allowCredentials=true` & mở `/actuator/**` với `show-details: always` ở `prod`: `SecurityConfig.java:43-86`, `application.yaml:43-94`.
- [x] **NOTI-06** `[MEDIUM]` `NotificationService.markReadByContext` (`:89-118`) tải toàn bộ thông báo chưa đọc lên RAM trên mỗi lần chuyển trang FE — chuyển sang query lọc theo context/URL hoặc giới hạn batch.
- [x] **NOTI-07** `[MEDIUM]` `NotificationSseService.sendHeartbeat` (`:86-97`) chạy tuần tự trên 1 thread scheduler — client chậm làm nghẽn toàn bộ SSE.

### Low
- [x] **NOTI-08** `[LOW]` Trùng index `notifications(user_id, created_at DESC)` giữa `V1:15` và `V2:48`; `spring.flyway.validate-on-migrate: false` (`application.yaml:24`).

---

---

## PHẦN II — RÀ SOÁT CHUYÊN SÂU 5 TRỤC TƯƠNG TÁC LIÊN SERVICE (34 mục mới, đã lọc trùng Phần I)

---

<a id="sec-axis-1"></a>
### Trục 1 — Contract, Routing & API Gateway (6 mục: 1 Critical · 2 High · 2 Medium · 1 Low)

- [x] **X1-01** `[CRITICAL]` **`api-gateway` `IdentityHeaderFilter` xóa mất `X-Service-Key`, làm hỏng hoàn toàn `POST /integrations/pm/evaluation-links` (luôn 401)**: *(Đã xong theo Contract 1 — chỉ forward `X-Service-Key` duy nhất trên `POST /integrations/pm/evaluation-links`)*
- [x] **X1-02** `[HIGH]` **`auth-service` từ chối `ROLE_INTERNAL_SERVICE` tại `POST /api/v1/auth/internal/hr-accounts/{id}/lock` (gãy chuỗi `evidence-service` → `job-service` → `auth-service`)**: *(Đã xong theo Contract 1 — mở whitelist internal token + `@PreAuthorize` cho `lock`/`unlock`)*
- [ ] **X1-03** `[HIGH]` **`api-gateway` thiếu cấu hình giới hạn upload multipart (`1MB`/`10MB` mặc định) trong khi Nginx & downstream cho phép tới `200MB–250MB`**:
  - `frontend`: `interviews.api.ts:261-277`, `profile.api.ts:553`, `companies.api.ts:47`; `infra/docker/frontend.prod.conf:6,30-35` (`250m`).
  - `api-gateway`: `application.yaml` thiếu `spring.servlet.multipart.max-file-size`, `max-request-size`, `server.tomcat.max-swallow-size`.
  - **Giải pháp:** Cấu hình đồng bộ `max-file-size: 200MB`, `max-request-size: 250MB`, `max-swallow-size: -1` ở `api-gateway`.
- [ ] **X1-04** `[MEDIUM]` `api-gateway` (`SecurityConfig.java:83-84`) `denyAll()` đối với `GET /api/v1/profiles/me/internships`, trong khi FE fallback (`useInternships.ts:20-22` → `profile.api.ts:397-398`) và `InternshipController.java:28` vẫn dùng (gây 403 khi chưa resolve `userId`).
- [ ] **X1-05** `[MEDIUM]` Docker dev Nginx (`infra/docker/frontend.conf`) thiếu block SSE `/api/v1/notifications/stream` (bị buffer & timeout mỗi 60s) và thiếu proxy `/uploads/` sang `job-service:8085` (trả về `index.html` thay vì ảnh logo) so với `frontend.prod.conf`.
- [ ] **X1-06** `[LOW]` Contract thừa & lệch default dev token: `auth.api.ts:53-54` gọi `/auth/demo-accounts` không tồn tại; `JobController.java:156` mở `/api/v1/hr/jobs` chưa route ở gateway; `assessment-service` (`application.yaml:38` & `JobInternalClient.java:77`) dùng default internal token lệch với toàn bộ service khác.

---

<a id="sec-axis-2"></a>
### Trục 2 — Luồng Tuyển Dụng Trọn Vòng Đời & Offer (6 mục: 1 Critical · 4 High · 0 Medium · 1 Low)

- [ ] **X2-01** `[CRITICAL]` **Crash 404/502 khi HR/Staff/Admin mở chi tiết đơn ứng tuyển (`getReviewDetails`) của JD đã `CLOSED`/`EXPIRED`/`PRIVATE` hoặc khi `ai_career_service` lỗi**:
  - `recruitment-service`: `RecruitmentService.java:309`, `AiCareerServiceClient.java:63-76` (không bắt exception).
  - `ai_career_service`: `RecruitmentMatchScoreController.java:48-56`, `CareerService.java:194-205` (ném 404 khi job không nằm trong `eligibleJobs`).
  - **Giải pháp:** Bắt lỗi `aiCareerServiceClient.getMatchScore` trong `getReviewDetails` để suy giảm an toàn (`matchScore = null`), đồng thời sửa `JOB-07` để internal match hỗ trợ cả Private/Closed JD.
- [ ] **X2-02** `[HIGH]` **`recruitment-service` gọi `job-service` `GET /jobs/{jobId}` KHÔNG gửi `Authorization` JWT → tạo `job_views` giả trên mọi thao tác HR & luôn nhận `hrEmails = []`**:
  - `recruitment-service`: `RecruitmentService.java:798-810`, `InterviewScheduleService.java:859, 873, 1030-1048`.
  - `job-service`: `JwtAuthenticationFilter.java:30-73` (bỏ qua `X-User-*`), `JobService.java:1471-1478` (coi là Guest và ghi `job_views`), `JobService.java:1624-1643` (`hrEmails` chỉ trả cho `STAFF`/`ADMIN`).
  - **Giải pháp:** Chuyển các lời gọi nội bộ sang endpoint internal riêng (không tăng `job_views`, xác thực bằng `X-Internal-Service-Token`, trả đầy đủ `hrEmails`).
- [ ] **X2-03** `[HIGH]` **Tự động mở khóa liên hệ (`hasApplication`) còn hiệu lực mãi sau khi ứng viên bị `REJECTED`, bỏ qua công ty `LOCKED`, và `CandidateDirectoryController` vượt qua audit log**:
  - `recruitment-service`: `InternalRecruitmentController.java:49-50`, `RecruitmentRepository.java:66-71` (chỉ loại trừ `WITHDRAWN`, không loại trừ `REJECTED`).
  - `profile-service`: `CandidateDirectoryController.java:74-94` (trả email/phone thô mà không gọi `logAccess()`), `ContactAccessService.java:91-143`.
- [ ] **X2-04** `[HIGH]` **Lệch trạng thái Lời mời ứng tuyển (`job-service` ↔ `recruitment-service`)**:
  - `job-service`: `RestRecruitmentSyncClient.java:9` (coi cả đơn `WITHDRAWN` là `APPLIED`), `InvitationService.java:64-136` (cho phép `decline` sau khi đã ứng tuyển; HR mất quyền xem lịch sử mời khi JD đóng; trạng thái `APPLIED` không tự đồng bộ nếu ứng viên không mở trang).
  - `recruitment-service`: `RecruitmentService.java:271-278` (không báo về `job-service` khi nộp đơn).
- [ ] **X2-05** `[HIGH]` **Ứng viên có thể nhận (`HIRED`) đồng thời nhiều JD Thực tập Công khai qua `OfferService.acceptOffer()`**:
  - `recruitment-service`: `RecruitmentService.java:224-235` chỉ kiểm tra `eligibilityService` lúc nộp đơn, còn `OfferService.acceptOffer()` (`:224-290`) **không kiểm tra lại** và không rút các đơn/offer thực tập còn lại.
- [ ] **X2-06** `[LOW]` `ContactAccessService.java:80-86, 228-231, 383-388` (`profile-service`) hardcode map 5 UUID công ty mẫu, khiến mọi công ty mới tạo đều hiện `companyName = null` / `"Doanh nghiệp"` trong log và thông báo.

---

<a id="sec-axis-3"></a>
### Trục 3 — Luồng Thực Tập IOC, JD Nội Bộ & Khiếu Nại 2 Vòng (10 mục: 3 Critical · 5 High · 2 Medium · 0 Low)

- [x] **X3-01** `[CRITICAL]` **Khiếu nại 2 vòng ở trạng thái `EXECUTION_FAILED` → `REJECT_FOR_REVISION` / `cancelComplaint` để lại dữ liệu mồ côi & án kỷ luật xuyên 4 service (+ lệch timeout 8s vs 68s)**: *(Đã xong theo Contract 5 — `evidence-service` nâng timeout `20s`, `job-service` siết `<= 15s` + bổ sung `POST /api/v1/jobs/internal/complaints/{complaintId}/compensate` gọi khi `REJECT_FOR_REVISION`/`cancelComplaint`)*
- [x] **X3-02** `[CRITICAL]` **Đóng Private JD (`closeJob` / `closeExpiredJobs`) hoặc đóng Đợt IOC (`CLOSED`) không bao giờ giải phóng thực tập sinh xuyên service**: *(Đã xong theo Contract 5 — `V26__expand_job_enrolled_status.sql` + release xuyên `job`/`recruitment`/`profile` sau commit)*
- [x] **X3-03** `[CRITICAL]` **`completePlacement` ở `recruitment-service` không mở khóa ứng viên ở `job-service` và không cập nhật `profile-service`**: *(Đã xong theo Contract 5 — `completePlacement` gọi `afterCommit` tới `/api/v1/jobs/internal/ioc-enrollments/release` và `/api/v1/profiles/internal/internships/status`)*
- [x] **X3-04** `[HIGH]` **Lỗi 1 ứng viên trong `syncPrivateJobEnrollment` gây lệch trạng thái toàn batch (`recruitment-service` rollback cả batch 0 người, `profile-service` vẫn ghi danh đủ N người)**: *(Đã xong theo Contract 5 — `ioc-enroll` trả `acceptedUserIds`/`rejected` theo từng user và `job-service` chỉ gửi `acceptedUserIds` sang `profile-service`)*
- [ ] **X3-05** `[HIGH]` **`JobService.resyncPrivateJobIoc` thiếu kiểm tra `JobStatus.APPROVED` (vượt rào phê duyệt Staff)**:
  - `job-service`: `JobService.java:1906-1918` cho phép HR đẩy thẳng ứng viên từ JD `DRAFT`/`PENDING`/`REJECTED`/`CLOSED` sang `recruitment-service` (`HIRED` + `PLACED`) và `profile-service`.
- [ ] **X3-06** `[HIGH]` **`unenrollInternalIoc` (`REMOVE_INTERN` / `REMOVE_AND_REPLACE`) bỏ sót `InterviewSchedule`, `Offer`, `lms-pm`, `match_scores` và `RecruitmentStatusHistory`**:
  - `recruitment-service`: `InternshipPlacementService.java:1185-1211`; `job-service`: `ComplaintExecutionService.java:320-355`.
  - **Hậu quả:** Học viên bị loại vẫn còn trong `lms-pm` → lần đồng bộ kế tiếp ở `profile-service` tự bật lại `portfolio_projects.visible = true`!
- [ ] **X3-07** `[HIGH]` **`EvidenceReportService` cho chuyển báo sai không phải `MENTOR` (hoặc đổi sang Mentor khác), nhưng `assessment-service` chặn cứng `403 FORBIDDEN` khi Mentor xử lý**:
  - `evidence-service`: `EvidenceReportService.java:118-189, 459-478` ↔ `assessment-service`: `InternalEvidenceController.java:115-123`.
- [ ] **X3-08** `[HIGH]` **Không nhất quán phân công Mentor xuyên 4 service (học viên `REMOVED` và JD chưa duyệt lọt vào danh sách chấm điểm)**:
  - `profile-service`: `InternalAssessmentBridgeController.java:222-308` (thiếu lọc `status='ACTIVE'`), `job-service`: `InternalMentorJobController.java:85-115, 213-225` (thiếu lọc `job.status=APPROVED`), `assessment-service`: `MentorTaskService.java:109-270` (chỉ đọc `profile-service` theo email), `recruitment-service`: `EvaluationLinkService.java:86-177` (không kiểm tra phân công/trạng thái `REMOVED`).
- [ ] **X3-09** `[MEDIUM]` `profile-service` (`V1:69`, `InternshipSyncService.java:154-160, 483-588`): va chạm `UNIQUE(user_id, batch_id)` khi ghi danh lại cùng batch; `syncFromPmPayloads` bật lại `visible=true` cho dự án đã loại; đổi Mentor không deactivate Mentor cũ trong `mentor_candidate_assignments`.
- [ ] **X3-10** `[MEDIUM]` `recruitment-service` (`InternshipPlacementService.java:580-615, 745-760`) giả `X-User-Id = userId` khi gọi `profile-service` (`InternshipController.java:65-78`) kích hoạt N lần `syncUserInternships` + `recomputeSkills` trên mỗi lần HR mở `/hr/interns`; `JobService.updateJob` (`:425-443`) bỏ ứng viên khi `privateRequireStaffApproval=false` nhưng không gọi `unenrollPrivateJobIntern`.

---

<a id="sec-axis-4"></a>
### Trục 4 — Luồng Đồng Bộ LMS/EXAM/PM, Chấm Điểm, Learning & AI Career (7 mục: 3 Critical · 2 High · 1 Medium · 1 Low)

- [x] **X4-01** `[CRITICAL]` **`assessment-service` âm thầm cắt batch ở mức 200 user trong khi `job-service` & `profile-service` gửi 500 user → nhiễm độc vĩnh viễn `match_scores = 0.0%` cho user #201–#500**: *(Đã xong theo Contract 3 — đồng bộ chunk = `200` tại `job-service` và chunk nội bộ `200` tại `profile-service` `AssessmentServiceClient`)*
- [x] **X4-02** `[CRITICAL]` **`profile-service` trả `200 OK` kèm `skills=[]` và header `X-Assessments-Degraded: true` khi `assessment-service` lỗi, nhưng `job-service` bỏ qua header này và lưu cứng `match_scores = 0.0%` (`stale=false`)**: *(Đã xong theo Contract 3 — `RestPublicCandidateClient` đọc `X-Assessments-Degraded` và `CandidateSearchService` không ghi cache khi degraded)*
- [x] **X4-03** `[CRITICAL]` **Split-Brain mã kỹ năng `JAVA` vs `JAVA_CORE` xuyên `assessment-service`, `learning-service` và `job-service` (mất bằng chứng âm thầm + sai Gap/Match)**: *(Đã xong theo Contract 4 — `V10__canonicalize_java_core_skill.sql` chuẩn hóa về `JAVA_CORE`, `addLmsEvidence` map alias `JAVA -> JAVA_CORE` và trả `422` nếu không tồn tại)*
- [x] **X4-04** `[HIGH]` **`job-service` `/jobs` đặt `skillCode` vào field `"skillId"` và KHÔNG xuất `"skillCode"`, làm `ai_career_service` `JobMatchScorer` miss 100% tra cứu theo code & ID**: *(Đã xong theo Contract 4 — `JobSearchService` xuất đủ cả `skillId` & `skillCode`; `HttpRecommendationDataSource` phân trang `size=100` và đọc `skillCode`)*
- [ ] **X4-05** `[HIGH]` **Lỗ hổng đồng bộ cache xuyên chuỗi Sync → Assessment → Badges → Learning → AI**:
  - `gap_results` ở `learning-service` không bao giờ được làm mới khi kỹ năng đổi hoặc hoàn thành khóa LMS (`SkillRecomputeService.java:81-119`, `CourseSuggestionServiceImpl.java:371-403`).
  - Huy hiệu `BR-IOC-COMPLETE` không bị thu hồi khi thực tập bị `REMOVED` (`InternshipSyncService.java:615-672`).
  - `DataSyncService.syncUser` (`AssessmentServiceClient.java:116-129`, `DataSyncService.java:118-125`) nuốt lỗi recompute từ `assessment-service` nhưng vẫn báo `SyncRun = SUCCESS`.
  - `CareerService` cache 24h theo `inputHash` giữ nguyên `authoritativeScore` cũ dù `job-service` đã tính lại.
- [ ] **X4-06** `[MEDIUM]` `HttpAIDraftDataSource.java:149-209` bỏ mất `skillCode` và không đối chiếu `skillId` làm rỗng `matchedSkills`; `InternalCvDraftController.applyDraftToCv` (`:149-189`) ghi đè `CandidateProfile.summary` / `PortfolioProject.description` toàn cục cho mọi CV và không bật `CVSection.included = true` nếu mục đang ẩn.
- [ ] **X4-07** `[LOW]` `CandidateContextService.buildProfileSummary` (`ai_career_service`, `:93-102`) đọc 6 field không hề tồn tại trên `CandidateProfile` (`careerGoal`, `bio`, `university`, `major`, `yearsOfExperience`, `level`).

---

<a id="sec-axis-5"></a>
### Trục 5 — Vòng Đời Tài Khoản, GDPR Erasure & Service Topology (5 mục: 2 Critical · 2 High · 1 Medium · 0 Low)

- [x] **X5-01** `[CRITICAL]` **Xóa dữ liệu GDPR (`DELETE /api/v1/profiles/me/erasure`) bỏ sót 8/11 service, không thu hồi phiên ở `auth-service`, và tự tạo lại hồ sơ ngay ở request kế tiếp**: *(Đã xong theo Contract 2 — triển khai `DELETE /*/internal/{userId}/erasure` trên toàn bộ 10 service lưu dữ liệu + `profile-service` orchestrate thu hồi `auth-service` trước, không gửi notification cho user đã xóa, đã đồng bộ Docker Compose)*
- [x] **X5-02** `[CRITICAL]` **Chu trình gọi HTTP đồng bộ đệ quy (`profile-service` → `assessment-service` → `profile-service` × 2) bên trong `@Transactional`**: *(Đã xong theo Contract 3 — `InternshipSyncService` đẩy `recomputeSkills` sang `afterCommit()`, `BadgeEvaluationService` gộp 2 lần gọi `getInternshipSummary` thành 1)*
- [ ] **X5-03** `[HIGH]` **Khóa User, Xóa HR & Đổi Role ở `auth-service` không lan truyền sang các service khác**: *(Đã xong phần `lockUser` & `changeRole` → `POST /api/v1/profiles/internal/{userId}/force-private` sau commit + `markStaleForUser`; còn lại: xử lý dọn/chuyển giao job/phỏng vấn khi xóa tài khoản HR ở `HrAccountAdminService`)*
- [x] **X5-04** `[HIGH]` **Khuếch đại `2×N` HTTP đồng bộ (`profile-service` ↔ `recruitment-service`)**: *(Đã xong theo Contract 6 — bổ sung `POST /api/v1/recruitment/applications/check-batch` loại `WITHDRAWN`/`REJECTED` và `ContactAccessService.resolveVisibleContactUserIds` thay thế vòng lặp `2×N` trong `CandidateDirectoryController`)*
- [ ] **X5-05** `[MEDIUM]` `api-gateway` (`JwtAuthenticationFilter.java:253-292`, `MaintenanceModeFilter.java:36-50`) fail-open 30s khi Redis lỗi (và 9 service sau không kiểm tra `auth:revoked-*`); `InternalCandidateSearchController.java:33-37` chỉ kiểm tra chuỗi `"Bearer "` thô; `JobServiceClient.java:81-87` (`recruitment-service`) nuốt mã lỗi 4xx gốc từ `job-service`.

---

<a id="sec-roadmap"></a>
## Lộ Trình Thực Thi Đề Xuất (Còn Lại 155 / 171 Mục Sau Khi Đã Triển Khai 5 Contract)

1. **Đợt A1 — Critical Bảo mật & Gãy luồng tức thời (còn 7 / 11 mục):**
   - Đã xong: ~~`X1-01`~~, ~~`X5-01`~~, ~~`JOB-02`~~.
   - Còn lại: `AUTH-01`, `REC-01`, `ASSESS-01`, `PROF-02` (bảo mật/PII/auth); `PROF-01`, `EVID-01`, `JOB-01`, `X2-01` (crash/thông báo sai).
2. **Đợt A2 — Critical Chống Deadlock & Nhất quán cục bộ (còn 5 / 11 mục):**
   - Đã xong: ~~`X4-01`~~, ~~`X4-02`~~, ~~`X4-03`~~, ~~`X3-01`~~, ~~`X3-02`~~, ~~`X3-03`~~, ~~`X5-02`~~.
   - Còn lại: `AI-01`, `LEARN-01`, `PROF-03`, `ASSESS-02` (HikariCP deadlock & transaction dài).
3. **Đợt B — High theo cụm 4 người (còn 63 / 67 mục):**
   - Đã xong: ~~`AUTH-05`~~, ~~`X1-02`~~, ~~`X3-04`~~, ~~`X4-04`~~.
   - Chia chạy song song theo bảng phân công bên dưới.
4. **Đợt C — Medium & Low (còn 80 / 82 mục — đã xong ~~`PROF-16`~~, ~~`EVID-08`~~).**

---

<a id="sec-team-assignment"></a>
## Phân Công Công Việc Cho 4 Người (Mỗi Service 1 Chủ Sở Hữu — Tránh Conflict Git)

| Thành viên | Nhánh Git đề xuất | Cụm Service sở hữu (Phần I) | Hạng mục Liên service còn lại (Phần II) | Đã xong | Còn lại (C·H·M·L) |
| :--- | :--- | :--- | :--- | :-: | :-: |
| **Người 1**<br>*Platform & Security* | `fix/p1-platform` | `api-gateway` (4), `auth-service` (13), `audit-service` (5), `notification-service` (8) | **Trục 1:** `X1-03`..`X1-06` (4)<br>**Trục 5:** `X5-03`, `X5-05` (2) | `4` | **36** *(1C · 12H · 15M · 8L)* |
| **Người 2**<br>*Profile & AI Career* | `fix/p2-profile-ai` | `profile-service` (17), `ai_career_service` (23) | **Trục 2:** `X2-06` (1)<br>**Trục 3:** `X3-09` (1)<br>**Trục 4:** `X4-06`, `X4-07` (2) | `3` | **44** *(4C · 15H · 19M · 6L)* |
| **Người 3**<br>*Assessment, Learning & Evidence* | `fix/p3-assess-learn-evid` | `assessment-service` (15), `learning-service` (12), `evidence-service` (8) | **Trục 3:** `X3-07`, `X3-08` (2)<br>**Trục 4:** `X4-05` (1) | `4` | **38** *(4C · 18H · 15M · 1L)* |
| **Người 4**<br>*Job & Recruitment* | `fix/p4-job-recruit` | `job-service` (14), `recruitment-service` (14) | **Trục 2:** `X2-01`..`X2-05` (5)<br>**Trục 3:** `X3-05`, `X3-06`, `X3-10` (3) | `6` | **36** *(3C · 17H · 10M · 6L)* |
| **Tổng cộng** | | **133 / 137 còn lại** | **21 / 34 còn lại** | **`17`** | **`154`** *(12C · 62H · 59M · 21L)* |

### Thứ Tự Ưu Tiên Đợt A1 → A2 Cho Từng Người (Chạy Song Song Ngay)
- **Người 1:** `AUTH-01` → `AUTH-02..06` → `GW-01`, `AUD-01..02`, `NOTI-01..03`, `X1-03`, `X5-03`.
- **Người 2:** `PROF-01`, `PROF-02` → `AI-01`, `PROF-03` → `AI-02..08`, `PROF-04..11`, `X5-04`.
- **Người 3:** `ASSESS-01`, `EVID-01` → `LEARN-01`, `ASSESS-02` → `EVID-02..04`, `ASSESS-03..08`, `LEARN-02..07`, `X3-07..08`, `X4-05`.
- **Người 4:** `REC-01`, `JOB-01`, `X2-01` → `JOB-03..08`, `REC-02..06`, `X2-02..05`, `X3-05..06`.

---

<a id="sec-frozen-contracts"></a>
## 5 Điểm Contract Liên Service Đã Chốt & Đã Triển Khai

1. **Contract 1 — Header Nội Bộ & Gateway (`X1-01`, `X1-02`, `AUTH-05`, `JOB-02`):**
   - `api-gateway` (`IdentityHeaderFilter`) chỉ forward `X-Service-Key` duy nhất trên `POST /integrations/pm/evaluation-links`; vẫn strip mọi route khác và strip `X-Internal-Service-Token` từ ngoài vào.
   - `auth-service` (`JwtAuthenticationFilter`, `SecurityConfig`, `HrAccountAdminController`) chấp nhận `X-Internal-Service-Token` (`ROLE_INTERNAL_SERVICE`) cho `GET /api/v1/auth/internal/settings/**`, `POST /api/v1/auth/internal/hr-accounts/*/lock|unlock`, `DELETE /api/v1/auth/internal/*/erasure`.
   - `job-service` (`RestAuthClient`) dùng `allowInternalToken = true` cho `lockHrAccount`/`unlockHrAccount`.
2. **Contract 2 — GDPR Erasure Chuẩn Thống Nhất (`X5-01`, `PROF-16`, `EVID-08`):**
   - Chuẩn idempotent `DELETE <internal-prefix>/{userId}/erasure` với header `X-Internal-Service-Token` (sai → `403`, thành công → `200 OK`) trên đủ 10 service lưu dữ liệu (`auth`, `notification`, `audit`, `profile`, `ai_career`, `assessment`, `evidence`, `learning`, `job`, `recruitment`).
   - `profile-service` (`ProfileCommandService` + `GdprErasureClient`) gọi `auth-service` trước (thu hồi JWT/Redis), xóa đủ toàn bộ bảng `profile_db`, fan-out 8 service còn lại, không gửi notification cho user đã xóa, và báo lỗi `502` nếu có service downstream fail.
   - Đã đồng bộ biến `LEARNING_SERVICE_URL`, `AI_CAREER_SERVICE_URL`, `JOB_SERVICE_URL`, `RECRUITMENT_SERVICE_URL` cho `profile-service` trong `docker-compose.prod.yml` và `infra/docker-compose.yml`.
3. **Contract 3 — Batch `200`, Header Degraded & Cắt Chu Trình `profile↔assessment` (`X4-01`, `X4-02`, `X5-02`):**
   - Thống nhất chunk = `200` tại `job-service` (`CandidateSearchService`) và chunk nội bộ `200` tại `profile-service` (`AssessmentServiceClient`).
   - `job-service` (`RestPublicCandidateClient`) đọc header `X-Assessments-Degraded: true` và bỏ qua việc ghi `match_scores` khi upstream degraded.
   - `profile-service` (`InternshipSyncService`) đẩy `assessmentServiceClient.recomputeSkills` sang `TransactionSynchronization.afterCommit()`; `assessment-service` (`BadgeEvaluationService`) gọi `getInternshipSummary` đúng 1 lần/user.
4. **Contract 4 — Chuẩn Hóa `JAVA_CORE` & Field `skillCode` Trên `GET /jobs` (`X4-03`, `X4-04`):**
   - Mã chuẩn duy nhất là `JAVA_CORE` (`assessment-service` `V10__canonicalize_java_core_skill.sql`). `POST /api/v1/profiles/internal/lms-evidence` map alias `JAVA -> JAVA_CORE` và trả `422 Unprocessable Entity` khi không tìm thấy mã kỹ năng.
   - `job-service` (`JobSearchService`) xuất đồng thời `skillId` và `skillCode` trong `jobSkills[]`; `ai_career_service` (`HttpRecommendationDataSource`) phân trang `size=100` và đọc `skillCode`.
5. **Contract 5 — Saga IOC, Giải Phóng Thực Tập Sinh & Khiếu Nại 2 Vòng (`X3-01` → `X3-04`):**
   - `evidence-service` (`JobServiceClient`) nâng `readTimeout = 20s`, `job-service` (`InternalIocSyncClient`) siết `connect=2s/read=4s` (không retry `4xx`) và bổ sung `POST /api/v1/jobs/internal/complaints/{complaintId}/compensate` (gọi khi `REJECT_FOR_REVISION`/`cancelComplaint` từ `EXECUTION_FAILED`).
   - Giải phóng thực tập sinh theo payload chung `{ jobId, batchId, userIds, targetStatus, actorId, reason }` qua 3 endpoint idempotent: `POST /api/v1/jobs/internal/ioc-enrollments/release` (`V26__expand_job_enrolled_status.sql`), `POST /api/v1/recruitments/internal/ioc-placements/release`, `POST /api/v1/profiles/internal/internships/status` (chỉ ẩn portfolio + recompute badge khi `targetStatus == REMOVED`).
   - `recruitment-service` (`POST /api/v1/recruitments/internal/ioc-enroll`) trả `acceptedUserIds` + `rejected` theo từng user; `job-service` chỉ đồng bộ `acceptedUserIds` sang `profile-service`.
6. **Contract 6 — Batch Check Đơn Ứng Tuyển (`X5-04`):**
   - `recruitment-service` mở `POST /api/v1/recruitment/applications/check-batch` (`X-Internal-Service-Token`, body `{ companyId, userIds }` ≤ 500 IDs, loại `WITHDRAWN` & `REJECTED` → trả `List<UUID>`).
   - `profile-service` (`ContactAccessService.resolveVisibleContactUserIds` + `CandidateDirectoryController`) gọi 1 lượt batch DB + 1 lượt HTTP thay vì `2×N`.
7. **Contract 7 — Lan Truyền Khóa User & Đổi Vai Trò (`X5-03`):**
   - `profile-service` mở `POST /api/v1/profiles/internal/{userId}/force-private` (`X-Internal-Service-Token`, idempotent: đặt `visibility = PRIVATE`, `consent_withdrawn_at = NOW()` và `afterCommit` gọi `jobMatchStaleClient.markStaleForUser`).
   - `auth-service` (`ProfileVisibilityClient` + `UserAccountAdminService`) gọi bất đồng bộ sau commit khi `lockUser` hoặc `changeRole` rời khỏi `CANDIDATE`; đã đồng bộ `PROFILE_SERVICE_URL` cho `auth-service` trong `docker-compose.prod.yml` và `infra/docker-compose.yml`.

---

<a id="sec-acceptance"></a>
## Tiêu Chí Nghiệm Thu Sau Mỗi Đợt
- Chạy đầy đủ `gradlew.bat -p <service> test --no-daemon --rerun-tasks` (gồm `*ApplicationTests*` và kiểm tra trùng prefix Flyway `V...__`) cho mọi service đã sửa.
- Chạy `python -m graphify update .`.
- Đồng bộ tài liệu đặc tả bị ảnh hưởng (`docs/DATABASE.md`, `docs/schema.dbml`, `docs/specs/*.md`) nếu có thay đổi schema/API/luồng.
- Xác nhận commit, đồng bộ `origin/dev`, tự rà soát diff và push sau từng đợt.
- Xóa tệp kế hoạch này khi hoàn tất 171/171 mục.
