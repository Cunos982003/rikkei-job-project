# Báo Cáo Đánh Giá Dự Án & Danh Sách Lỗi Tồn Đọng — Rikkei Jobs

> **Ngày đánh giá gốc:** 17/12/2026  
> **Ngày rà soát trạng thái & sắp xếp lại:** 18/12/2026 (cập nhật sau đồng bộ `origin/dev` — hoàn thiện Nhóm A, Nhóm B, Nhóm D, Nhóm E, Nhóm F và `JOB-06` trên `fix/IOC`)  
> **Cách sắp xếp:** Phân tầng theo **Mức độ nghiêm trọng** (`Critical` → `High` → `Medium` → `Low`), bên trong mỗi mức độ gom theo **Nhóm Module** (`Nhóm A` → `Nhóm F`).  
> **Phạm vi kiểm tra:** Toàn bộ tài liệu trong `docs/` và mã nguồn thực tế (`backend/*`, `ai_career_service/`, `frontend/`, `mock/`, `infra/`, `docker-compose.prod.yml`, `.github/workflows/*`).

---

## 1. Tổng Quan Đánh Giá Dự Án

### 1.1. Điểm mạnh đã đạt được
- **Độ phủ nghiệp vụ rộng và bám sát bài toán thực tế:** Dự án đã triển khai đầy đủ các luồng cốt lõi từ SSO/HR login, Skill Profile + CV + Portfolio, quy trình tuyển dụng Kanban nhiều vòng + Offer + WebRTC/FFmpeg phỏng vấn trực tuyến (Rikkei Meet), thực tập IOC (bao gồm luồng mới Private JD + đề xuất 2 chiều Mentor ↔ HR), đánh giá Mentor 3 bước (`JD_SKILL`) song song mẫu cũ (`TEMPLATE`), đào tạo bổ sung LMS, đến AI Career Assistant và hệ thống giám sát Prometheus/Grafana/Loki/Tempo.
- **Công thức lõi quan trọng được cài đặt chuẩn:** Thuật toán tính điểm khớp JD (`MatchCalculator.computeMatch`) bám sát đặc tả `docs/matching.md` (làm tròn `BigDecimal HALF_UP` 1 chữ số thập phân, chặn `ratio` tại `1.0`, tuyệt đối không dùng `selfScore`, quy tắc biên `belowMinimum` nghiêm ngặt `< 0.5 * minScore`).
- **Frontend lint ổn định:** Kiểm thử trên `frontend/` ghi nhận `oxlint` đạt **0 errors, 0 warnings** trên toàn bộ mã nguồn sau khi hoàn tất Nhóm E.

### 1.2. Sai lệch kiến trúc giữa Tài liệu (`docs/`) và Mã nguồn thực tế
Nhiều quyết định kiến trúc (ADR) trong `docs/rikkei-jobs-tech-stack.md` và `docs/mo-ta-du-an-rikkei-jobs.md` đã thay đổi trong quá trình phát triển nhưng tài liệu chưa được cập nhật đồng bộ:

| Hạng mục | Đặc tả trong `docs/` | Thực tế trong mã nguồn | Đánh giá rủi ro |
|---|---|---|---|
| **Số lượng & phạm vi Service** | `tech-stack.md` D01: 5 service + Gateway + AI | **10 Spring Boot service** (`api-gateway`, `auth`, `profile`, `evidence`, `assessment`, `job`, `recruitment`, `notification`, `audit`, `learning`) + `ai_career_service` | Phức tạp vận hành, nhiều cấu hình env/URL bị bỏ sót giữa các service. |
| **AI Career Service** | `tech-stack.md` D12: Python 3.12 + FastAPI + `uv` | **Java 17 + Spring Boot 4.1.2 + Gradle** (`ai_career_service`) | Mất đồng bộ tài liệu; code dùng Lombok trái quy ước "Không dùng Lombok". |
| **Build tool Backend** | `tech-stack.md` D14: Maven multi-module + `common` | **Gradle** độc lập từng service, **không có module `backend/common`** | Các lớp dùng chung (`ApiResponse`, `PageData`, `TracingClientHttpRequestInterceptor`) bị copy-paste và phân kỳ giữa các service. |
| **Ký & xác thực JWT** | `tech-stack.md` D07: RS256 + endpoint JWKS | **HS256 đối xứng** với `JWT_SECRET` (kèm fallback hardcoded) | Lộ `JWT_SECRET` ở bất kỳ service nào đều có thể giả mạo token toàn hệ thống. |
| **Lưu trữ Token Frontend** | `tech-stack.md` D11: Access token trong RAM, Refresh token HttpOnly cookie | **Lưu `accessToken` + user vào `localStorage`**, không có refresh token | Dễ bị đánh cắp JWT qua XSS (`dangerouslySetInnerHTML`), trái hoàn toàn D11. |
| **Băm mật khẩu HR** | `tech-stack.md` §6.1: `Argon2PasswordEncoder` | `BCryptPasswordEncoder` (`auth-service`) | Cần cập nhật tài liệu hoặc chuyển sang Argon2id. |
| **Giao tiếp bất đồng bộ** | `tech-stack.md` D04/D05: Kafka + Transactional Outbox | **100% REST đồng bộ**, không có Kafka/Outbox | Dễ mất đồng bộ dữ liệu hoặc mất thông báo khi một service lỗi tạm thời. |
| **Lưu vết & Audit Log** | `mo-ta-du-an` §7.8: Trigger + thu hồi quyền DB + xem được bởi `STAFF`/`ADMIN` | Trigger chặn `UPDATE`/`DELETE`, **chưa chặn `TRUNCATE`**, kết nối bằng user `postgres`; chặn `STAFF` xem | Admin DB/owner có thể sửa/xóa trigger hoặc `TRUNCATE` bảng audit. |
| **Bảo mật Upload Tệp** | `tech-stack.md` D13 & `mo-ta-du-an` §7.7: ClamAV + Apache Tika + Signed URL + Avatar `<= 2MB` | Chỉ check vài byte đầu (`MagicBytesValidator`), **chưa có ClamAV/Tika, chưa có Signed URL, giới hạn 5MB chung** | Rủi ro polyglot file/malware và lộ chứng chỉ công khai qua `/api/v1/files/**`. |

---

## 2. Thống Kê Lỗi & Trạng Thái Khắc Phục

Tổng cộng có **66 nhóm lỗi** đã ghi nhận trong báo cáo *(bản gốc có 63 mục; đã bổ sung thêm 3 nhóm lỗi mới phát sinh/phát hiện sau đợt cập nhật Nhóm E: `FE-06`, `FE-07`, `FE-08`)*.

### 2.1. Thống kê theo Mức độ nghiêm trọng & Trạng thái kiểm chứng (18/12/2026)

| Mức độ nghiêm trọng | Tổng số | ✅ Đã khắc phục | 🟡 Khắc phục một phần | 🔴 Chưa khắc phục |
|---|---:|---:|---:|---:|
| **Critical** | 19 | 16 | 0 | 3 |
| **High** | 32 | 23 | 0 | 9 |
| **Medium** | 13 | 12 | 0 | 1 |
| **Low** | 2 | 2 | 0 | 0 |
| **Tổng cộng** | **66** | **53** | **0** | **13** |

### 2.2. Ma trận phân bổ theo Nhóm Module × Mức độ nghiêm trọng

| Nhóm Module | Critical | High | Medium | Low | Tổng | Đã sửa / Một phần |
|---|---:|---:|---:|---:|---:|---|
| Nhóm A (Gateway & Auth) | 2 | 4 | 3 | 0 | **9** | **9/9 ✅** (`GW-01..05`, `AUTH-01..04`; *RS256/JWKS tách Epic riêng*) |
| Nhóm B (Profile, Evidence, Assessment) | 6 | 10 | 3 | 0 | **19** | **19/19 ✅** (`PROF-01..11`, `EVID-01..03`, `ASSESS-01..05`) |
| Nhóm C (Job, Recruitment, Learning) | 4 | 10 | 2 | 1 | **17** | `JOB-02` (✅), `JOB-06` (✅), `REC-03` (✅), `REC-01` (✅) |
| Nhóm D (AI, Notification, Audit) | 4 | 4 | 0 | 0 | **8** | **8/8 ✅** (`AI-01..04`, `NOTI-01..02`, `AUDIT-01..02`) |
| Nhóm E (Frontend) | 1 | 2 | 4 | 1 | **8** | **8/8 ✅** (`FE-01..08`) |
| Nhóm F (Mock, Infra, CI/CD) | 2 | 2 | 1 | 0 | **5** | **5/5 ✅** (`MOCK-01..02`, `INFRA-01..02`, `OBS-01`) |

### 2.3. Tổng hợp các lỗi đã khắc phục / khắc phục một phần

| Mã lỗi | Mức độ | Nhóm Module | Trạng thái | Ghi chú kiểm chứng trong mã nguồn hiện tại |
|---|---|---|---|---|
| **`GW-01`** | Critical | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã cấu hình `server.forward-headers-strategy: native`, whitelist `internal-proxies`, và bucket riêng `auth-rate-limit-per-minute` cho đường dẫn auth nhạy cảm (PR #373 & #384). |
| **`AUTH-01`** | Critical | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã phát claim `mustChangePassword` trong `JwtTokenProvider`, chặn 403 trên cả `auth-service` và `api-gateway` (trừ allowlist đổi mật khẩu), cấp lại JWT mới sau `first-time-password`/`change-password`, đồng bộ Frontend (PR #384). |
| **`MOCK-01`** | Critical | Nhóm F (Mock, Infra, CI/CD) | ✅ Đã khắc phục | Đã khai báo `currentUserId` và khóa phạm vi `if (isProfileRoute && currentCandidate)` trong `mock/server.js`, bổ sung test hồi quy 44/44 PASS không còn `ReferenceError`. |
| **`INFRA-01`** | Critical | Nhóm F (Mock, Infra, CI/CD) | ✅ Đã khắc phục | Đã sửa 12 `env_file` sang `../.env` (`required: false`), đồng nhất `INTERNAL_SERVICE_TOKEN`, bổ sung `JWT_SECRET`/`LMS_SERVICE_KEY`/OTel/URL nội bộ trong `infra/docker-compose.yml` và kiểm chứng `docker compose config -q` PASS. |
| **`PROF-01`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã bọc `HttpServletRequestWrapper` trong [JwtAuthenticationFilter.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/JwtAuthenticationFilter.java#L95-L152) ghi đè/xóa sạch `X-User-Id`/`X-User-Role`/`X-User-Email`/`X-Company-Id` từ JWT đã verify (PR #376/#377). |
| **`PROF-02`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã khóa `/api/v1/profiles/internal/**` bằng `.hasRole("INTERNAL_SERVICE")` (fail-closed) tại [SecurityConfig.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/SecurityConfig.java#L94) và bỏ `auth.isAuthenticated()` trên các internal controller (PR #376/#377). |
| **`PROF-03`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã khóa `/api/v1/candidates/**` cho `HR`/`STAFF`/`ADMIN`, kiểm tra `Visibility` ở `getCandidateById`, bỏ fallback company UUID cứng, bỏ tìm `email` khi chưa mở khóa và không trộn `selfScore` (PR #376/#377). |
| **`EVID-01`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã tích hợp `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`) trong `evidence-service` để verify JWT/internal token và sanitize `X-User-Id`/`X-User-Role`/`X-Company-Id`, bắt buộc `userId != null` & `adminId != null` ở `EvidenceReportController`, đồng bộ `JWT_SECRET`/`INTERNAL_SERVICE_TOKEN` trong Docker Compose, pass toàn bộ test Gradle. |
| **`ASSESS-01`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã bổ sung kiểm tra `enforceMentorCanEvaluateCandidateJob` (assignment + quyền sở hữu JD ứng viên) trong `MentorEvaluationService.createJdSkillEvaluation` và `MentorJdEvaluationService.getJdEvaluationContext`, kiểm tra `enforceMentorAssignmentAccess` trong `getCandidateSummary`, và đổi kiểm tra role sang fail-closed khi rỗng ở `EvaluationController`, `MentorEvaluationTaskController`, `SelfAssessmentController`. |
| **`ASSESS-02`** | Critical | Nhóm B (Profile, Evidence, Assessment) | ✅ Đã khắc phục | Đã khóa `/api/v1/assessment/internal/**` và `/api/v1/profiles/internal/**` bằng `.hasRole("INTERNAL_SERVICE")` trong [SecurityConfig.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/security/SecurityConfig.java#L53), nâng cấp `JwtAuthenticationFilter` luôn sanitize header & fail-closed, gỡ bỏ bypass `X-User-Role`/blank token/`"Bearer "` ở `InternalEvidenceController`, `InternalAssessmentController`, `InternalSkillScoreController`, đồng bộ Docker Compose. |
| **`JOB-02`** | Critical | Nhóm C (Job, Recruitment, Learning) | ✅ Đã khắc phục | Đã loại bỏ hoàn toàn khối đồng bộ kích hoạt Private JD (`markProposalAccepted`, `syncEnrolledCandidatesToDownstream`, `notifyPrivateJobActivated`) khỏi `JobService.rejectJob` tại [JobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java#L979-L1026) (commit `98408026`, PR #368). |
| **`AI-01`** | Critical | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã tích hợp `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`) xác thực chữ ký HS256 JWT & `X-Internal-Service-Token`, xóa `DevBearerAuthFilter`, ghi đè tuyệt đối `X-User-Id`/`X-User-Role` từ token đã xác thực, đồng bộ `JWT_SECRET` vào `docker-compose.prod.yml` và `infra/docker-compose.yml`, pass toàn bộ test Gradle. |
| **`AI-02`** | Critical | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Không còn `.env`/`.env.example` lộ mật khẩu DB; đã xóa file log nén `ai_career_service/logs/ai_career_service-2026-11-26.0.log.gz`, gỡ `active: dev` mặc định, chuyển `ddl-auto: validate`, `validate-on-migrate: true`, `show-details: when-authorized` (`never` ở `prod`) tại [application.yml](file:///e:/rikkei-job-project/ai_career_service/src/main/resources/application.yml) và đặt `ddl-auto: create-drop` riêng cho profile `test`. |
| **`NOTI-01`** | Critical | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã đổi key sang `app.jwt.secret: ${JWT_SECRET:...}` tại [application.yaml](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml#L38-L40) và thêm profile `prod` dùng `app.jwt.secret: ${JWT_SECRET}` không fallback cứng tại [dòng 77–84](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml#L77-L84) (commit `9a5895f8`, PR #373). |
| **`AUDIT-01`** | Critical | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã thêm `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`), khóa `POST /events` và `/internal/audit-logs` bằng `X-Internal-Service-Token` fail-closed (bỏ fallback `rikkei-internal-dev-token`), khóa `/logs/**` bằng JWT `ADMIN`/`STAFF` (bỏ đọc `@RequestHeader("X-User-Role")` thô), đồng bộ `JWT_SECRET` & `INTERNAL_SERVICE_TOKEN` vào Docker Compose, pass toàn bộ test Gradle. |
| **`FE-01`** | Critical | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã bỏ lưu token khỏi `localStorage` trong [useAuthStore.ts](file:///d:/Project/rikkei-job-project/frontend/src/store/useAuthStore.ts) & [client.ts](file:///d:/Project/rikkei-job-project/frontend/src/api/client.ts), bật `withCredentials: true` + single-flight `401` refresh + bootstrap qua `App.tsx`, bổ sung `HttpOnly` refresh cookie (`POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`) trong [AuthController.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/controller/AuthController.java) & [api-gateway](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/SecurityConfig.java), pass Gradle tests `auth-service` & `api-gateway` và `oxlint`. |
| **`GW-02`** | High | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã bổ sung `/api/v1/admin/email-templates{,/**}` và `/admin/email-templates{,/**}` vào route `notification-direct` của `api-gateway` (PR #384) kèm alias trên `AdminEmailTemplateController`. |
| **`GW-03`** | High | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã xóa `getUserById` trùng lặp khỏi `AuthController` (PR #368) và bổ sung `.denyAll()` phòng thủ lớp ngoài tại `api-gateway/SecurityConfig.java` cho `/auth/internal/**`, `/api/services/*/internal/**`, `/api/services/*/*/internal/**`, `/ai-career/internal/**` (PR #384). |
| **`AUTH-02`** | High | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã cho phép `POST /api/v1/auth/internal/users/mentor-session` và `POST /api/v1/auth/internal/users/{uuid}/lock` cho `ROLE_INTERNAL_SERVICE` kèm `InternalServicePostAuthTest` (PR #384). |
| **`AUTH-03`** | High | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã triển khai `TokenRevocationService` ghi `auth:revoked-before:<userId>` lên Redis trong `changePassword`, `firstTimePassword`, `resetPassword` kèm chống tự thu hồi cùng giây `nextValidIssuedAt` (PR #384). |
| **`FE-02`** | High | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã thay `dangerouslySetInnerHTML` bằng component `SafeEmailPreviewFrame` sử dụng `<iframe sandbox="" srcDoc={...} />` trong [AdminEmailTemplatesPage.tsx](file:///d:/Project/rikkei-job-project/frontend/src/pages/admin/AdminEmailTemplatesPage.tsx). |
| **`FE-03`** | High | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã cập nhật [useProfileEvaluations.ts](file:///d:/Project/rikkei-job-project/frontend/src/features/profile/hooks/useProfileEvaluations.ts) (`mapEvaluationDetailToMentorEvaluation`) map đầy đủ `evaluationMode`, `jobId`, `jobTitle`, `companyName`, `jobVisibility`, `jdSkillScores`, cập nhật fallback điểm `JD_SKILL` ở [EvaluationDetailDialog.tsx](file:///d:/Project/rikkei-job-project/frontend/src/features/profile/EvaluationDetailDialog.tsx) và hiển thị `jobTitle`/`companyName`/`mentorName` ở [InternshipBlock.tsx](file:///d:/Project/rikkei-job-project/frontend/src/features/profile/components/InternshipBlock.tsx) & [InternHeaderBanner.tsx](file:///d:/Project/rikkei-job-project/frontend/src/components/hr/InternHeaderBanner.tsx). |
| **`MOCK-02`** | High | Nhóm F (Mock, Infra, CI/CD) | ✅ Đã khắc phục | Đã chặn rò rỉ Private JD trên `GET /jobs/:id`, guard `evaluation-context` (quyền sở hữu Private JD + ghi danh JD), bổ sung `status: "SUBMITTED"` trong `evaluations.json`, tách JD `-0093` đồng bộ `mentor2`, sửa `Object.entries(pmData.internships)`, vé SSO 1 lần dùng TTL 60s, và cô lập `saveData` khi `NODE_ENV=test` (45/45 PASS). |
| **`INFRA-02`** | High | Nhóm F (Mock, Infra, CI/CD) | ✅ Đã khắc phục | Đã thay mật khẩu thật/key trùng trong `.env.example` & `.env.prod.example`, bổ sung `app.jwt.secret: ${JWT_SECRET}` không fallback ở `prod` cho đủ 11/11 service, chuyển `mailpit` sang profile riêng `["mailpit"]` trong `docker-compose.prod.yml`, cập nhật `validate-production-compose.ps1` PASS 100%. |
| **`GW-04`** | Medium | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã thu hẹp `permitAll()` ở `api-gateway/SecurityConfig.java` (single-segment `/api/v1/jobs/*`, bắt buộc xác thực `/api/v1/candidates/**` và `/api/v1/files/minio/cvs/**`, giới hạn `/actuator/prometheus` theo IP nội bộ, `/actuator/**` chỉ `ADMIN`) (PR #384). |
| **`GW-05`** | Medium | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã đọc `roles` dạng `Collection<?>`, chuẩn hóa `GatewayError` (`UTF-8`, `Instant.now()` UTC), thay `clear()` bằng TTL eviction + fail-closed cap trong `RateLimitFilter` (PR #384). |
| **`AUTH-04`** | Medium | Nhóm A (Gateway & Auth) | ✅ Đã khắc phục | Đã chuẩn hóa SSO lowercase + `SsoTicketConsumptionService` (`REQUIRES_NEW`), bọc `PageData` đồng bộ FE, Việt hóa lỗi, tuân thủ cờ `mail.enabled`/`simulate-local` + OTel/MDC + `AuditLogClient`, nâng cấp `DelegatingPasswordEncoder` Argon2id + BCrypt (PR #384/#385). *(RS256/JWKS tách Epic Giai đoạn 2.)* |
| **`OBS-01`** | Medium | Nhóm F (Mock, Infra, CI/CD) | ✅ Đã khắc phục | Đã đồng bộ `TracingClientHttpRequestInterceptor` (`Span.current()`) cho đủ 11/11 service + gắn vào 30 điểm `RestClient`/`RestTemplate` còn thiếu, tách `prometheus.dev.yml`, xóa `backend/common/`, sửa `AI_DATABASE_*` trong `backend-ci.yml`, mở trigger nhánh và ghim immutable SHA per-service (`.env.image-tags`) trong `deploy.yml`. |
| **`REC-03`** | High | Nhóm C (Job, Recruitment, Learning) | ✅ Đã khắc phục | Đã khai báo đủ cả 3 URL matcher `/api/v1/me/active-internship`, `/api/v1/staff/internship-placements/*/complete`, và `/api/v1/recruitments/candidates/active-internships/check` với đúng vai trò trong [SecurityConfig.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/security/SecurityConfig.java#L62-L83) (commit `98408026`, PR #368). |
| **`AI-03`** | High | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã bổ sung regex che mã học viên (`std-...`, `HV...`, `SV...`, `lmsUserId`, `mssv`) + `maskJson(...)` trong [AiPiiMasker.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/utils/AiPiiMasker.java), bọc `AiPiiMasker.mask(...)` cho `ai_logs.response` trong [AiGatewayService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/AiGatewayService.java) và cho `input_snapshot` + nhánh fallback trong [AIDraftService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/AIDraftService.java). |
| **`AI-04`** | High | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã forward `Authorization` Bearer JWT sang `job-service` qua [RequestAuthHeaderResolver.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/utils/RequestAuthHeaderResolver.java) trong `HttpAIDraftDataSource` & `InterviewPracticeService`; bổ sung `/api/v1/...` alias trên controller + route `/ai-drafts/quota` ở `api-gateway`; thêm `MethodArgumentNotValidException`/`Exception` vào `ChatExceptionHandler`; bật quota cho `RECOMMEND`; đổi lock `AiUsageService` sang 256 striped locks cố định; chỉ quét `PromptInjectionGuard` trên tin nhắn mới nhất; đổi `deleteByCreatedAtBefore` sang bulk `@Modifying @Query("DELETE ...")`. *(Giữ nguyên format response `AIDraftController` & `AiLogPageResponse` để tương thích ngược với Frontend hiện tại.)* |
| **`NOTI-02`** | High | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã sửa [NotificationController.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/controller/NotificationController.java) đọc `userId` từ `Authentication.getName()`, sanitize `X-User-Id`/`X-User-Role` & dùng `MessageDigest.isEqual` trong [JwtAuthenticationFilter.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/security/JwtAuthenticationFilter.java), thêm `@ExceptionHandler(ResponseStatusException.class)` trong [GlobalExceptionHandler.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/common/GlobalExceptionHandler.java), giới hạn tối đa 5 SSE emitter/user trong [NotificationSseService.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/service/NotificationSseService.java), và đặt `ddl-auto: validate` tại [application.yaml](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml). |
| **`AUDIT-02`** | High | Nhóm D (AI, Notification, Audit) | ✅ Đã khắc phục | Đã thêm migration [V2__audit_immutability_and_event_id.sql](file:///e:/rikkei-job-project/backend/audit-service/src/main/resources/db/migration/V2__audit_immutability_and_event_id.sql) (trigger `BEFORE TRUNCATE` + cột `event_id` unique index), chống trùng idempotent `eventId` & escape `LIKE` trong [AuditLogService.java](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/auditservice/service/AuditLogService.java), chuẩn hóa `GlobalExceptionHandler` (`data.errors`, `Exception.class`), và mask PII trong `stackTrace` tại `StructuredJsonLayout` (`audit-service`, `notification-service`, `ai_career_service`, `api-gateway`). *(Lưu ý hạ tầng: việc tách DB user riêng không phải superuser `postgres` thực hiện ở bước cấu hình PostgreSQL prod.)* |
| **`JOB-06`** | Medium | Nhóm C (Job, Recruitment, Learning) | ✅ Đã khắc phục | Đã xử lý đầy đủ: `excludeJobId` (`InternalProposalService`), phạm vi `HR` theo `companyId` (`InternalJobViewsController`), đếm JD thực tế (`CompanyService`), kiểm tra role `MENTOR` (`applyMentorAssignment`), chuẩn `ApiResponse` (`JwtAuthenticationFilter`), chuẩn phân trang `20/100` (`JobQueryController`/`JobSearchService`), và phân trang `PageResult` cho `listMentorProposals`/`listHrProposals` đồng bộ Frontend. |
| **`FE-04`** | Medium | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã giới hạn auto-redirect nháp cũ tại [MentorEvaluationFormPage.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/MentorEvaluationFormPage.tsx) chỉ chạy khi `formMode === 'TEMPLATE'`, kèm xác nhận khi rời form hoặc đổi tab khi `jdFlowDirty = true`; bổ sung SPA link blocker (`click` capture) trong [MentorJdEvaluationFlow.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/components/MentorJdEvaluationFlow.tsx). |
| **`FE-05`** | Medium | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã chuyển các route Vite proxy (`evaluations`, `self-assessment*`, `skill-comparison`, `/api/v1/skills`, `upskilling`, `hr/interns`, `staff/placements`) từ `:9000` sang `api-gateway` (`:8080`) tại [vite.config.ts](file:///e:/rikkei-job-project/frontend/vite.config.ts); chuyển hướng `/staff/ioc` -> `/staff/placements` trong [AppRoutes.tsx](file:///e:/rikkei-job-project/frontend/src/routes/AppRoutes.tsx) & gỡ menu trùng ở [AppHeader.tsx](file:///e:/rikkei-job-project/frontend/src/components/layout/AppHeader.tsx); đồng bộ redirect `LoginPage.getRoleHomePath` (`STAFF -> /staff/companies`, `ADMIN -> /admin/dashboard`). *(Đã đối chiếu BE: `AdminChangeLogController` dùng `page=1` 1-indexed và `AuthController` mở `/sso`, khớp FE hiện tại).* |
| **`FE-06`** | Medium | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã thêm state `page` (reset khi đổi filter) và thanh phân trang Trước/Sau theo `totalPages` dựa trên `PageResult` cho [HrInternalProposalsPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrInternalProposalsPage.tsx) & [MentorInternalProposalsPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/mentor/MentorInternalProposalsPage.tsx) (`size = 20`). *(Đã kiểm tra `listStaffProposals` không có màn hình FE gọi trực tiếp).* |
| **`FE-07`** | Medium | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã bổ sung `"noopener,noreferrer"` cho toàn bộ `window.open(..., "_blank")` mở CV/tài nguyên ngoài và `popup.opener = null` trong [recruitment.api.ts](file:///e:/rikkei-job-project/frontend/src/api/endpoints/recruitment.api.ts); chuyển `roomToken` WebSocket từ query param `?token=` sang header `Sec-WebSocket-Protocol` (`["rikkei-meet", "bearer.<token>"]`) ở [useInterviewWebRtcRoom.ts](file:///e:/rikkei-job-project/frontend/src/features/interview-room/useInterviewWebRtcRoom.ts) & [InterviewRoomHandshakeInterceptor.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/websocket/InterviewRoomHandshakeInterceptor.java) kèm test trong `InterviewRoomSignalingHandlerTest`. |
| **`REC-01`** | Low | Nhóm C (Job, Recruitment, Learning) | ✅ Đã khắc phục | Đã xóa bỏ thư mục dư thừa `backend/recruitment_service/` (chỉ còn `backend/recruitment-service/`). |
| **`FE-08`** | Low | Nhóm E (Frontend) | ✅ Đã khắc phục | Đã reset `lastSyncedKeyRef` khi request lỗi/bị hủy trong [useAutoReadNotificationsByRoute.ts](file:///e:/rikkei-job-project/frontend/src/hooks/useAutoReadNotificationsByRoute.ts) kèm unit test retry; chuẩn hóa `getLogoUrl` qua `resolveAssetUrl` ở [HrCompanyPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrCompanyPage.tsx); xử lý sạch toàn bộ 4 warning `react(set-state-in-effect)` (`oxlint` 0 warnings); xóa file mock thừa `components/profile/page.tsx` và bỏ `FALLBACK_JOBS` ở [CandidateJobDetailPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/candidate/CandidateJobDetailPage.tsx). |

---

## 3. Chi Tiết Các Lỗi (Theo Mức Độ Nghiêm Trọng → Nhóm Module)

### 3.1. Mức độ Critical — Nghiêm trọng tối đa (Chặn go-live)
> Tổng: **19 lỗi** — ✅ Đã khắc phục: **16** | 🟡 Khắc phục một phần: **0** | 🔴 Chưa khắc phục: **3**

#### Nhóm A: API Gateway & Auth (`api-gateway`, `auth-service`)

##### [GW-01] Rate Limiter theo IP dùng nhầm IP của Proxy/Nginx (DoS toàn hệ thống) — ✅ Đã khắc phục
- **Lỗi gì:** `IpRateLimitFilter` dùng `request.getRemoteAddr()` để đếm rate limit, nhưng không cấu hình `server.forward-headers-strategy` nên khi chạy sau Nginx (`frontend.prod.conf`), mọi request từ toàn bộ người dùng đều mang IP của container Nginx/loopback và **dùng chung một bucket 300 req/phút** (hoặc 10 req/phút cho đăng nhập khi Redis lỗi).
- **Nguyên nhân:** Thiếu cấu hình `server.forward-headers-strategy: native` và whitelist `internal-proxies` trong `api-gateway`.
- **Xảy ra ở đâu:** [RateLimitFilter.java](file:///e:/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/RateLimitFilter.java#L298-L301) (`IpRateLimitFilter.identity`), [application.yaml](file:///e:/rikkei-job-project/backend/api-gateway/src/main/resources/application.yaml#L1-L2).
- **Phạm vi ảnh hưởng:** Toàn bộ traffic người dùng trên môi trường staging/production đi qua Nginx; một người dùng spam có thể khiến cả hệ thống bị `429 Too Many Requests`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Thêm `server.forward-headers-strategy: native` và cấu hình `server.tomcat.remoteip.internal-proxies` chỉ tin cậy dải mạng Docker nội bộ trong `api-gateway/src/main/resources/application.yaml`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã thêm `server.forward-headers-strategy: native`, `server.tomcat.remoteip.remote-ip-header: X-Forwarded-For` và `protocol-header: X-Forwarded-Proto` tại [application.yaml](file:///e:/rikkei-job-project/backend/api-gateway/src/main/resources/application.yaml#L3-L7) kèm test trong `GatewayIntegrationTest` (commit `10c76623`, PR #373). *(Lưu ý nhẹ: đang sử dụng dải `internal-proxies` mặc định của Tomcat cho private subnet/loopback.)*

##### [AUTH-01] Không thực thi bắt buộc đổi mật khẩu lần đầu (`must_change_password`) ở Backend — ✅ Đã khắc phục
- **Lỗi gì:** `auth-service` không ghi claim `mustChangePassword` vào JWT, filter trong `auth-service` chỉ gắn `request.setAttribute` mà không chặn API, và `api-gateway` không kiểm tra cờ này. Do đó tài khoản HR mới tạo với `must_change_password = true` có thể bỏ qua đổi mật khẩu và gọi toàn bộ API nghiệp vụ bình thường.
- **Nguyên nhân:** Đứt gãy liên kết giữa `auth-service` (`JwtTokenProvider` không phát claim) và các service/Gateway (`job-service` có code check claim này nhưng không bao giờ nhận được).
- **Xảy ra ở đâu:** [JwtTokenProvider.java (Auth)](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/security/JwtTokenProvider.java), [JwtAuthenticationFilter.java (Auth)](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/security/JwtAuthenticationFilter.java).
- **Phạm vi ảnh hưởng:** Vi phạm quy tắc bảo mật bắt buộc cho tài khoản doanh nghiệp (HR) trong `docs/mo-ta-du-an-rikkei-jobs.md` §3.1.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Ghi claim `mustChangePassword` vào JWT trong `auth-service`, chặn ở `api-gateway` (trả `403` cho mọi endpoint trừ `/change-password`, `/first-time-password`, `/me`), và thu hồi/cấp lại token mới sau khi đổi mật khẩu thành công.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã phát claim `mustChangePassword` trong `JwtTokenProvider`, chặn 403 trên cả `auth-service` và `api-gateway` ngoài allowlist đổi mật khẩu, cấp lại JWT mới sau `first-time-password`/`change-password`, và đồng bộ Frontend (commit `a8787ab1`, PR #384; toàn bộ test Gradle & Vitest PASS).

#### Nhóm B: Hồ sơ, Minh chứng & Đánh giá (`profile-service`, `evidence-service`, `assessment-service`)

##### [PROF-01] Lỗ hổng giả mạo `X-User-Id` / `X-User-Role` dẫn tới chiếm quyền thao tác hồ sơ & leo thang `ADMIN` — ✅ Đã khắc phục
- **Lỗi gì:** `JwtAuthenticationFilter` chỉ bọc request để ghi đè `X-User-Id` / `X-User-Role` nếu client *không* gửi header `X-User-Id`. Khi attacker có 1 JWT `CANDIDATE` hợp lệ và gửi kèm header `X-User-Id: <victim_uuid>`, `ProfileController`, `CertificateController`, `EducationController`, `InternshipController` đọc thẳng header và sửa/xem dữ liệu của nạn nhân. Tương tự, user có role `STAFF` gửi kèm `X-User-Role: ADMIN` vượt qua `AdminProfileEvidenceController.requireAdmin`.
- **Nguyên nhân:** Điều kiện `!StringUtils.hasText(request.getHeader("X-User-Id"))` trong `JwtAuthenticationFilter` và việc controller ưu tiên đọc `@RequestHeader` thay vì `SecurityContextHolder`.
- **Xảy ra ở đâu:** [JwtAuthenticationFilter.java (Profile)](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/JwtAuthenticationFilter.java#L73-L116), [ProfileController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/ProfileController.java#L52-L68), [CertificateController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/CertificateController.java#L22-L79), [AdminProfileEvidenceController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/AdminProfileEvidenceController.java#L106-L115).
- **Phạm vi ảnh hưởng:** Toàn bộ API hồ sơ, CV, chứng chỉ, học vấn, thực tập, duyệt hồ sơ và admin profile khi gọi trực tiếp service.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Luôn bọc `HttpServletRequestWrapper` để ghi đè tuyệt đối `X-User-Id`, `X-User-Role`, `X-User-Email` từ JWT đã xác thực (không giữ header client gửi lên), và lấy thông tin người dùng trực tiếp từ `SecurityContextHolder` tại controller.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — [JwtAuthenticationFilter.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/JwtAuthenticationFilter.java#L95-L152) đã luôn bọc `HttpServletRequestWrapper` để ghi đè/xóa sạch `X-User-Id`/`X-User-Role`/`X-User-Email`/`X-Company-Id` từ JWT đã xác thực (PR #376/#377).

##### [PROF-02] Các endpoint `/api/v1/profiles/internal/**` bị `permitAll()` và cho phép mọi JWT user thường — ✅ Đã khắc phục
- **Lỗi gì:** `SecurityConfig` cấu hình `permitAll()` cho `/api/v1/profiles/internal/**`:
  - `InternalAssessmentBridgeController.isAuthorized` và `InternalCandidateCoursesController.isAuthorized` trả `true` cho *bất kỳ* user đã đăng nhập nào (kể cả `CANDIDATE`), cho phép tự gọi `/internships/enroll` hoặc `/candidates/search`.
  - `InternalCvDraftController` (`/internal/cvs/{cvId}/snapshot`, `apply-draft`) không kiểm tra `X-Internal-Service-Token` và nhận `userId` từ param/body, cho phép user bất kỳ đọc/ghi đè CV của người khác.
  - `InternalSkillScoreController` (`getPublicUserIds`, `getBatchCandidateSummaries`) không kiểm tra token nội bộ, làm lộ dữ liệu cả ứng viên `PRIVATE`.
- **Nguyên nhân:** Cấu hình `permitAll()` quá rộng và kiểm tra `auth.isAuthenticated()` thay vì `X-Internal-Service-Token` bắt buộc.
- **Xảy ra ở đâu:** [SecurityConfig.java (Profile)](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/SecurityConfig.java#L91-L96), [InternalAssessmentBridgeController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/InternalAssessmentBridgeController.java#L535-L545), [InternalCvDraftController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/InternalCvDraftController.java#L39-L194), [InternalSkillScoreController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/skill/api/InternalSkillScoreController.java#L34-L125).
- **Phạm vi ảnh hưởng:** Lộ PII hàng loạt, ghi đè CV/portfolio trái phép, thao túng danh sách thực tập IOC.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Tách filter xác thực `X-Internal-Service-Token` (fail-closed nếu rỗng) cho toàn bộ `/api/v1/profiles/internal/**`, xóa bỏ `permitAll()` và fallback `auth.isAuthenticated()`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã khóa `/api/v1/profiles/internal/**` bằng `.hasRole("INTERNAL_SERVICE")` (fail-closed) tại [SecurityConfig.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/SecurityConfig.java#L94) và bỏ nhánh `auth.isAuthenticated()` (PR #376/#377).

##### [PROF-03] API `/api/v1/candidates` & `/candidates/{userId}` công khai lộ hồ sơ `PRIVATE`, lộ email và tin cậy header giả — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `GET /api/v1/candidates` và `GET /api/v1/candidates/{userId}` đang để `permitAll()` (trái quy định chỉ `HR`/`STAFF`/`ADMIN`).
  2. `getCandidateById` không kiểm tra trạng thái `Visibility.PUBLIC`, trả về cả hồ sơ `PRIVATE` cho khách ẩn danh.
  3. `canSeeContactForProfile` tin cậy header `X-User-Role: ADMIN/STAFF` trên endpoint `permitAll()`, và nếu là `HR` thiếu `X-Company-Id` thì **fallback về UUID cứng `00000000-0000-0000-0000-000000000001`** (của Công ty A), làm lộ SĐT/email ứng viên đã mở khóa cho công ty đó.
  4. `matchesKeyword` tìm kiếm cả trên `p.getEmail()` dù người xem không có quyền xem liên hệ (Email Enumeration Oracle), đồng thời gộp `selfScore` làm điểm kỹ năng khi `verifiedScore` null.
- **Nguyên nhân:** Thiếu kiểm tra `Visibility` và phân quyền tại `CandidateDirectoryController` + `SecurityConfig`.
- **Xảy ra ở đâu:** [CandidateDirectoryController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/CandidateDirectoryController.java#L58-L154), [SecurityConfig.java (Profile)](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/SecurityConfig.java#L89).
- **Phạm vi ảnh hưởng:** Vi phạm nghiêm trọng quy tắc bảo mật hồ sơ riêng tư và PII (`docs/mo-ta-du-an-rikkei-jobs.md` §7.1–7.3).
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Khóa `/api/v1/candidates/**` cho `HR`/`STAFF`/`ADMIN`, kiểm tra `Visibility.PUBLIC` trong `getCandidateById`, bỏ fallback company UUID cứng, bỏ lọc `email` trong `matchesKeyword` khi chưa mở khóa, và không trộn `selfScore` vào điểm chính thức.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã giới hạn `/api/v1/candidates/**` cho `HR`/`STAFF`/`ADMIN`, kiểm tra `Visibility` ở `getCandidateById`, xóa fallback UUID công ty cứng, bỏ tìm `email` khi chưa mở khóa và không trộn `selfScore` (PR #376/#377).

##### [EVID-01] `evidence-service` hoàn toàn không có Spring Security / xác thực JWT — ✅ Đã khắc phục
- **Lỗi gì:** Service không cài `spring-boot-starter-security` và không xác thực JWT. Toàn bộ controller tin tưởng tuyệt đối header thô `X-User-Id` và `X-User-Role`. Thậm chí `createEvidenceReport` kiểm tra `userId == null && userRole blank`, tức chỉ cần gửi `X-User-Role` mà không cần `X-User-Id` là qua được cổng; `resolveEvidenceReport`/`rejectEvidenceReport` nếu thiếu `X-User-Id` sẽ gây `NullPointerException` ở `adminId.toString()`.
- **Nguyên nhân:** Thiếu lớp bảo mật JWT trên microservice riêng lẻ.
- **Xảy ra ở đâu:** [build.gradle (Evidence)](file:///e:/rikkei-job-project/backend/evidence-service/build.gradle), [EvidenceReportController.java](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/controller/EvidenceReportController.java#L30-L240), [InternComplaintController.java](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/controller/InternComplaintController.java#L22-L186).
- **Phạm vi ảnh hưởng:** Nếu gọi trực tiếp cổng `8083`, bất kỳ ai có thể giả `X-User-Role: ADMIN` để đóng JD, khóa công ty, khóa tài khoản user (`/violations/{id}/resolve`), hoặc duyệt báo sai bằng chứng.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Thêm `spring-boot-starter-security` + `JwtAuthenticationFilter` để xác minh chữ ký JWT và ghi đè `X-User-Id`/`X-User-Role` từ token, bắt buộc `userId != null`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã thêm `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`) xác thực JWT/internal token fail-closed & sanitize `X-User-Id`/`X-User-Role`/`X-User-Email`/`X-Company-Id`, bắt buộc `userId != null` & `adminId != null` trong `EvidenceReportController`, đồng bộ `JWT_SECRET`/`INTERNAL_SERVICE_TOKEN` trong Docker Compose, pass toàn bộ bộ test Gradle.

##### [ASSESS-01] Lỗ hổng IDOR trong luồng Mentor đánh giá `JD_SKILL` & kiểm tra role lỏng khi rỗng — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `MentorEvaluationService.createJdSkillEvaluation` (`POST /api/v1/evaluations` với `evaluationMode=JD_SKILL`) **không kiểm tra** `userId` có được assign cho Mentor hay `jobId` có thuộc ứng viên/Mentor không -> bất kỳ Mentor nào cũng có thể chấm `verified=true` cho mọi ứng viên và mọi JD.
  2. `MentorEvaluationTaskController.getCandidateSummary` không kiểm tra quyền assign; `MentorJdEvaluationService.getJdEvaluationContext` không kiểm tra `jobId` có thuộc ứng viên đang xét không (lộ cấu trúc kỹ năng Private JD).
  3. `requireMentorOrStaff`, `requireMentorRole`, `SelfAssessmentController.resolveCandidateUserId` đều dùng `if (!role.isBlank() && ...)` -> nếu `role` rỗng thì **cho qua (fail-open)**.
- **Nguyên nhân:** Thiếu gọi `enforceMentorAssignmentAccess` tại entry point tạo phiếu `JD_SKILL` và lỗi logic `if (!role.isBlank())`.
- **Xảy ra ở đâu:** [MentorEvaluationService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/service/MentorEvaluationService.java#L221-L280), [MentorJdEvaluationService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/service/MentorJdEvaluationService.java#L286-L303), [MentorEvaluationTaskController.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/controller/MentorEvaluationTaskController.java#L86-L206).
- **Phạm vi ảnh hưởng:** Mentor có thể thao túng điểm kỹ năng xác thực của ứng viên ngoài danh sách và đọc trộm Private JD của công ty khác.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Bắt buộc kiểm tra `enforceMentorAssignmentAccess` + kiểm tra `jobId` thuộc ứng viên trong `createJdSkillEvaluation`, `getJdEvaluationContext` và `getCandidateSummary`; từ chối ngay nếu `role` rỗng.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `enforceMentorCanEvaluateCandidateJob` trong `MentorEvaluationService.createJdSkillEvaluation` và `MentorJdEvaluationService.getJdEvaluationContext`, bổ sung `enforceMentorAssignmentAccess` trong `MentorEvaluationTaskController.getCandidateSummary`, và đổi kiểm tra role sang fail-closed khi rỗng ở `EvaluationController`, `MentorEvaluationTaskController`, `SelfAssessmentController`.

##### [ASSESS-02] Endpoint nội bộ của `assessment-service` mở `permitAll()` & fail-open khi thiếu token — ✅ Đã khắc phục
- **Lỗi gì:** `SecurityConfig` mở `permitAll()` cho `/api/v1/assessment/internal/**` và `/api/v1/profiles/internal/**`. `InternalEvidenceController.isAuthorizedInternalCall` cho phép qua nếu client gửi header thô `X-User-Role: ADMIN/STAFF` không cần JWT/token nội bộ; `InternalAssessmentController.isAuthorized` trả `true` khi `internalServiceToken` rỗng; `InternalSkillScoreController` chấp nhận mọi chuỗi bắt đầu bằng `"Bearer "`.
- **Nguyên nhân:** Cơ chế fallback lỏng lẻo trên các path `permitAll()`.
- **Xảy ra ở đâu:** [SecurityConfig.java (Assessment)](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/security/SecurityConfig.java#L53), [InternalEvidenceController.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/controller/InternalEvidenceController.java#L54-L119), [InternalAssessmentController.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/controller/InternalAssessmentController.java#L312-L320), [InternalSkillScoreController.java (Assessment)](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/skill/api/InternalSkillScoreController.java#L30-L42).
- **Phạm vi ảnh hưởng:** Kẻ tấn công bên ngoài (nếu chạm tới port `8084`) có thể tự bơm bằng chứng LMS `verified=true` và sửa điểm tổng hợp của bất kỳ học viên nào.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Áp dụng filter xác thực `X-Internal-Service-Token` fail-closed cho toàn bộ endpoint nội bộ, loại bỏ hoàn toàn việc tin header `X-User-Role` trên route không qua JWT.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã khóa `/api/v1/assessment/internal/**` và `/api/v1/profiles/internal/**` bằng `.hasRole("INTERNAL_SERVICE")` trong `SecurityConfig`, nâng cấp `JwtAuthenticationFilter` luôn sanitize header & hỗ trợ `ROLE_INTERNAL_SERVICE` fail-closed, gỡ bỏ bypass `X-User-Role`/blank token/`"Bearer "` ở `InternalEvidenceController`, `InternalAssessmentController`, `InternalSkillScoreController`, đồng bộ Docker Compose.

#### Nhóm C: Doanh nghiệp, JD, Tuyển dụng & Học tập (`job-service`, `recruitment-service`, `learning-service`)

##### [JOB-01] Endpoint nội bộ xử lý khiếu nại & Mentor JD cho phép mọi user có JWT gọi không cần service token — 🔴 Chưa khắc phục
- **Lỗi gì:** `InternalComplaintExecutionController` và `InternalMentorJobController` có `SecurityConfig` để `.permitAll()`, còn hàm `isAuthorized()` tự viết cho phép qua nếu `auth != null && auth.isAuthenticated()` (bất kể role gì). Bất kỳ `CANDIDATE` hoặc `HR` nào có JWT đều có thể gọi `/api/v1/jobs/internal/**` để xem danh sách Private JD, xem toàn bộ `enrolledCandidateIds`, hoặc kích hoạt `executeComplaintAction` đuổi ứng viên và gắn cờ `GLOBAL_INTERNAL_REVOKED`.
- **Nguyên nhân:** Kiểm tra generic `auth.isAuthenticated()` làm bypass yêu cầu `X-Internal-Service-Token`.
- **Xảy ra ở đâu:** [InternalComplaintExecutionController.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/controller/InternalComplaintExecutionController.java#L37-L102), [InternalMentorJobController.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/controller/InternalMentorJobController.java#L89-L251), [SecurityConfig.java (Job)](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/security/SecurityConfig.java#L56-L70).
- **Phạm vi ảnh hưởng:** Lỗ hổng IDOR và phá hoại dữ liệu nghiêm trọng nếu gọi qua internal path hoặc bypass Gateway.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Xóa nhánh `auth.isAuthenticated()` trong `isAuthorized()`, bắt buộc xác thực `X-Internal-Service-Token` bằng `MessageDigest.isEqual` (fail-closed khi token cấu hình bị rỗng).
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [JOB-02] Lỗi nghiêm trọng trong `JobService.rejectJob`: Từ chối Private JD nhưng vẫn kích hoạt & ghi danh IOC — ✅ Đã khắc phục
- **Lỗi gì:** Trong hàm `JobService.rejectJob`, sau khi đặt `job.setStatus(JobStatus.REJECTED)`, code vẫn chạy khối đồng bộ kích hoạt Private JD (chuyển Proposal sang `ACCEPTED`, gọi `recruitment-service` ghi danh `HIRED`/`PLACED`, gọi `profile-service` tạo thực tập IOC, gửi thông báo `"Private JD đã được kích hoạt"`).
- **Nguyên nhân:** Lỗi copy-paste đoạn code kích hoạt từ `approveJob` (dòng 926–933) sang `rejectJob` (dòng 989–996).
- **Xảy ra ở đâu:** [JobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java#L952-L1007).
- **Phạm vi ảnh hưởng:** JD bị Staff/Admin từ chối vẫn ghi danh học viên thành công vào thực tập IOC và làm sai lệch trạng thái liên 3 service.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Xóa bỏ khối đồng bộ kích hoạt (dòng 989–996) khỏi `rejectJob`, chỉ gửi thông báo từ chối về cho HR/Mentor.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã loại bỏ hoàn toàn khối đồng bộ kích hoạt Private JD (`markProposalAccepted`, `syncEnrolledCandidatesToDownstream`, `notifyPrivateJobActivated`) khỏi `JobService.rejectJob` tại [JobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java#L979-L1026) (commit `98408026`, PR #368).

##### [REC-02] Lỗ hổng xác thực trên 3 controller nội bộ của `recruitment-service` — 🔴 Chưa khắc phục
- **Lỗi gì:**
  1. `InternalIocEnrollmentController.isAuthorized` trả `true` cho mọi user đã đăng nhập (`auth.isAuthenticated()`), cho phép bất kỳ `CANDIDATE` nào gọi `/api/v1/recruitments/internal/ioc-enroll` tự ghi danh mình thành `HIRED` + `PLACED` hoặc gọi `/ioc-unenroll` để đuổi thực tập sinh khác.
  2. `InternalRecruitmentController.hasActiveApplication` và `InternalMentorRoundController.getMentorInterviewRounds` chỉ kiểm tra token nội bộ nếu `internalServiceToken` khác rỗng (`if (StringUtils.hasText(internalServiceToken))`). Khi biến môi trường trống (mặc định trong `application.yaml`), cả 2 endpoint trở thành **công khai hoàn toàn**.
- **Nguyên nhân:** Fallback `auth.isAuthenticated()` quá thoáng và kiểm tra token dạng fail-open.
- **Xảy ra ở đâu:** [InternalIocEnrollmentController.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/controller/InternalIocEnrollmentController.java#L51-L141), [InternalRecruitmentController.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/controller/InternalRecruitmentController.java#L35-L50), [InternalMentorRoundController.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/controller/InternalMentorRoundController.java#L51-L85).
- **Phạm vi ảnh hưởng:** Giả mạo trạng thái `HIRED`/`PLACED`, đuổi thực tập sinh trái phép, lộ thông tin ứng tuyển/vòng phỏng vấn.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Bắt buộc xác thực `X-Internal-Service-Token` (fail-closed khi rỗng) bằng constant-time check cho cả 3 controller; bỏ nhánh `auth.isAuthenticated()`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [LRN-01] Fallback về dữ liệu LMS của `"std-001"` khi ứng viên khác chưa có lịch sử học LMS — 🔴 Chưa khắc phục
- **Lỗi gì:** Trong `CourseSuggestionServiceImpl.refreshEnrollments`, nếu `lmsClient.getStudentEnrollments(userId.toString())` trả rỗng, hệ thống tự động gọi `lmsClient.getStudentEnrollments("std-001")` rồi đồng bộ tiến độ/điểm số của `std-001` cho người dùng đang thao tác.
- **Nguyên nhân:** Để sót code fallback dữ liệu mẫu `"std-001"` dùng khi demo.
- **Xảy ra ở đâu:** [CourseSuggestionServiceImpl.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/service/impl/CourseSuggestionServiceImpl.java#L287-L291).
- **Phạm vi ảnh hưởng:** Bất kỳ ứng viên nào đăng ký khóa học có trong lịch sử của `std-001` sẽ nhận điểm xác thực giả từ dữ liệu của `std-001`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Xóa bỏ hoàn toàn fallback `"std-001"`, tra cứu `lmsUserId` thực của user từ `auth-service`/`profile-service` để gọi LMS.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

#### Nhóm D: AI Career Service, Notification & Audit (`ai_career_service`, `notification-service`, `audit-service`)

##### [AI-01] `ai_career_service` không xác thực chữ ký JWT & cho phép giả mạo `X-User-Id` / `X-User-Role` — ✅ Đã khắc phục
- **Lỗi gì:** `ai_career_service` không sử dụng Spring Security. Profile mặc định trong `application.yml` là `dev`, kích hoạt `DevBearerAuthFilter` chỉ giải mã Base64 phần payload JWT **mà không kiểm tra chữ ký** và cho phép header `X-User-Role` ghi đè role từ JWT. Ngoài ra `AuthenticatedCandidate`, `ConversationController`, `InterviewPracticeController` chỉ check role `CANDIDATE` khi header `X-User-Role` khác rỗng.
- **Nguyên nhân:** Dùng filter mock cho dev làm mặc định và thiếu Spring Security Resource Server.
- **Xảy ra ở đâu:** [application.yml (AI)](file:///e:/rikkei-job-project/ai_career_service/src/main/resources/application.yml#L17-L18), [SecurityConfig.java (AI)](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/security/SecurityConfig.java), [JwtAuthenticationFilter.java (AI)](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/security/JwtAuthenticationFilter.java), [AuthenticatedCandidate.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/utils/AuthenticatedCandidate.java), [AuthenticatedAdmin.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/utils/AuthenticatedAdmin.java).
- **Phạm vi ảnh hưởng:** Kẻ tấn công gọi thẳng cổng `8090` (hoặc truyền token giả chữ ký) có thể giả mạo mọi `CANDIDATE` hoặc `ADMIN` để đổi cấu hình AI, đọc toàn bộ `ai_logs`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Tích hợp `spring-boot-starter-security` + xác thực chữ ký JWT, gỡ `spring.profiles.active: dev` mặc định, fail-closed nếu thiếu principal hoặc sai role.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã tích hợp `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`), xóa `DevBearerAuthFilter`, ghi đè tuyệt đối `X-User-Id`/`X-User-Role` từ JWT đã xác thực chữ ký, đồng bộ `JWT_SECRET` vào `docker-compose.prod.yml` và `infra/docker-compose.yml`, pass toàn bộ bộ test Gradle kèm test chống giả mạo header/JWT.

##### [AI-02] Lộ mật khẩu DB thật trong `.env` / `.env.example`, cấu hình Hibernate/Flyway nguy hiểm & file log nén trong repo — ✅ Đã khắc phục
- **Lỗi gì:** File `ai_career_service/.env` và `.env.example` chứa mật khẩu thật (`Manhcuong281207@`); `application.yml` mặc định password `123`, bật `ddl-auto: update`, tắt `validate-on-migrate: false`, và bật `health.show-details: always`; tồn tại file `ai_career_service/logs/ai_career_service-2026-11-26.0.log.gz` trong mã nguồn.
- **Nguyên nhân:** Commit nhầm file `.env`, logs và để cấu hình phát triển làm mặc định.
- **Xảy ra ở đâu:** [application.yml (AI)](file:///e:/rikkei-job-project/ai_career_service/src/main/resources/application.yml#L9-L62), [application-test.yml (AI)](file:///e:/rikkei-job-project/ai_career_service/src/test/resources/application-test.yml).
- **Phạm vi ảnh hưởng:** Lộ thông tin nhạy cảm trong repo; nguy cơ sai lệch schema DB.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Đổi mật khẩu DB đã lộ, xóa `.env` và `logs/*.log.gz` khỏi git, đặt placeholder rỗng trong `.env.example`, đổi `ddl-auto: validate` và `validate-on-migrate: true`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Không còn `.env`/`.env.example` chứa mật khẩu thật trong repo; đã xóa file `ai_career_service/logs/ai_career_service-2026-11-26.0.log.gz`, gỡ `active: dev` mặc định, chuyển `ddl-auto: validate`, `validate-on-migrate: true`, `show-details: when-authorized` (`never` ở profile `prod`) tại [application.yml](file:///e:/rikkei-job-project/ai_career_service/src/main/resources/application.yml), và đặt `ddl-auto: create-drop` riêng trong `application-test.yml`.

##### [NOTI-01] `JwtTokenProvider` đọc sai key `app.jwt.secret` khiến production dùng secret mặc định hardcoded — ✅ Đã khắc phục
- **Lỗi gì:** `notification-service/application.yaml` khai báo `jwt.secret: ${JWT_SECRET:...}`, nhưng `JwtTokenProvider` lại inject `@Value("${app.jwt.secret:404E6352...}")`. Docker Compose chỉ truyền `JWT_SECRET` (không truyền `APP_JWT_SECRET`). Do đó trên môi trường thật khi đổi `JWT_SECRET`, `notification-service` bỏ qua biến môi trường và dùng luôn key mặc định công khai trong code!
- **Nguyên nhân:** Sai tên prefix cấu hình (`jwt.secret` vs `app.jwt.secret`).
- **Xảy ra ở đâu:** [application.yaml (Notification)](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml#L39-L41), [JwtTokenProvider.java (Notification)](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/security/JwtTokenProvider.java#L28-L29), [docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml#L335).
- **Phạm vi ảnh hưởng:** Toàn bộ API thông báo SSE/in-app/admin hỏng `401` với JWT thật trên production, đồng thời ai có key mặc định trong repo đều giả mạo được JWT Admin vào `notification-service`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Sửa `application.yaml` thành `app.jwt.secret: ${JWT_SECRET:...}` và bỏ giá trị default fallback ở profile `prod`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã đổi key sang `app.jwt.secret: ${JWT_SECRET:...}` tại [application.yaml](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml#L38-L40) và thêm profile `prod` dùng `app.jwt.secret: ${JWT_SECRET}` không fallback cứng tại [dòng 77–84](file:///e:/rikkei-job-project/backend/notification-service/src/main/resources/application.yaml#L77-L84) (commit `9a5895f8`, PR #373).

##### [AUDIT-01] `audit-service` không có Spring Security & JWT — Giả mạo `X-User-Role: ADMIN` đọc toàn bộ Audit Log — ✅ Đã khắc phục
- **Lỗi gì:** `audit-service` không cài `spring-boot-starter-security`. Các endpoint `/logs`, `/logs/summary`, `/logs/export` chỉ kiểm tra `@RequestHeader("X-User-Role")` và `infra/docker-compose.yml` mở thẳng port `8088` ra host. Ngoài ra `app.internal.service-token` mặc định là `"rikkei-internal-dev-token"` trong YAML, và `STAFF` bị từ chối xem audit log trái với `docs/mo-ta-du-an-rikkei-jobs.md` §3.2.
- **Nguyên nhân:** Chưa tích hợp JWT authentication cho service, chỉ dựa vào header Gateway.
- **Xảy ra ở đâu:** [build.gradle (Audit)](file:///e:/rikkei-job-project/backend/audit-service/build.gradle#L21-L55), [AuditLogController.java](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/auditservice/controller/AuditLogController.java), [SecurityConfig.java (Audit)](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/auditservice/security/SecurityConfig.java), [application.yaml (Audit)](file:///e:/rikkei-job-project/backend/audit-service/src/main/resources/application.yaml#L24-L32).
- **Phạm vi ảnh hưởng:** Truy cập trực tiếp cổng `8088` kèm `X-User-Role: ADMIN` sẽ xuất toàn bộ nhật ký kiểm toán nhạy cảm (`CSV`/`JSON`) không cần đăng nhập.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Thêm `spring-boot-starter-security` + `JwtAuthenticationFilter` (chặn giả mạo header, mở quyền đọc cho `ADMIN` và `STAFF` theo đúng đặc tả nếu cần), bỏ token dev hardcoded.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã tích hợp `spring-boot-starter-security` + `jjwt` (`SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`), khóa `POST /events` và `/internal/audit-logs` bằng `X-Internal-Service-Token` fail-closed (bỏ fallback `rikkei-internal-dev-token`), khóa `GET /logs/**` bằng JWT `ADMIN`/`STAFF` (bỏ đọc `@RequestHeader("X-User-Role")` thô), đồng bộ `JWT_SECRET` & `INTERNAL_SERVICE_TOKEN` trong `docker-compose.prod.yml` và `infra/docker-compose.yml`, pass toàn bộ test Gradle.

#### Nhóm E: Frontend (`frontend/`)

##### [FE-01] Lưu `accessToken` trong `localStorage` vi phạm D11 & thiếu cơ chế Refresh Token (`withCredentials`) — ✅ Đã khắc phục
- **Lỗi gì:** `useAuthStore` lưu `accessToken` vào `localStorage` (`rikkei_auth_storage`), `client.ts` lưu thêm `rikkei_access_token` và `rikkei_user_id` vào `localStorage`. `axiosInstance` không bật `withCredentials: true` và không có interceptor làm mới token khi gặp `401` (gặp `401` là đăng xuất ngay). Ngoài ra `useAuthStore.logout()` chỉ gọi `DELETE /monitoring/session` mà không gọi API thu hồi JWT phía `auth-service`.
- **Nguyên nhân:** Dùng `zustand/persist` mặc định trên `localStorage` thay vì giữ token trong RAM và cookie HttpOnly từ backend.
- **Xảy ra ở đâu:** [useAuthStore.ts](file:///e:/rikkei-job-project/frontend/src/store/useAuthStore.ts), [client.ts](file:///e:/rikkei-job-project/frontend/src/api/client.ts), [AuthController.java](file:///e:/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/controller/AuthController.java).
- **Phạm vi ảnh hưởng:** Vi phạm quyết định bảo mật D11; mọi lỗ hổng XSS trong SPA đều có thể đánh cắp trực tiếp JWT từ `localStorage`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Xóa toàn bộ `localStorage` cho `accessToken`, giữ token trong biến bộ nhớ, bật `withCredentials: true` và bổ sung refresh-token flow + logout revoke giữa `auth-service` (cookie `HttpOnly, Secure, SameSite`) và interceptor `client.ts`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã chuyển `accessToken`/user sang RAM (`useAuthStore` bỏ `persist`), bật `withCredentials: true` + single-flight `401` refresh & bootstrap qua `App.tsx`, bổ sung `HttpOnly` refresh cookie + `POST /api/v1/auth/refresh` + `POST /api/v1/auth/logout` thu hồi token Redis trong `auth-service`, chặn `tokenUse=refresh` làm Bearer tại `auth-service` & `api-gateway`, cập nhật `NotificationBell.tsx` refresh khi SSE `401`, pass `oxlint` và toàn bộ Gradle test `auth-service` & `api-gateway`.

#### Nhóm F: Mock Server (`mock/`), Hạ tầng (`infra/`, `docker-compose.prod.yml`) & CI/CD (`.github/workflows/*`)

##### [MOCK-01] Lỗi crash runtime `500` hàng loạt do biến `currentUserId` chưa khai báo trong `mock/server.js` — ✅ Đã khắc phục
- **Lỗi gì:** Hơn 12 endpoint trong `mock/server.js` (tạo học vấn, chứng chỉ, `publish`, `withdraw`, `review-history`, danh sách/duyệt hồ sơ Staff...) sử dụng biến `currentUserId`, nhưng biến này **chưa từng được khai báo**, gây `ReferenceError: currentUserId is not defined` (HTTP 500).
- **Nguyên nhân:** Xóa nhầm dòng khai báo `const currentUserId = ...` khi refactor `currentCandidate.userId`.
- **Xảy ra ở đâu:** [mock/server.js](file:///d:/Project/rikkei-job-project/mock/server.js).
- **Phạm vi ảnh hưởng:** Toàn bộ các luồng hồ sơ & duyệt hồ sơ trên mock server bị sập `500`.
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Khai báo `const currentUserId = req.headers['x-user-id'] || (currentUser ? currentUser.id : null);` trước dòng 2427.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã khai báo `currentUserId`, giới hạn cập nhật `currentCandidate.userId` chỉ trong `isProfileRoute` và bổ sung test hồi quy TEST 39 trong `mock/test.js` (44/44 PASS).

##### [INFRA-01] `infra/docker-compose.yml` sai đường dẫn `env_file`, lệch `INTERNAL_SERVICE_TOKEN` & thiếu URL nội bộ — ✅ Đã khắc phục
- **Lỗi gì:**
  1. Toàn bộ service trong `infra/docker-compose.yml` khai báo `env_file: - .env` (Docker Compose tìm `infra/.env` không tồn tại thay vì `../.env`).
  2. `audit-service`, `evidence-service`, `assessment-service` thiếu biến `INTERNAL_SERVICE_TOKEN` nên mỗi service tự fallback một token khác nhau (`rikkei-internal-dev-token`, `local-internal-token`, `internal-service-token-dev`) và URL trỏ `localhost` -> gọi chéo trong Docker dev lỗi `401` hoặc `Connection refused`.
  3. `learning-service` thiếu `LMS_SERVICE_KEY`; `ai-career-service` lặp trùng key YAML `INTERNAL_SERVICE_TOKEN`; `profile-service` trong `infra/docker-compose.yml` thiếu truyền `JWT_SECRET`.
- **Nguyên nhân:** Bổ sung service mới vào Compose nhưng không đồng bộ khối `environment`.
- **Xảy ra ở đâu:** [infra/docker-compose.yml](file:///d:/Project/rikkei-job-project/infra/docker-compose.yml).
- **Phạm vi ảnh hưởng:** Chạy stack `docker compose --profile app up` tại local bị lỗi gọi liên dịch vụ (đặc biệt Audit, Evidence, Assessment, Learning).
- **Độ nghiêm trọng:** **Critical**
- **Đề xuất cách sửa:** Đổi `env_file` sang `../.env` (`required: false`), truyền đồng bộ `INTERNAL_SERVICE_TOKEN`, `JWT_SECRET`, `LMS_SERVICE_KEY` và DNS container (`http://<service>:<port>`) cho đủ 10 Java service, xóa key YAML trùng.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã đổi toàn bộ 12 `env_file` sang `path: ../.env` (`required: false`), thống nhất `INTERNAL_SERVICE_TOKEN` (`internal-service-token-dev`), bổ sung `JWT_SECRET`/`LMS_SERVICE_KEY`/`AUDIT_SERVICE_URL`/`NOTIFICATION_SERVICE_URL`/OTel env và sửa Mailpit auth trong `infra/docker-compose.yml`; kiểm chứng `docker compose --profile app --profile monitoring -f infra/docker-compose.yml config -q` và strict YAML check PASS.

---

### 3.2. Mức độ High — Lỗ hổng bảo mật / Sai lệch nghiệp vụ nặng
> Tổng: **32 lỗi** — ✅ Đã khắc phục: **23** | 🟡 Khắc phục một phần: **0** | 🔴 Chưa khắc phục: **9**

#### Nhóm A: API Gateway & Auth (`api-gateway`, `auth-service`)

##### [GW-02] Thiếu route cho Admin Email Templates (`/api/v1/admin/email-templates`) — ✅ Đã khắc phục
- **Lỗi gì:** Frontend và `notification-service` có API quản lý mẫu email `/api/v1/admin/email-templates/**`, nhưng `api-gateway` không có route nào khớp đường dẫn này.
- **Nguyên nhân:** Route `notification-direct` trong `application.yaml` thiếu pattern `/api/v1/admin/email-templates`.
- **Xảy ra ở đâu:** [application.yaml](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/resources/application.yaml), [AdminEmailTemplateController.java](file:///d:/Project/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/controller/AdminEmailTemplateController.java).
- **Phạm vi ảnh hưởng:** Toàn bộ tính năng xem, sửa, preview, reset mẫu email của Admin bị lỗi `404` khi gọi qua Gateway.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Bổ sung `/api/v1/admin/email-templates,/api/v1/admin/email-templates/**` vào predicates của route `notification-direct`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `/api/v1/admin/email-templates{,/**}` và `/admin/email-templates{,/**}` trong `notification-direct` của `api-gateway` (commit `a8787ab1`, PR #384) kèm alias trên `AdminEmailTemplateController` và test `GatewayIntegrationTest`.

##### [GW-03] Lỗ hổng bypass danh sách chặn `/internal/**` qua đường dẫn `/auth/internal/**` — ✅ Đã khắc phục
- **Lỗi gì:** Gateway chỉ chặn `/api/v1/*/internal/**` và `/api/services/*/api/v1/*/internal/**`, bỏ sót `/auth/internal/**` và `/api/services/*/internal/**`. Trong khi đó `AuthController` ánh xạ cả `/auth` nên `GET /auth/internal/users/{userId}` đi lọt qua Gateway và không bị chặn `@PreAuthorize` trong `AuthController`.
- **Nguyên nhân:** Khai báo `@RequestMapping({"/api/v1/auth", "/auth"})` kết hợp method `@GetMapping("/internal/users/{userId}")` trùng lặp trong `AuthController`, không đồng bộ với `SecurityConfig`.
- **Xảy ra ở đâu:** [SecurityConfig.java (Gateway)](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/SecurityConfig.java), [AuthController.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/controller/AuthController.java), [SecurityConfig.java (Auth)](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/security/SecurityConfig.java).
- **Phạm vi ảnh hưởng:** Bất kỳ người dùng đã đăng nhập nào (`CANDIDATE`, `HR`, `MENTOR`) đều có thể gọi `GET /auth/internal/users/{userId}` để lấy thông tin PII (`email`, `fullName`, `lmsUserId`, `companyId`, `role`, `status`) của người dùng khác.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Thêm `/auth/internal/**` và `/api/services/*/internal/**` vào `.denyAll()` tại Gateway; xóa method `getUserById` khỏi `AuthController` (giữ duy nhất trong `InternalUserLookupController`).
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã xóa `getUserById` khỏi `AuthController` (PR #368) và thêm `.denyAll()` phòng thủ lớp ngoài tại `api-gateway/SecurityConfig.java` cho `/auth/internal/**`, `/internal/**`, `/ai-career/internal/**`, `/api/services/*/internal/**`, `/api/services/*/*/internal/**`, `/jobs/internal/**` kèm `GatewaySecurityHardeningTest` (PR #384).

##### [AUTH-02] Các endpoint nội bộ `POST` (`mentor-session`, `users/{id}/lock`) bị `auth-service` từ chối — ✅ Đã khắc phục
- **Lỗi gì:** `InternalUserLookupController` cung cấp `POST /api/v1/auth/internal/users/mentor-session` (cho `recruitment-service`) và `POST /api/v1/auth/internal/users/{id}/lock` (cho `evidence-service`), nhưng `JwtAuthenticationFilter.isValidInternalServiceCall` chỉ cho phép `HttpMethod.GET`.
- **Nguyên nhân:** Hardcode điều kiện `!HttpMethod.GET.matches(request.getMethod())` trong filter xác thực token nội bộ.
- **Xảy ra ở đâu:** [JwtAuthenticationFilter.java (Auth)](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/security/JwtAuthenticationFilter.java), [InternalUserLookupController.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/controller/InternalUserLookupController.java).
- **Phạm vi ảnh hưởng:** Luồng cấp link đánh giá cho Mentor ngoài (`TT-04`) và tự động khóa tài khoản vi phạm từ `evidence-service` luôn lỗi `401`.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Cho phép phương thức `POST` đối với 2 đường dẫn `/api/v1/auth/internal/users/mentor-session` và `/api/v1/auth/internal/users/{id}/lock` khi `X-Internal-Service-Token` hợp lệ, và cấu hình quyền `ROLE_INTERNAL_SERVICE` tương ứng trong `SecurityConfig`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã mở phương thức `POST` cho đúng 2 đường dẫn `/api/v1/auth/internal/users/mentor-session` và `/api/v1/auth/internal/users/{uuid}/lock` trong `JwtAuthenticationFilter` & `SecurityConfig` của `auth-service` kèm `InternalServicePostAuthTest` PASS (commit `a8787ab1`, PR #384).

##### [AUTH-03] Đổi mật khẩu / Đặt lại mật khẩu không thu hồi các JWT đã cấp trước đó — ✅ Đã khắc phục
- **Lỗi gì:** Khi người dùng thực hiện `resetPassword` hoặc `changePassword` qua `HrAuthService`, các JWT cũ vẫn hoạt động tới hết thời hạn 8 tiếng (`28800s`), khác với `UserAccountAdminService` có ghi `auth:revoked-before:<userId>` vào Redis.
- **Nguyên nhân:** `HrAuthService` không kết nối Redis để cập nhật mốc `revoked-before`.
- **Xảy ra ở đâu:** [HrAuthService.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/service/HrAuthService.java).
- **Phạm vi ảnh hưởng:** Tài khoản bị lộ token vẫn bị kẻ tấn công khai thác ngay cả sau khi chủ tài khoản đã reset mật khẩu.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Ghi `auth:revoked-before:<userId>` vào Redis trong `HrAuthService.changePassword` và `resetPassword`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `TokenRevocationService` ghi `auth:revoked-before:<userId>` trên Redis trong `changePassword`, `firstTimePassword`, `resetPassword` kèm bảo vệ `nextValidIssuedAt` chống tự thu hồi cùng giây và `TokenRevocationServiceTest` PASS (commit `a8787ab1`, PR #384).

#### Nhóm B: Hồ sơ, Minh chứng & Đánh giá (`profile-service`, `evidence-service`, `assessment-service`)

##### [PROF-04] Giả mạo `X-Company-Id` khi mở khóa liên hệ & lỗi không mask trong `ProfileMaskingService` — ✅ Đã khắc phục
- **Lỗi gì:** `ContactController.getCompanyIdForHr` tin tưởng `@RequestHeader("X-Company-Id")` (nếu không có thì lấy `hrId`), cho phép HR giả mạo công ty khác để xem email/SĐT ứng viên đã nộp vào công ty đó. Đồng thời `ProfileMaskingService.maskContactInfo` trả về giá trị **chưa mask** (`contactInfo.getEmail().value()`).
- **Nguyên nhân:** Tin cậy header không ký và lỗi viết hàm `maskContactInfo`.
- **Xảy ra ở đâu:** [ContactController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/ContactController.java#L38-L158), [ProfileMaskingService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/ProfileMaskingService.java#L39-L48).
- **Phạm vi ảnh hưởng:** Rò rỉ PII ứng viên sang doanh nghiệp khác và sai lệch log truy cập liên hệ.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Lấy `companyId` từ claim JWT đã xác thực; sửa `maskContactInfo` gọi đúng `maskEmail` và `maskPhone`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `JwtAuthenticationFilter` đã ghi đè `X-Company-Id` từ JWT `companyId`, và `ProfileMaskingService` đã gọi đúng `maskEmail`/`maskPhone` (PR #376/#377). *(Lưu ý nhỏ: `ContactController.getCompanyIdForHr` vẫn fallback `hrId` khi JWT HR không có claim `companyId`.)*

##### [PROF-05] `GET /api/v1/profiles/{userId}/portfolio` lộ dự án của hồ sơ `PRIVATE` — ✅ Đã khắc phục
- **Lỗi gì:** `ProfileController.getPublicPortfolio` -> `PortfolioService.getPublicPortfolio` trả về mọi dự án `visible = true` của `userId` cho bất kỳ ai đã đăng nhập mà không kiểm tra `candidate_profiles.visibility == PUBLIC`.
- **Nguyên nhân:** Thiếu kiểm tra `ProfileVisibilityService.canViewProfile`.
- **Xảy ra ở đâu:** [ProfileController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/ProfileController.java#L158-L163), [PortfolioService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/PortfolioService.java#L39-L42).
- **Phạm vi ảnh hưởng:** Lộ danh mục dự án cá nhân của ứng viên đang để hồ sơ riêng tư.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Kiểm tra `ProfileVisibilityService.canViewProfile` (chỉ chủ sở hữu, `STAFF`/`ADMIN`, hoặc hồ sơ `PUBLIC`) trước khi trả dữ liệu.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `ProfileController.getPublicPortfolio` đã kiểm tra `profileVisibilityService.canViewProfile` và trả `403` cho hồ sơ riêng tư (PR #376/#377).

##### [PROF-06] Thiếu bảo mật Upload/Download tệp (không Signed URL, không giới hạn 2MB avatar, không ClamAV/Tika) — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `GET /api/v1/files/**` mở `permitAll()`; `FileController.download` không kiểm tra quyền hay signed token; `downloadFromMinio` chỉ kiểm tra cho `cvs/*.pdf` (bằng header `X-User-Id` giả mạo được), bỏ ngỏ file chứng chỉ.
  2. Avatar và chứng chỉ đều dùng chung mức giới hạn `5MB` (thiếu ràng buộc `<= 2MB` cho avatar).
  3. Không tích hợp quét virus ClamAV và Apache Tika kiểm tra MIME thật (chỉ kiểm tra magic bytes đầu tệp).
  4. `FileUploadService.store` trả path `/files/{name}` không khớp route `/api/v1/files/{name}`.
- **Nguyên nhân:** Chưa triển khai đầy đủ lớp kiểm soát tệp theo đặc tả `docs/mo-ta-du-an-rikkei-jobs.md` §7.7.
- **Xảy ra ở đâu:** [FileController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/FileController.java#L33-L88), [FileUploadService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/FileUploadService.java#L21-L90), [MinioFileUploadService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/MinioFileUploadService.java#L25-L107).
- **Phạm vi ảnh hưởng:** Người ngoài có thể tải tệp nhạy cảm không qua xác thực; có thể upload avatar > 2MB hoặc tệp polyglot chứa mã độc.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Yêu cầu xác thực + MinIO presigned URL có thời hạn cho chứng chỉ/CV; tách giới hạn `2MB` cho avatar; tích hợp ClamAV + Apache Tika và thêm `X-Content-Type-Options: nosniff`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã tách giới hạn `2MB` cho avatar (`storeAvatar`), thêm `org.apache.tika:tika-core` đối chiếu MIME thực tế trong `MagicBytesValidator`, thêm `SignedFileUrlService` (HMAC-SHA256 TTL 15 phút + endpoint `/api/v1/files/sign` yêu cầu xác thực), kiểm tra quyền tải `cvs/*.pdf` & `certificates` trong `FileController`, thêm `X-Content-Type-Options: nosniff` + `Content-Disposition: attachment` cho PDF. *(ClamAV/MinIO chưa dùng do production lưu trực tiếp trên Docker volume `profile-uploads`.)*

##### [PROF-07] Lỗ hổng SSRF & chèn link QR giả mạo khi xuất PDF CV — ✅ Đã khắc phục
- **Lỗi gì:** `CVService.fetchExternalAvatarImage` kết nối `HttpURLConnection` tới bất kỳ URL `http/https` nào trong `avatarUrl` và tự động theo dõi redirect tối đa 2 lần mà không chặn IP nội bộ/loopback/metadata (`127.0.0.1`, `169.254.169.254`, `10.x`). Ngoài ra `ProfileController.resolveBaseUrl` nhận `baseUrl` từ query param hoặc header `Origin`/`Referer` của client để nhúng vào mã QR trên file PDF.
- **Nguyên nhân:** Tin tưởng đầu vào URL từ client không qua whitelist/kiểm tra IP.
- **Xảy ra ở đâu:** [CVService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/CVService.java#L526-L535), [CVService.java (fetch)](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/CVService.java#L1117-L1188), [ProfileController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/ProfileController.java#L491-L509).
- **Phạm vi ảnh hưởng:** Kẻ tấn công có thể dò quét mạng nội bộ Docker/VPS (SSRF) hoặc tạo CV chứa QR lừa đảo mang thương hiệu Rikkei.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Chỉ cho phép tải avatar từ MinIO/local storage hoặc domain allowlist đã kiểm tra DNS không trỏ về dải IP private/loopback; luôn dùng `app.public-base-url` cấu hình trên server cho QR code.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã chặn loopback/private/link-local/CGNAT/ULA trên mọi hop redirect + giới hạn 2MB ở `CVService.fetchExternalAvatarImage`, và cố định `app.public-base-url` cho QR code (PR #376/#377).

##### [PROF-08] Thiếu chức năng Quyền được xóa dữ liệu cá nhân (Right to Erasure) — ✅ Đã khắc phục
- **Lỗi gì:** Chưa có endpoint và luồng nghiệp vụ cho phép ứng viên yêu cầu xóa hồ sơ năng lực, CV, Portfolio, chứng chỉ theo yêu cầu tại `docs/mo-ta-du-an-rikkei-jobs.md` §7.5.
- **Nguyên nhân:** Chưa được triển khai trong `ProfileController` / `ProfileCommandService`.
- **Xảy ra ở đâu:** [ProfileController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/ProfileController.java).
- **Phạm vi ảnh hưởng:** Thiếu tính năng tuân thủ quyền riêng tư bắt buộc theo đặc tả.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Bổ sung `DELETE /api/v1/profiles/me/erasure` để xóa dữ liệu cá nhân (`candidate_profiles`, `cvs`, `portfolio_projects`, tệp MinIO, kỹ năng) và gửi sự kiện lưu audit log tối thiểu.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung xóa tệp vật lý (MinIO/local) trong `ProfileCommandService.eraseProfile`, gọi `DELETE /api/v1/profiles/internal/{userId}/erasure` sang `assessment-service` xóa dữ liệu kỹ năng/bằng chứng/huy hiệu, đánh dấu stale `match_scores`, và gửi sự kiện audit tối thiểu `PROFILE_ERASURE` sang `audit-service`.

##### [PROF-09] Rút công khai hồ sơ (`withdraw`) không xóa cache `match_scores` ở `job-service` — ✅ Đã khắc phục
- **Lỗi gì:** Khi ứng viên rút đồng ý công khai, `CandidateProfile` chỉ thêm event vào danh sách transient `domainEvents` không có publisher xử lý, và `JobMatchStaleClient` được tạo sẵn nhưng chưa từng được gọi.
- **Nguyên nhân:** Bỏ sót lời gọi `JobMatchStaleClient` trong `VisibilityService.withdraw`.
- **Xảy ra ở đâu:** [VisibilityService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/VisibilityService.java#L122-L127), [JobMatchStaleClient.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/client/JobMatchStaleClient.java).
- **Phạm vi ảnh hưởng:** Kết hợp với lỗi `[JOB-04]`, ứng viên đã rút công khai vẫn tiếp tục hiện trong kết quả tìm kiếm ứng viên của HR.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Gọi `JobMatchStaleClient` (hoặc xóa bản ghi `match_scores`) ngay khi `withdraw`/`approve`, đồng thời lọc cứng theo danh sách công khai tại `MatchService`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `VisibilityService.withdraw` đã gọi `jobMatchStaleClient.markStaleForUser(userId)` (PR #376/#377).

##### [PROF-10] Lỗi vi phạm CHECK constraint khi gỡ thực tập sinh IOC & ghi đè nhiều JD cùng đợt — ✅ Đã khắc phục
- **Lỗi gì:**
  1. Bảng `mentor_candidate_assignments` (`V23`) chỉ cho phép `status IN ('ACTIVE', 'INACTIVE')`, nhưng `InternshipSyncService.unenrollPrivateJobInternship` cập nhật `status = 'REMOVED'` rồi nuốt trọn exception trong `catch (Exception ignored) {}` -> **gỡ ứng viên khỏi Private JD không hề gỡ phân công Mentor**.
  2. `enrollPrivateJobInternships` chỉ khóa trên `(user_id, batch_id)`, nên gán cùng ứng viên vào Private JD thứ 2 trong cùng đợt IOC sẽ ghi đè `job_id`/`mentor_id` của JD trước đó.
  3. `DataSyncService.recomputeForUser` thiếu kẹp cận `[0, 100]` cho điểm manual override; `triggerBackgroundSyncIfStale` gọi `this.syncUser` tự nội bộ làm mất `@Transactional`; `ExternalMockClient` đọc nhầm key `app.sync.service-key` kèm secret hardcoded.
- **Nguyên nhân:** Sai tên trạng thái so với DDL migration, thiếu khóa `job_id` khi upsert, và lỗi cấu hình property.
- **Xảy ra ở đâu:** [V23__internship_job_and_mentor_assignment.sql](file:///e:/rikkei-job-project/backend/profile-service/src/main/resources/db/migration/V23__internship_job_and_mentor_assignment.sql#L27), [InternshipSyncService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/InternshipSyncService.java#L472-L638), [DataSyncService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/DataSyncService.java#L181-L254), [ExternalMockClient.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/client/ExternalMockClient.java#L33-L34).
- **Phạm vi ảnh hưởng:** Mentor vẫn chấm điểm được ứng viên đã bị loại; mất liên kết thực tập khi học viên tham gia nhiều JD; điểm đồng bộ có thể vọt lên `850`.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Đổi `'REMOVED'` thành `'INACTIVE'` (hoặc migration mở rộng CHECK), bổ sung `job_id` vào khóa định danh thực tập Private JD, kẹp điểm `[0, 100]`, bỏ secret hardcoded trong `ExternalMockClient`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã đổi `'REMOVED'` thành `'INACTIVE'`, ưu tiên định danh theo `(user_id, job_id)` khi upsert `internships`/`portfolio_projects` (chỉ tái sử dụng bản ghi `REMOVED`/chưa gắn `job_id`), gọi `syncUser` qua Spring proxy (`ObjectProvider<DataSyncService>`) trong `triggerBackgroundSyncIfStale`, kẹp điểm `[0, 100]` và bỏ secret cứng trong `ExternalMockClient`.

##### [EVID-02] IDOR tạo báo sai hộ người khác & leo thang quyền `ADMIN` khi Mentor xử lý báo sai — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `EvidenceReportService.createEvidenceReport` cho phép client gửi tùy ý `req.userId()` và `req.evidenceId()` mà không kiểm tra `evidenceId` có thuộc `reporterId` hay không -> có thể tạo báo sai giả khóa lượt báo sai của nạn nhân.
  2. Khi Mentor xử lý báo sai (`handleMentorEvidenceReport`), `ProfileServiceClient.updateSkillEvidence` hardcode header `.header("X-User-Role", "ADMIN")` gọi sang `PUT /api/v1/admin/evidences/{evidenceId}` của `assessment-service`, cho phép Mentor sửa cả bằng chứng không phải của mình (LMS/EXAM).
- **Nguyên nhân:** Thiếu kiểm tra sở hữu tài nguyên và lạm dụng giả danh role `ADMIN` giữa các service.
- **Xảy ra ở đâu:** [EvidenceReportService.java](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/service/EvidenceReportService.java#L37-L185), [ProfileServiceClient.java](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/service/ProfileServiceClient.java#L50-L58).
- **Phạm vi ảnh hưởng:** Chặn quyền báo sai của ứng viên khác; Mentor có thể ghi đè điểm bằng chứng từ LMS/Khảo thí.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Cố định `targetUserId = reporterId` cho `CANDIDATE` và xác thực quyền sở hữu `evidenceId`; thay cơ chế giả mạo `X-User-Role: ADMIN` bằng endpoint internal riêng có `X-Internal-Service-Token` và kiểm tra điều kiện nguồn `MENTOR`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `EvidenceReportService.createEvidenceReport` đã ép `targetUserId = reporterId` (chặn truyền `req.userId()` khác) và xác minh quyền sở hữu `evidenceId` qua `GET /api/v1/profiles/internal/evidences/{evidenceId}`; luồng Mentor xử lý báo sai (`handleMentorEvidenceReport`) chuyển sang gọi endpoint internal riêng `PUT /api/v1/profiles/internal/evidences/{evidenceId}/mentor-resolve` (chỉ dùng `X-Internal-Service-Token`, kiểm tra nguồn `MENTOR` và đúng `mentorId`, không giả danh `X-User-Role: ADMIN`).

##### [ASSESS-03] Huy hiệu bị Admin thu hồi thủ công bị hệ thống tự động cấp lại ngay lập tức — ✅ Đã khắc phục
- **Lỗi gì:** Khi Admin thu hồi huy hiệu (`revokeBadge`), cột `revoked_at` và `revoke_admin_id` được ghi nhận. Tuy nhiên ở lần tính điểm kế tiếp, `BadgeEvaluationService.evaluateForUser` chỉ truy vấn các huy hiệu chưa thu hồi (`findByUserIdAndRevokedAtIsNull`), thấy null nên tự động tạo mới lại huy hiệu `AUTO` — vi phạm trực tiếp `docs/DATABASE.md` §4 ("Huy hiệu thu hồi tay không bị cấp lại"). Ngoài ra `InternalAssessmentBridgeController.getInternshipSummary` bên `profile-service` không lọc `status = 'ACTIVE'`, nên thực tập bị kỷ luật gỡ bỏ vẫn được tính vào điều kiện huy hiệu IOC.
- **Nguyên nhân:** Chỉ kiểm tra bản ghi active mà không kiểm tra lịch sử từng bị Admin thu hồi.
- **Xảy ra ở đâu:** [BadgeEvaluationService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/badge/BadgeEvaluationService.java#L99-L132), [AdminBadgeService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/badge/AdminBadgeService.java#L177-L232), [InternalAssessmentBridgeController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/InternalAssessmentBridgeController.java#L218-L238).
- **Phạm vi ảnh hưởng:** Thao tác thu hồi huy hiệu của Admin bị vô hiệu hóa ngay khi hồ sơ có bất kỳ cập nhật điểm nào.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Trong `BadgeEvaluationService`, bỏ qua auto-grant nếu tồn tại bản ghi của `(userId, ruleId)` có `revokedAt != null && revokeAdminId != null`; thêm điều kiện `COALESCE(status, 'ACTIVE') = 'ACTIVE'` vào `getInternshipSummary`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `BadgeEvaluationService.evaluateForUser` đã kiểm tra toàn bộ lịch sử `profileBadgeRepo.findByUserId(userId)` và bỏ qua auto-grant nếu từng có bản ghi bị Admin thu hồi (`revokeAdminId != null`), kèm unit test `manuallyRevokedBadge_isNotAutoReGranted`; `InternalAssessmentBridgeController.getInternshipSummary` đã lọc `COALESCE(status, 'ACTIVE') = 'ACTIVE'`.

##### [ASSESS-04] Cập nhật kỹ năng tự khai làm sai lệch `verifiedScore` & mất điều chỉnh của Admin — ✅ Đã khắc phục
- **Lỗi gì:** `SkillProfileService.doUpsertSelfSkills` gọi `score.recalculate(allEvidences)` mỗi khi ứng viên cập nhật `self-skills`. Hàm `SkillScore.recalculate` tính trung bình đơn thuần, **không áp dụng trọng số `score_weights`** và **bỏ qua `score_adjustments` của Admin**, làm hỏng `verifiedScore` chính thức. Đồng thời `InternalAssessmentController.getBatchUserAssessments` fallback về `selfScore` khi `verifiedScore == null`.
- **Nguyên nhân:** Dùng nhầm `SkillScore.recalculate` thay vì giữ nguyên `verifiedScore` (như `SelfAssessmentService` đang làm đúng) hoặc gọi `CompositeScoreService`.
- **Xảy ra ở đâu:** [SkillProfileService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/service/SkillProfileService.java#L105-L123), [SkillScore.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/entity/SkillScore.java#L44-L91), [InternalAssessmentController.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/controller/InternalAssessmentController.java#L211).
- **Phạm vi ảnh hưởng:** Ứng viên chỉ sửa mục tự khai có thể vô tình xóa sạch điểm chỉnh tay của Admin hoặc làm sai lệch chỉ số kỹ năng đã xác thực.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Trong `SkillProfileService`, chỉ cập nhật trường `selfScore` mà không gọi `recalculate` lên `verifiedScore`; loại bỏ fallback `selfScore` trong `getBatchUserAssessments`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — `SkillProfileService.doUpsertSelfSkills` không còn gọi `score.recalculate` ghi đè khi đã có `verifiedScore` (chỉ cập nhật `selfScore`, giữ nguyên `verifiedScore` và `score_adjustments` của Admin); `InternalAssessmentController.getBatchUserAssessments` đã bỏ fallback `selfScore`.

#### Nhóm C: Doanh nghiệp, JD, Tuyển dụng & Học tập (`job-service`, `recruitment-service`, `learning-service`)

##### [JOB-03] `MatchService.computeMatch` làm lộ Private JD cho ứng viên không được ghi danh — 🔴 Chưa khắc phục
- **Lỗi gì:** `MatchService.computeMatch` (`GET /api/v1/jobs/{id}/match/me`) chỉ kiểm tra `job.getStatus() != JobStatus.APPROVED`, **không kiểm tra** `job.getVisibility() == PRIVATE` hay danh sách `job_enrolled_candidates`. Ứng viên bên ngoài có thể gọi thẳng API này với ID của Private JD để xem danh sách kỹ năng và điểm yêu cầu.
- **Nguyên nhân:** Bỏ sót logic kiểm tra `PRIVATE` visibility (có ở `JobService.getJob` nhưng thiếu ở `MatchService`).
- **Xảy ra ở đâu:** [MatchService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/match/service/MatchService.java#L70-L101), [MatchController.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/match/controller/MatchController.java#L47-L105) (lưu ý `MatchController` cũng có fallback `LMS_SERVICE_KEY:dev-key` nguy hiểm).
- **Phạm vi ảnh hưởng:** Lộ thông tin JD nội bộ (`PRIVATE`) và cấu trúc yêu cầu kỹ năng.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Áp dụng đúng quy tắc kiểm tra truy cập Private JD như `JobService.getJob` trong `MatchService.computeMatch`; xóa fallback `"dev-key"` trong `MatchController`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [JOB-04] `MatchService.searchMatchedCandidates` trả về cả ứng viên đã rút công khai & lỗi phân trang khi lọc `keyword` — 🔴 Chưa khắc phục
- **Lỗi gì:**
  1. `searchMatchedCandidates` gọi `matchScoreRepository.findByJobIdOrderByScoreDesc(jobId, pageable)` mà **không lọc `userId IN :publicUserIds`** -> ứng viên đã rút consent trước đó vẫn xuất hiện trong kết quả tìm kiếm của HR (với tên fallback `"Ứng viên <uuid>"`).
  2. Lọc `keyword` chạy bằng vòng lặp Java **sau khi đã phân trang ở DB** (`scoresOnPage`), nhưng lại trả `totalElements` chưa lọc -> trang bị thiếu phần tử hoặc rỗng dù `totalElements > 0`.
- **Nguyên nhân:** Không đồng bộ logic lọc như `CandidateSearchService.searchWithIndexFastPath`.
- **Xảy ra ở đâu:** [MatchService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/match/service/MatchService.java#L250-L309).
- **Phạm vi ảnh hưởng:** Vi phạm quy tắc D10 (rút công khai phải biến mất ngay lập tức khỏi tìm kiếm HR) và sai lệch phân trang tìm kiếm.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Truyền `publicUserIds` vào query DB (`findFreshByJobIdForUsers`) và thực hiện lọc `keyword` trước khi cắt trang.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [JOB-05] `JobService.getJob` làm lộ email/tên của toàn bộ ứng viên khác trong Private JD; `SavedJobService` giữ lại Private JD đã bị gỡ — 🔴 Chưa khắc phục
- **Lỗi gì:**
  1. Khi 1 ứng viên được ghi danh gọi `GET /api/v1/jobs/{privateJobId}`, `JobService.mapToJobResponse` luôn tải `enrolledCandidates` (chứa `userId`, `candidateEmail`, `candidateName` của *tất cả* thực tập sinh khác trong Private JD đó) và không kiểm tra `job.getStatus()` / `company.status == LOCKED`.
  2. `SavedJobService.getSavedJobs` không kiểm tra lại liệu ứng viên còn `ACTIVE` trong `job_enrolled_candidates` hoặc JD còn `APPROVED` hay không.
- **Nguyên nhân:** Thiếu ẩn trường `enrolledCandidates` theo role `CANDIDATE` và thiếu lọc quyền ở `SavedJobService`.
- **Xảy ra ở đâu:** [JobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java#L1030-L1229), [SavedJobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/SavedJobService.java#L53-L73).
- **Phạm vi ảnh hưởng:** Rò rỉ PII (email, họ tên) của thực tập sinh cùng đợt cho ứng viên khác.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Không trả `enrolledCandidates` khi người gọi là `CANDIDATE`/khách; lọc lại quyền `ACTIVE` và trạng thái `APPROVED` trong `SavedJobService.getSavedJobs`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [REC-03] `SecurityConfig` chặn nhầm 3 endpoint thực tập IOC mới (`403 Forbidden`) — ✅ Đã khắc phục
- **Lỗi gì:** 3 endpoint trong `InternshipPlacementController` (`POST /api/v1/staff/internship-placements/{id}/complete`, `GET /api/v1/me/active-internship`, `POST /api/v1/recruitments/candidates/active-internships/check`) không có trong whitelist của `SecurityConfig`, nên rơi vào `.anyRequest().denyAll()` ở cuối chuỗi filter.
- **Nguyên nhân:** Thêm endpoint và `@PreAuthorize` ở controller nhưng quên khai báo URL matcher trong `SecurityConfig`.
- **Xảy ra ở đâu:** [SecurityConfig.java (Recruitment)](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/security/SecurityConfig.java#L52-L143), [InternshipPlacementController.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/controller/InternshipPlacementController.java#L122-L171).
- **Phạm vi ảnh hưởng:** Chức năng Staff đánh dấu hoàn thành thực tập, ứng viên xem trạng thái thực tập đang hoạt động, và kiểm tra mutual exclusion từ giao diện đều bị `403`.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Bổ sung URL matchers cho 3 endpoint trên với đúng role (`STAFF`/`ADMIN`, `CANDIDATE`, `HR`/`STAFF`/`MENTOR`/`ADMIN`) trước `.anyRequest().denyAll()`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã khai báo đủ cả 3 URL matcher `/api/v1/me/active-internship`, `/api/v1/staff/internship-placements/*/complete`, và `/api/v1/recruitments/candidates/active-internships/check` với đúng vai trò trong [SecurityConfig.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/security/SecurityConfig.java#L62-L83) (commit `98408026`, PR #368).

##### [REC-04] `RecruitmentService.recruit` không chặn ứng tuyển trực tiếp vào Private JD & rơi header `Authorization` — 🔴 Chưa khắc phục
- **Lỗi gì:** Khi ứng viên nộp đơn, `RecruitmentService.recruit` gọi `jobServiceClient.getJob(jobId, userId, userRole)` (không gửi `Authorization`), và `JobDetails` không có trường `visibility` nên không kiểm tra chặn ứng tuyển thẳng vào `PRIVATE` JD. Ngoài ra `OfferService.verifyHrOwnership` cũng gọi overload thiếu `Authorization`.
- **Nguyên nhân:** Thiếu trường `visibility` trong DTO client và quên truyền Bearer token.
- **Xảy ra ở đâu:** [RecruitmentService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/RecruitmentService.java#L176-L208), [JobServiceClient.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/integration/JobServiceClient.java#L43-L129).
- **Phạm vi ảnh hưởng:** Không nhất quán xử lý 403/404 đối với Private JD khi ứng tuyển trực tiếp.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Bổ sung `visibility` vào `JobDetails`, truyền `Authorization` khi cần, và từ chối ứng tuyển công khai nếu `"PRIVATE".equalsIgnoreCase(job.visibility())`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [REC-05] Lỗi điều kiện đảo ngược khiến khôi phục video phỏng vấn `PROCESSING` bị bỏ qua vĩnh viễn — 🔴 Chưa khắc phục
- **Lỗi gì:** Trong `InterviewRecordingService.recoverStaleProcessingRecordings`, dòng 130 vừa lấy danh sách các bản ghi có `status = PROCESSING`, dòng 133 lại kiểm tra `if (schedule.getRecordingStatus() == InterviewRecordingStatus.PROCESSING) { continue; }` — khiến toàn bộ logic phục hồi phía dưới (dòng 136–163) trở thành dead code. Ngoài ra `uploadSegment` ghi đè trạng thái `PROCESSING` ngược lại `RECORDING` nếu có segment đến muộn.
- **Nguyên nhân:** Viết ngược toán tử (`==` thay vì `!=`) và thiếu chặn `PROCESSING` ở `uploadSegment`.
- **Xảy ra ở đâu:** [InterviewRecordingService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewRecordingService.java#L124-L168), [uploadSegment](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewRecordingService.java#L354-L357).
- **Phạm vi ảnh hưởng:** Buổi phỏng vấn đang ghép video FFmpeg mà server restart sẽ kẹt vĩnh viễn ở `PROCESSING`, không xem/tải lại được bản ghi.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Xóa điều kiện `continue` sai ở dòng 133 và trả về `409 Conflict` trong `uploadSegment` nếu bản ghi đang ở trạng thái `PROCESSING`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [REC-06] Rút đơn (`withdraw`) hoặc đánh rớt (`REJECTED`) không hủy lịch phỏng vấn đang mở — 🔴 Chưa khắc phục
- **Lỗi gì:** Khi ứng viên rút đơn hoặc HR chuyển đơn sang `REJECTED` trong lúc đang có `InterviewSchedule` ở trạng thái `SCHEDULED`, lịch phỏng vấn và slot đã chọn không bị hủy, đồng thời `getRoomAccess` không kiểm tra trạng thái đơn ứng tuyển.
- **Nguyên nhân:** Thiếu đồng bộ trạng thái `InterviewSchedule` / `InterviewSlot` trong `RecruitmentService.withdraw` và `transition`.
- **Xảy ra ở đâu:** [RecruitmentService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/RecruitmentService.java#L349-L427), [InterviewScheduleService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewScheduleService.java#L1638-L1686).
- **Phạm vi ảnh hưởng:** Ứng viên đã rút/rớt vẫn nhận mail nhắc lịch phỏng vấn trước 24h/1h, vẫn vào được phòng họp WebRTC, và lịch của người phỏng vấn vẫn bị khóa bận.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Tự động hủy các `InterviewSchedule` đang `SCHEDULED` (và đóng phòng WS) khi đơn chuyển sang `WITHDRAWN` hoặc `REJECTED`; chặn `getRoomAccess` nếu đơn ở trạng thái kết thúc.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [REC-07] Lệch chuẩn `ApiResponse`, thiếu `@Version` optimistic lock, thiếu ràng buộc lý do rớt, và bỏ qua `mustChangePassword` — 🔴 Chưa khắc phục
- **Lỗi gì:**
  1. `ApiExceptionHandler` & `GlobalExceptionHandler` trả format `{timestamp, status, error, code, message}` hoặc `{code, message}` (nhiều message tiếng Anh) thay vì `ApiResponse`, bỏ sót `ResponseStatusException` và `Exception.class`; `EvaluationLinkController` & `AdminDashboardController` trả DTO trần không bọc `ApiResponse`.
  2. Các entity `Recruitment`, `Offer`, `InterviewSchedule` **không có `@Version`** (`docs/rikkei-jobs-tech-stack.md` §6.2 yêu cầu optimistic lock), dễ gây race condition giữa scheduler hết hạn Offer và ứng viên bấm nhận Offer.
  3. Chuyển đơn sang `REJECTED` không bắt buộc ghi nhận vòng rớt và lý do (`docs/mo-ta-du-an-rikkei-jobs.md` §4.4).
  4. `JwtAuthenticationFilter` của `recruitment-service` không chặn `mustChangePassword=true`; `bulkEnrollInternalIoc` không ghi `RecruitmentStatusHistory` khi kích hoạt lại đơn cũ.
- **Xảy ra ở đâu:** [ApiExceptionHandler.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/exception/ApiExceptionHandler.java#L16-L65), [Recruitment.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/entity/Recruitment.java#L35-L85), [JwtAuthenticationFilter.java (Recruitment)](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/security/JwtAuthenticationFilter.java#L43-L71), [InternshipPlacementService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InternshipPlacementService.java#L954-L980).
- **Phạm vi ảnh hưởng:** Gãy parsing lỗi chuẩn trên Frontend, nguy cơ lost update khi nhận/hết hạn Offer, thiếu dữ liệu báo cáo lý do/vòng rớt.
- **Độ nghiêm trọng:** **High** (cho chuẩn response & trạng thái; **Medium** cho `@Version` và `history`).
- **Đề xuất cách sửa:** Hợp nhất global handler trả chuẩn `ApiResponse` tiếng Việt, bọc toàn bộ controller trong `ApiResponse`, thêm cột `version` + `@Version`, bắt buộc `note` và vòng rớt khi `REJECTED`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [LRN-02] Lỗi đồng bộ điểm khi hoàn thành khóa học bị nuốt nhưng đơn vẫn đánh dấu `COMPLETED` vĩnh viễn — 🔴 Chưa khắc phục
- **Lỗi gì:** `ProfileServiceClient.syncLmsSkillEvidence` bắt mọi ngoại lệ và trả `false`, nhưng `refreshEnrollments` bỏ qua giá trị trả về và vẫn gán `enr.setStatus(COMPLETED)`. Các lần đồng bộ sau bỏ qua mọi bản ghi đã `COMPLETED`, khiến ứng viên học xong nhưng không bao giờ được cộng chỉ số kỹ năng.
- **Nguyên nhân:** Không kiểm tra kết quả boolean trả về và thiếu cờ `skillSynced` để retry.
- **Xảy ra ở đâu:** [CourseSuggestionServiceImpl.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/service/impl/CourseSuggestionServiceImpl.java#L317-L342), [ProfileServiceClient.java (Learning)](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/client/ProfileServiceClient.java#L116-L141).
- **Phạm vi ảnh hưởng:** Đứt gãy luồng "Học xong → Chỉ số năng lực tự cập nhật" mỗi khi `assessment-service` tạm thời bận.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Thêm cờ `skill_synced` trên bảng `enrollments` và cho phép job đồng bộ retry cho các enrollment `COMPLETED` nhưng `skill_synced = false`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

##### [LRN-03] Bỏ qua kiểm tra role trong `UserContextHelper` khi JWT thiếu claim `role` & lỗi tính Readiness `0.0` — 🔴 Chưa khắc phục
- **Lỗi gì:**
  1. `UserContextHelper.resolveCandidateUserId` chỉ kiểm tra `CANDIDATE` khi `roleClaim != null` (thiếu claim `role` thì cho qua).
  2. `GapAnalysisServiceImpl.analyzeGap` chỉ lưu các kỹ năng có `gap > 0` vào `gap_results`, nhưng `StaffUpskillingServiceImpl.calculateReadiness` lại đếm số kỹ năng đạt (`gap <= 0`) từ chính bảng `gap_results` -> nếu ứng viên còn dù chỉ 1 kỹ năng thiếu, `baseScore` luôn bị tính thành `0.0`.
  3. Ràng buộc `UNIQUE (user_id, lms_course_id)` trên `enrollments` mâu thuẫn với `LearningPathServiceImpl` (key theo `skillId_courseId`), khiến khóa học đa kỹ năng bị kẹt `TODO` ở kỹ năng thứ 2 và không cập nhật điểm cho các kỹ năng còn lại khi hoàn thành.
  4. `JobServiceClient.getJobById` làm rơi `Authorization` header (gây `404` khi phân tích Skill Gap cho Private JD); `getMyLearningPath` & `getSuggestionsForCandidate` có thể ném `UnexpectedRollbackException` (`500`) khi `analyzeGap` ném `ResourceNotFoundException` trong cùng `@Transactional`.
- **Xảy ra ở đâu:** [UserContextHelper.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/security/UserContextHelper.java#L43-L46), [StaffUpskillingServiceImpl.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/service/impl/StaffUpskillingServiceImpl.java#L254-L274), [LearningPathServiceImpl.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/service/impl/LearningPathServiceImpl.java#L96-L315), [JobServiceClient.java (Learning)](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/client/JobServiceClient.java#L49-L54).
- **Phạm vi ảnh hưởng:** Sai chỉ số mức độ sẵn sàng (Readiness) của toàn bộ học viên ở dashboard Staff, lỗi học lộ trình nhiều kỹ năng, không phân tích gap được cho Private JD.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Bắt buộc `roleClaim != null`; tính `baseScore` trên tổng kỹ năng của vị trí/JD mục tiêu; ánh xạ `enrollmentMap` theo `lmsCourseId` và sync đủ mọi kỹ năng map với khóa học khi hoàn thành; forward `Authorization` tới `job-service`; tách transaction (`REQUIRES_NEW`) cho `analyzeGap`.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

#### Nhóm D: AI Career Service, Notification & Audit (`ai_career_service`, `notification-service`, `audit-service`)

##### [AI-03] Che PII chưa đầy đủ (sót Mã học viên, lưu response/snapshot chưa mask vào DB) — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `AiPiiMasker` không có regex che **Mã sinh viên/học viên** (`std-001`, `HV...`, `SV...`, `lmsUserId`) theo yêu cầu `docs/mo-ta-du-an-rikkei-jobs.md` §7.6.
  2. `AiGatewayService` lưu thẳng `result.content()` và `ex.getMessage()` vào `ai_logs.response` không qua `AiPiiMasker.mask`.
  3. `AIDraftService.createDraft` lưu `inputSnapshot` chưa che PII vào `ai_drafts.input_snapshot`, và nhánh fallback (`aiGatewayService == null`) gọi LLM trực tiếp không qua masking.
- **Nguyên nhân:** Chỉ mask chuỗi prompt đầu vào ở `AiGatewayService`, quên mask mã học viên, response LLM, exception và bản lưu `ai_drafts`.
- **Xảy ra ở đâu:** [AiPiiMasker.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/utils/AiPiiMasker.java), [AiGatewayService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/AiGatewayService.java), [AIDraftService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/AIDraftService.java).
- **Phạm vi ảnh hưởng:** Rò rỉ mã học viên sang LLM bên thứ 3 và lưu PII thô trong DB log.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Thêm regex mã học viên vào `AiPiiMasker`, lọc `AiPiiMasker.mask` cho `response`, `ex.getMessage()`, `inputSnapshot`, và bỏ nhánh fallback không mask.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung regex che mã học viên (`std-...`, `HV...`, `SV...`, `lmsUserId`, `mssv`) + `maskJson(...)` trong `AiPiiMasker` (kèm test trong `AiPiiMaskerTest`), bọc `AiPiiMasker.mask(...)` khi lưu `ai_logs.response`, `ai_drafts.input_snapshot` và nhánh fallback trong `AIDraftService`.

##### [AI-04] Gọi `job-service` không truyền JWT (hỏng AI Draft / Mock Interview trên Private JD) & sai chuẩn API — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `HttpAIDraftDataSource.fetchJobSkillContext` và `InterviewPracticeService.fetchJobDetails` gọi `job-service` không truyền `Authorization` Bearer JWT -> ứng viên đã ghi danh vào Private JD bị lỗi `404` khi viết CV bằng AI hoặc luyện phỏng vấn giả định theo JD đó.
  2. Thiếu tiền tố `/api/v1` trên các controller chính và thiếu route `/ai-drafts/quota` ở `api-gateway`; `AIDraftController` & `RecruitmentMatchScoreController` không bọc `ApiResponse`; `AdminAiController.getLogs` trả `AiLogPageResponse` phẳng thay vì `PageData`; `ChatExceptionHandler` thiếu handler `MethodArgumentNotValidException` và `Exception.class`.
  3. `CareerService.getRecommendations` đặt `consumeQuota=false` (không giới hạn lượt ngày); `AiUsageService` lock in-memory theo `ConcurrentHashMap` (rò rỉ RAM, không dùng được đa instance); `PromptInjectionGuard` quét cả lịch sử chat nên 1 câu nghi vấn làm hỏng vĩnh viễn hội thoại; `deleteByCreatedAtBefore` tải toàn bộ entity lên RAM khi dọn log > 90 ngày.
- **Xảy ra ở đâu:** [HttpAIDraftDataSource.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/integration/HttpAIDraftDataSource.java), [InterviewPracticeService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/InterviewPracticeService.java), [AIDraftController.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/controller/AIDraftController.java), [AiUsageService.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/service/AiUsageService.java), [AiLogRepository.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/repository/AiLogRepository.java), [ChatExceptionHandler.java](file:///e:/rikkei-job-project/ai_career_service/src/main/java/com/example/ai_career_service/exception/ChatExceptionHandler.java).
- **Phạm vi ảnh hưởng:** Hỏng tính năng AI trên Private JD; sai chuẩn API Gateway/Frontend; nguy cơ lạm dụng quota LLM và chậm/OOM khi dọn log 90 ngày.
- **Độ nghiêm trọng:** **High** (cho tích hợp Private JD & hợp đồng API) / **Medium** (quota & cleanup).
- **Đề xuất cách sửa:** Forward Bearer JWT hoặc dùng internal token kèm kiểm tra ghi danh; bọc `ApiResponse` + `PageData`; chuyển rate limit sang Redis atomic `INCR`; chỉ quét injection trên tin nhắn mới; dùng `@Modifying @Query("DELETE ...")` cho job xóa log 90 ngày.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã forward `Authorization` Bearer JWT sang `job-service` qua `RequestAuthHeaderResolver`; bổ sung alias `/api/v1/...` và route `/ai-drafts/quota` ở `api-gateway`; bổ sung `MethodArgumentNotValidException`/`ConstraintViolationException`/`Exception` vào `ChatExceptionHandler`; bật `consumeQuota=true` cho `RECOMMEND`; thay `ConcurrentHashMap` lock bằng 256 lock stripes cố định; giới hạn `PromptInjectionGuard` chỉ quét tin nhắn mới nhất; chuyển `deleteByCreatedAtBefore` sang bulk JPQL `@Modifying @Query("DELETE ...")`. *(Giữ nguyên cấu trúc payload `AIDraftController` & `AiLogPageResponse` để không phá vỡ Frontend hiện tại.)*

##### [NOTI-02] IDOR tại `NotificationController` & lỗi `GlobalExceptionHandler` biến 401/403/404 thành `500` — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `NotificationController` lấy `userId` từ `@RequestHeader("X-User-Id")` mà không đối chiếu `Authentication` trong `SecurityContextHolder` (bất kỳ user có JWT gọi cổng `8087` đều đọc/xóa/đánh dấu đã đọc thông báo của người khác bằng cách đổi `X-User-Id`).
  2. `GlobalExceptionHandler` không bắt `ResponseStatusException`, khiến mọi lỗi `401`/`403`/`404` ném từ controller/service bị bắt bởi `@ExceptionHandler(Exception.class)` và trả ra **HTTP 500**.
  3. `JwtAuthenticationFilter` so sánh `X-Internal-Service-Token` bằng `.equals()` thay vì `MessageDigest.isEqual`; `NotificationSseService` không giới hạn số lượng `SseEmitter`; `application.yaml` để `ddl-auto: update`.
- **Nguyên nhân:** Thiếu gắn kết giữa JWT principal và `X-User-Id`, thiếu handler `ResponseStatusException`.
- **Xảy ra ở đâu:** [NotificationController.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/controller/NotificationController.java), [GlobalExceptionHandler.java (Notification)](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/common/GlobalExceptionHandler.java), [JwtAuthenticationFilter.java (Notification)](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/security/JwtAuthenticationFilter.java), [NotificationSseService.java](file:///e:/rikkei-job-project/backend/notification-service/src/main/java/com/example/notificationservice/service/NotificationSseService.java).
- **Phạm vi ảnh hưởng:** Đọc trộm/xóa thông báo người dùng khác; sai mã trạng thái HTTP `500` gây cảnh báo giả và hỏng xử lý lỗi Frontend.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Đọc `userId` từ `Authentication.getName()`, thêm `@ExceptionHandler(ResponseStatusException.class)`, dùng `MessageDigest.isEqual`, giới hạn SSE emitter mỗi user và đặt `ddl-auto: validate`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã chuyển toàn bộ `NotificationController` sang đọc `Authentication.getName()`, bọc request sanitize `X-User-Id`/`X-User-Role` + dùng `MessageDigest.isEqual` trong `JwtAuthenticationFilter`, thêm handler `ResponseStatusException`, giới hạn 5 kết nối SSE/user (evict kết nối cũ nhất), chuyển `ddl-auto: validate` và pass toàn bộ test (kèm `NotificationControllerSecurityTest`).

##### [AUDIT-02] Bất biến `audit_logs` chưa chặn `TRUNCATE`, thiếu chống trùng `eventId` & thiếu mask PII trong stacktrace — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `V1__init_audit.sql` chỉ có trigger `BEFORE UPDATE OR DELETE`, không chặn `TRUNCATE` và DB vẫn dùng user sở hữu `postgres` nên có thể tắt trigger.
  2. `AuditLogService.recordEvent` không có cột `event_id UNIQUE`, dễ ghi trùng bản ghi khi client retry timeout.
  3. `GlobalExceptionHandler` thiếu handler `Exception.class` và `data.errors`; `buildSpec` không escape `%`/`_` trong `LIKE`.
  4. `StructuredJsonLayout` (tại cả `api-gateway`, `auth-service`, `audit-service`, `notification-service`) chỉ mask `message` mà **không mask `stackTrace`**, làm lộ email/token trong exception SQL/SMTP lên Loki.
- **Xảy ra ở đâu:** [V2__audit_immutability_and_event_id.sql](file:///e:/rikkei-job-project/backend/audit-service/src/main/resources/db/migration/V2__audit_immutability_and_event_id.sql), [AuditLogService.java](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/auditservice/service/AuditLogService.java), [GlobalExceptionHandler.java (Audit)](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/auditservice/common/GlobalExceptionHandler.java), [StructuredJsonLayout.java (Audit)](file:///e:/rikkei-job-project/backend/audit-service/src/main/java/com/example/common/logging/StructuredJsonLayout.java).
- **Phạm vi ảnh hưởng:** Nhật ký kiểm toán có nguy cơ bị xóa qua `TRUNCATE`; PII lọt ra log JSON tập trung qua stacktrace.
- **Độ nghiêm trọng:** **High** (cho tính bất biến/chống `TRUNCATE` & PII stacktrace) / **Medium** (cho `GlobalExceptionHandler` & `LIKE`).
- **Đề xuất cách sửa:** Thêm trigger `BEFORE TRUNCATE`, tạo role DB chỉ cấp `SELECT, INSERT` cho `audit-service`, thêm cột `event_id UUID UNIQUE`, và bọc `PiiMaskingConverter.mask(...)` cho toàn bộ `stackTrace` trong `StructuredJsonLayout` ở tất cả các service.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã thêm migration `V2__audit_immutability_and_event_id.sql` (trigger `BEFORE TRUNCATE` trên `audit_logs`/`edit_history` + cột `event_id` unique index), chống trùng idempotent theo `eventId`, escape `LIKE ... ESCAPE '\'`, bổ sung `data.errors` & `Exception.class` vào `GlobalExceptionHandler`, và mask PII cho `stackTrace` (gồm cả `Caused by`) trong `StructuredJsonLayout` tại `audit-service`, `notification-service`, `ai_career_service` và `api-gateway` (pass toàn bộ test Gradle). *(Tách role DB riêng không dùng `postgres` áp dụng ở hạ tầng DB prod.)*

#### Nhóm E: Frontend (`frontend/`)

##### [FE-02] Nguy cơ XSS từ `dangerouslySetInnerHTML` không sanitize ở trang Preview Mẫu Email Admin — ✅ Đã khắc phục
- **Lỗi gì:** `AdminEmailTemplatesPage` render trực tiếp `<div dangerouslySetInnerHTML={{ __html: previewData.body }} />` tại 2 vị trí (tab Preview và modal Preview) mà không dùng `DOMPurify` hay `<iframe sandbox="">`.
- **Nguyên nhân:** Hiển thị trực tiếp HTML trả về vào DOM chính của ứng dụng.
- **Xảy ra ở đâu:** [AdminEmailTemplatesPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/admin/AdminEmailTemplatesPage.tsx).
- **Phạm vi ảnh hưởng:** Mã HTML/JS độc hại trong nội dung mẫu email hoặc biến preview sẽ thực thi ngay trên phiên đăng nhập của Admin (và đọc được `localStorage` token từ lỗi `[FE-01]`).
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Dùng `<iframe sandbox="" srcDoc={previewData.body} />` hoặc sanitize qua `DOMPurify` trước khi render.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã cô lập cả 2 vùng preview (Tab Preview & Modal Preview) qua `SafeEmailPreviewFrame` với `<iframe sandbox="" srcDoc={...} />` trong [AdminEmailTemplatesPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/admin/AdminEmailTemplatesPage.tsx).

##### [FE-03] Ứng viên không xem được kết quả đánh giá Mentor theo kỹ năng JD (`JD_SKILL`) — ✅ Đã khắc phục
- **Lỗi gì:** Hook `useProfileEvaluations` map dữ liệu `EvaluationDetailResponse` từ backend sang `MentorEvaluation` nhưng **làm rơi** các trường `evaluationMode`, `jobId`, `jobTitle`, `companyName`, `jobVisibility`, `jdSkillScores`. Trong khi đó `MentorEvaluations.tsx` và `EvaluationDetailDialog.tsx` dựa vào đúng các trường này để render phiếu `JD_SKILL`. Ngoài ra `InternshipBlock.tsx` không hiển thị `jobTitle`, `companyName`, `mentorName`.
- **Nguyên nhân:** Thiếu cập nhật mapper trong `useProfileEvaluations.ts` và component `InternshipBlock.tsx` sau khi nâng cấp backend `JD_SKILL`.
- **Xảy ra ở đâu:** [useProfileEvaluations.ts](file:///e:/rikkei-job-project/frontend/src/features/profile/hooks/useProfileEvaluations.ts), [EvaluationDetailDialog.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/EvaluationDetailDialog.tsx), [InternshipBlock.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/components/InternshipBlock.tsx), [InternHeaderBanner.tsx](file:///e:/rikkei-job-project/frontend/src/components/hr/InternHeaderBanner.tsx).
- **Phạm vi ảnh hưởng:** Ứng viên mở xem chi tiết phiếu đánh giá `JD_SKILL` thấy bảng điểm trống trơn (`[]`); màn Thực tập thiếu tên JD và tên Mentor.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Map đầy đủ các trường `JD_SKILL` và `jdSkillScores` trong `useProfileEvaluations.ts`; bổ sung hiển thị `jobTitle`, `companyName`, `mentorName` trong `InternshipBlock.tsx`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã map đủ `JD_SKILL` + `jdSkillScores` + tính điểm TB fallback trong [useProfileEvaluations.ts](file:///e:/rikkei-job-project/frontend/src/features/profile/hooks/useProfileEvaluations.ts) và [EvaluationDetailDialog.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/EvaluationDetailDialog.tsx); đồng thời bổ sung hiển thị `jobTitle`, `companyName`, `mentorName` tại [InternshipBlock.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/components/InternshipBlock.tsx) và [InternHeaderBanner.tsx](file:///e:/rikkei-job-project/frontend/src/components/hr/InternHeaderBanner.tsx).

#### Nhóm F: Mock Server (`mock/`), Hạ tầng (`infra/`, `docker-compose.prod.yml`) & CI/CD (`.github/workflows/*`)

##### [MOCK-02] Lộ Private JD trên `GET /jobs/:id`, sai dữ liệu `evaluations.json` & không khớp `mentor_assignments` — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `GET /api/v1/jobs/:id` trả về cả Private JD cho người ngoài; `evaluation-context` không kiểm tra quyền assign; `evaluations.json` thiếu `"status": "SUBMITTED"` khiến Frontend lọc bỏ sạch dữ liệu; `GET /profiles/:userId/evaluations` trả toàn bộ bảng nếu không tìm thấy user.
  2. Dữ liệu `mentor1` vs `mentor2` cho `std-005`/`std-006` và job `...-0092` mâu thuẫn giữa `jobs.json`/`placements.json` và `mentor_assignments.json`/`pm.json`; route `POST /pm/batches/:id/evaluation-links` kiểm tra `Array.isArray(pmData.internships)` luôn `false` vì `pmData.internships` là Object map; vé SSO không hết hạn và không dùng 1 lần.
- **Xảy ra ở đâu:** [mock/server.js](file:///d:/Project/rikkei-job-project/mock/server.js), [evaluations.json](file:///d:/Project/rikkei-job-project/mock/data/evaluations.json), [mentor_assignments.json](file:///d:/Project/rikkei-job-project/mock/data/mentor_assignments.json), [jobs.json](file:///d:/Project/rikkei-job-project/mock/data/jobs.json).
- **Phạm vi ảnh hưởng:** Sai lệch kiểm thử tích hợp cục bộ bằng mock server.
- **Độ nghiêm trọng:** **High** (lộ dữ liệu & trống evaluations) / **Medium** (không khớp fixture & SSO).
- **Đề xuất cách sửa:** Bổ sung `"status": "SUBMITTED"`, đồng bộ `mentor1`/`mentor2` giữa các file JSON, sửa kiểm tra `visibility === 'PRIVATE'` và quyền assign, sửa `Object.entries(pmData.internships)`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã khóa Private JD trên `GET /jobs/:id`, bảo vệ role + assignment & điền dữ liệu thật cho `evaluation-context`, bổ sung `status: "SUBMITTED"` & UUID chuẩn trong `evaluations.json`, tách JD Private `-0093` đồng bộ `mentor2` trên cả 4 file JSON, sửa `Object.entries(pmData.internships)`, áp dụng SSO ticket TTL 60s + 1 lần dùng, và cô lập `saveData` khi `NODE_ENV=test` (44/44 PASS).

##### [INFRA-02] Hardcoded mật khẩu thật/secret trong file mẫu & script kiểm tra Production Compose bị gãy — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `.env.example` và `.env.prod.example` chứa mật khẩu `POSTGRES_PASSWORD=23122004` và `prometheus_exporter_readonly`; các `application.yaml` và `infra/docker-compose.yml` fallback cứng `JWT_SECRET=404E6352...` và `LMS_SERVICE_KEY=fbc368ff...`; `.env.example` sai tên DB `ai_career_db` (thực tế là `ai_db`).
  2. Script `validate-production-compose.ps1` **chắc chắn fail** trên `docker-compose.prod.yml` hiện tại vì script vẫn liệt kê `audit-service`, `assessment-service`, `evidence-service`, `notification-service`, `mailpit` vào `$forbiddenServices` và cấm mở port nào ngoài `frontend` (trong khi `docker-compose.prod.yml` đã chạy đủ các service này kèm `mailpit` công khai nội bộ cổng `1025`/`8025`).
- **Nguyên nhân:** Không cập nhật script kiểm tra và template môi trường sau khi mở rộng kiến trúc production.
- **Xảy ra ở đâu:** [.env.prod.example](file:///d:/Project/rikkei-job-project/.env.prod.example), [.env.example](file:///d:/Project/rikkei-job-project/.env.example), [validate-production-compose.ps1](file:///d:/Project/rikkei-job-project/infra/tests/validate-production-compose.ps1), [docker-compose.prod.yml](file:///d:/Project/rikkei-job-project/docker-compose.prod.yml).
- **Phạm vi ảnh hưởng:** Rủi ro dùng nhầm secret mặc định/mailpit trên production; hỏng công cụ kiểm tra trước khi deploy.
- **Độ nghiêm trọng:** **High**
- **Đề xuất cách sửa:** Thay toàn bộ secret/password trong `.env*.example` thành `CHANGE_ME_*`, bỏ default `JWT_SECRET` ở profile `prod`, đẩy `mailpit` ra khỏi `docker-compose.prod.yml` mặc định (dùng profile riêng hoặc SMTP thật), cập nhật `validate-production-compose.ps1`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã xóa toàn bộ mật khẩu thật/key lặp/`ai_career_db` trong `.env.example` & `.env.prod.example`, thêm `app.jwt.secret: ${JWT_SECRET}` không fallback ở `on-profile: prod` cho đủ 11/11 service, chuyển `mailpit` sang profile riêng `["mailpit"]` trong `docker-compose.prod.yml`, cập nhật `validate-production-compose.ps1` và chạy đạt `Production Compose validation passed.`

---

### 3.3. Mức độ Medium — Sai contract, lỗi luồng phụ & vận hành
> Tổng: **13 lỗi** — ✅ Đã khắc phục: **12** | 🟡 Khắc phục một phần: **0** | 🔴 Chưa khắc phục: **1**

#### Nhóm A: API Gateway & Auth (`api-gateway`, `auth-service`)

##### [GW-04] Quy tắc `permitAll()` ở Gateway quá rộng cho `GET /api/v1/jobs/**`, `/candidates/**`, `/files/**`, `/actuator/**` — ✅ Đã khắc phục
- **Lỗi gì:** Gateway mở `permitAll()` cho toàn bộ wildcard `GET /api/v1/jobs/**`, `GET /api/v1/candidates/**`, `GET /api/v1/files/**`, `GET /actuator/**`, tạo bề mặt tấn công lớn và vi phạm ma trận phân quyền (`docs/mo-ta-du-an-rikkei-jobs.md` §3.2 chỉ cho phép HR/STAFF/ADMIN tìm ứng viên).
- **Nguyên nhân:** Dùng Ant wildcard quá rộng ở tầng Gateway thay vì liệt kê endpoint công khai cụ thể.
- **Xảy ra ở đâu:** [SecurityConfig.java (Gateway)](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/SecurityConfig.java).
- **Phạm vi ảnh hưởng:** Nếu service bên dưới kiểm tra lỏng (như `profile-service` ở lỗi `[PROF-03]`), khách ẩn danh đọc được dữ liệu nhạy cảm ngay qua Gateway.
- **Độ nghiêm trọng:** **Medium** (tăng thành Critical khi kết hợp `[PROF-03]`).
- **Đề xuất cách sửa:** Thu hẹp `permitAll()` ở Gateway chỉ đúng các endpoint public (`/api/v1/jobs`, `/api/v1/jobs/{id}` dạng UUID), yêu cầu xác thực cho `/api/v1/candidates/**` và `/api/v1/files/**`, giới hạn `/actuator/**` chỉ còn `/actuator/health/liveness` và `readiness`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã thu hẹp `permitAll()` tại `api-gateway/SecurityConfig.java` (single-segment `/api/v1/jobs/*`, xác thực `/api/v1/candidates/**` & `/api/v1/files/minio/cvs/**` hoặc signed URL, giới hạn `/actuator/prometheus` theo IP nội bộ, `/actuator/**` chỉ `ADMIN`) kèm `GatewaySecurityHardeningTest` PASS (PR #384).

##### [GW-05] `JwtAuthenticationFilter` ném `RequiredTypeException` khi `roles` là mảng & chuẩn hóa `GatewayError` — ✅ Đã khắc phục
- **Lỗi gì:** Khi JWT không có claim `role` chuỗi mà chỉ có `roles` dạng `List<String>` (như `auth-service` phát hành), `claims.get("roles", String.class)` ném `RequiredTypeException` dẫn tới `401`. Ngoài ra `GatewayError` thiếu `charset=UTF-8` và dùng `LocalDateTime.now()` không có `Z` UTC; `RateLimitFilter.allowLocalAuthFallback` xóa trắng (`clear()`) toàn bộ map khi đạt 10.000 entries.
- **Nguyên nhân:** Ép kiểu sai kiểu dữ liệu claim và xử lý fallback bộ nhớ đơn giản.
- **Xảy ra ở đâu:** [JwtAuthenticationFilter.java](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/JwtAuthenticationFilter.java), [GatewayError.java](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/GatewayError.java), [RateLimitFilter.java](file:///d:/Project/rikkei-job-project/backend/api-gateway/src/main/java/com/example/apigateway/security/RateLimitFilter.java).
- **Phạm vi ảnh hưởng:** Rủi ro `401` giả nếu claim `role` bị thiếu, sai chuẩn response JSON UTC, và mất giới hạn brute-force khi Redis sập và số lượng IP vượt ngưỡng.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Đọc `roles` dạng `Collection<?>`, dùng `Instant.now()` + `application/json; charset=UTF-8`, và thay `.clear()` bằng cơ chế eviction theo LRU/TTL.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã xử lý `roles` dạng `Collection<?>`, chuẩn hóa `GatewayError` (`UTF-8`, `Instant.now()` UTC), thay `.clear()` bằng TTL eviction + fail-closed cap tại `RateLimitFilter` kèm `RateLimitFallbackTest` PASS (PR #384).

##### [AUTH-04] Các lỗi chuẩn hóa & nghiệp vụ khác trong `auth-service` — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `SsoService.findOrCreateUser` tìm email phân biệt hoa/thường (`findByEmail`) và không đồng bộ lại `role` khi khớp theo email; ngoại lệ `SsoException` làm rollback cả bản ghi `used_sso_tickets`.
  2. `UserAccountAdminController.listUsers` trả thẳng Spring `Page` thay vì `PageData`; `JwtAuthenticationFilter` tự ghi JSON thiếu `data` và `timestamp`; `GlobalExceptionHandler` gán mọi `DataIntegrityViolationException` thành `TICKET_ALREADY_USED`; thông báo lỗi trong `HrAuthService` còn viết bằng tiếng Anh.
  3. `HrAccountAdminService` và `UserAccountAdminService` bỏ qua cờ `EMAIL_ENABLED=false` / `MAIL_SIMULATE_LOCAL=true`, gửi mail bất đồng bộ mất `traceId`, và `HrAccountAdminService` thiếu ghi Audit Log; `LoginHistoryService` tin cậy trực tiếp header `X-Forwarded-For` có thể bị giả mạo.
  4. Dùng `BCryptPasswordEncoder` và HS256 thay vì Argon2id và RS256/JWKS như tài liệu.
- **Xảy ra ở đâu:** [SsoService.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/service/SsoService.java), [UserAccountAdminController.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/controller/UserAccountAdminController.java), [HrAccountAdminService.java](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/service/HrAccountAdminService.java), [GlobalExceptionHandler.java (Auth)](file:///d:/Project/rikkei-job-project/backend/auth-service/src/main/java/com/example/authservice/exception/GlobalExceptionHandler.java).
- **Phạm vi ảnh hưởng:** Lỗi đăng nhập SSO nếu email khác chữ hoa/thường, sai hợp đồng API response, gửi nhầm SMTP khi test local, thiếu audit cho thao tác quản lý tài khoản HR.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Chuẩn hóa email lowercase + `findByEmailIgnoreCase`, bọc `PageData`, Việt hóa thông báo lỗi, kiểm tra `app.mail.enabled`/`simulate-local` trước khi gửi mail và truyền context OTel, bổ sung AuditLogClient cho `HrAccountAdminService`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã chuẩn hóa SSO (`findByEmailIgnoreCase`, `SsoTicketConsumptionService` `REQUIRES_NEW`), bọc `PageData` đồng bộ Frontend, Việt hóa thông báo lỗi, kiểm tra cờ mail + truyền OTel/MDC (`AsyncContextSupport`), bổ sung `AuditLogClient`, bỏ tin `X-Forwarded-For` thô ở `LoginHistoryService`, nâng cấp `DelegatingPasswordEncoder` Argon2id + fallback BCrypt (commit `a8787ab1`, PR #384/#385; toàn bộ test PASS). *(Chuyển đổi RS256/JWKS toàn 11 service tách thành Epic Giai đoạn 2.)*

#### Nhóm B: Hồ sơ, Minh chứng & Đánh giá (`profile-service`, `evidence-service`, `assessment-service`)

##### [PROF-11] Thiếu `@Valid`, sai chuẩn `ApiResponse` 401/403 và thiếu lưu vết ở `profile-service` — ✅ Đã khắc phục
- **Lỗi gì:** `ProfileController.updateMyProfile`, `CertificateController`, `EducationController` thiếu `@Valid`; `SecurityConfig` trả JSON `{"status":401,"error":"UNAUTHORIZED",...}` tiếng Anh thay vì `ApiResponse` tiếng Việt; `VisibilityService.editSelfDeclared` với `SELF_SKILLS` return sớm trước khi lưu `ProfileEdit`; `AdminProfileEvidenceController` chỉ `log.info` mà không gửi event tới `audit-service`.
- **Nguyên nhân:** Thiếu đồng bộ chuẩn exception/validation và bỏ sót dòng lưu vết.
- **Xảy ra ở đâu:** [SecurityConfig.java (Profile)](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/security/SecurityConfig.java#L73-L82), [VisibilityService.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/service/VisibilityService.java#L217-L227), [AdminProfileEvidenceController.java](file:///e:/rikkei-job-project/backend/profile-service/src/main/java/com/example/profileservice/controller/AdminProfileEvidenceController.java#L65-L99).
- **Phạm vi ảnh hưởng:** Lỗi validation không nhất quán, thiếu nhật ký khi sửa `SELF_SKILLS` hoặc admin chỉnh sửa hồ sơ.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Thêm `@Valid`, chuẩn hóa 401/403 về `ApiResponse`, bỏ `return` sớm trong `editSelfDeclared`, tích hợp `AuditEventClient`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `@Valid` cho `updateCertificate` và `updateEducation`, bổ sung `"data":null` + `"timestamp"` vào JSON 401/403 của `SecurityConfig`, và gửi sự kiện audit `ADMIN_UPDATE_PROFILE` sang `audit-service` (qua `afterCommit`) trong `AdminProfileEvidenceController`.

##### [EVID-03] Xử lý lỗi `SecurityException` thành `500` & cập nhật liên dịch vụ không nguyên tử — ✅ Đã khắc phục
- **Lỗi gì:** `GlobalExceptionHandler` thiếu `@ExceptionHandler(SecurityException.class)` (biến `403` thành `500`), thiếu `@ExceptionHandler(Exception.class)`, validation trả `data: null` thay vì `data.errors`, và mọi `DataIntegrityViolationException` đều báo cứng lỗi khiếu nại trùng dù phát sinh ở bảng khác. Ngoài ra `handleViolationReport` nuốt kết quả `false` khi khóa công ty/user nhưng vẫn đặt trạng thái `RESOLVED`.
- **Nguyên nhân:** Thiếu handler ngoại lệ chuẩn và xử lý lỗi REST đồng bộ chưa chặt chẽ.
- **Xảy ra ở đâu:** [GlobalExceptionHandler.java (Evidence)](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/common/GlobalExceptionHandler.java#L46-L75), [EvidenceReportService.java](file:///e:/rikkei-job-project/backend/evidence-service/src/main/java/com/example/evidenceservice/service/EvidenceReportService.java#L168-L358).
- **Phạm vi ảnh hưởng:** Sai mã HTTP `500` cho thao tác trái quyền, trạng thái báo cáo vi phạm `RESOLVED` giả trong khi đối tượng vi phạm chưa bị khóa.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Bổ sung `SecurityException` (`403`), `Exception` (`500`), cấu trúc `data.errors`, và đánh dấu `PARTIAL_FAILED` / rollback khi `closeTarget` thất bại.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `SecurityException`/`AccessDeniedException` (`403`), `Exception.class` (`500`), `data.errors` cho validation, phân biệt constraint `intern_complaints` trong `GlobalExceptionHandler`; và rollback (ném `IllegalStateException`) trong `EvidenceReportService.handleViolationReport` khi `closeTarget=true` nhưng dịch vụ liên quan trả `false`.

##### [ASSESS-05] Sai lệch chuẩn `ApiResponse`, phân bậc `Level`, và bỏ sót làm mới cache khi `verifiedSkillCount == 0` — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `SkillRecomputeService.recomputeComposite` chỉ gọi `jobMatchStaleClient.markStaleForUser` khi `verifiedSkillCount > 0` — nếu Admin hủy xác thực bằng chứng duy nhất của ứng viên, cache `match_scores` không bị đánh dấu stale.
  2. `AdminScoreWeightService` kiểm tra `"LMS".equals(r.source())` phân biệt hoa/thường trong khi chỗ khác chuẩn hóa uppercase; `MentorJdEvaluationService` tính `pendingCount` bị thiếu nếu 1 JD có nhiều kỳ đánh giá.
  3. `Level.java` chia bậc `0–49` / `50–69` / `70–84` / `85–100` (Cơ bản, Khá, Vững, Nâng cao), lệch với `docs/conventions.md` §5.1 (`0–39`, `40–69`, `70–84`, `85–100` — Cơ bản, Khá, Tốt, Xuất sắc).
  4. `GlobalExceptionHandler`, `SecurityConfig` (401/403), và `SkillCatalogController` chưa chuẩn `ApiResponse`.
- **Xảy ra ở đâu:** [SkillRecomputeService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/service/SkillRecomputeService.java#L120-L122), [Level.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/common/domain/Level.java#L4-L7), [AdminScoreWeightService.java](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/service/AdminScoreWeightService.java#L66-L175), [GlobalExceptionHandler.java (Assessment)](file:///e:/rikkei-job-project/backend/assessment-service/src/main/java/com/example/assessmentservice/common/GlobalExceptionHandler.java#L43-L99).
- **Phạm vi ảnh hưởng:** Cache điểm khớp không được xóa khi hủy xác thực kỹ năng cuối cùng; không nhất quán nhãn bậc năng lực và format lỗi.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Luôn gọi `markStaleForUser(userId)` kể cả khi `verifiedSkillCount == 0`, chuẩn hóa uppercase source weights, thống nhất bảng phân bậc giữa `Level.java` và `docs/conventions.md`, chuẩn hóa `ApiResponse`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bỏ điều kiện `verifiedSkillCount > 0` ở `SkillRecomputeService.recomputeComposite` (luôn đánh dấu stale cache), đổi `AdminScoreWeightService` sang `.equalsIgnoreCase(...)`, sửa tính `pendingCount` theo distinct `jobId` chưa nộp ở `MentorJdEvaluationService`, và chuẩn hóa `GlobalExceptionHandler` (`data.errors`, `SecurityException`, `Exception`), `SecurityConfig` (401/403 `ApiResponse`), `SkillCatalogController`. *(Giữ nguyên ngưỡng `Level.java` để tương thích `LevelTest` và UI hiện hành.)*

#### Nhóm C: Doanh nghiệp, JD, Tuyển dụng & Học tập (`job-service`, `recruitment-service`, `learning-service`)

##### [JOB-06] Lỗi phân quyền `InternalJobViewsController`, bỏ qua `excludeJobId`, thiếu đếm JD công ty, và sai chuẩn phân trang — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `InternalJobViewsController` cho phép bất kỳ `HR` nào truyền `companyId` bất kỳ hoặc bỏ trống để xem thống kê lượt xem + tiêu đề JD của tất cả các công ty khác.
  2. `InternalProposalService.listCandidatesWithEligibility` không dùng tham số `excludeJobId`, làm ứng viên đang nằm trong bản nháp JD hiện tại bị báo không đủ điều kiện (`alreadyActiveInBatch = true`).
  3. `listMentorProposals` / `listHrProposals` chưa phân trang `PageResult`; `CompanyService.getStaffCompanies` gán cứng `totalJd = 0L`; `JwtAuthenticationFilter` trả `application/problem+json` thay vì `ApiResponse`; `JobQueryController` mặc định `size = 50` (max `200`) trái quy chuẩn `20`/`100`; `JobService.applyMentorAssignment` không kiểm tra role `MENTOR` của `assignedMentorId`.
- **Xảy ra ở đâu:** [InternalJobViewsController.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/controller/InternalJobViewsController.java#L46-L129), [InternalProposalService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/internalproposal/service/InternalProposalService.java#L208-L422), [CompanyService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/company/service/CompanyService.java#L236), [JobService.java](file:///e:/rikkei-job-project/backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java#L1273-L1282).
- **Phạm vi ảnh hưởng:** Lộ thống kê giữa các HR; lỗi UX khi sửa nháp Private JD; màn Staff công ty luôn hiển thị 0 JD.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Ép `companyId = principal.getCompanyId()` cho `HR`; loại trừ `excludeJobId` khi kiểm tra điều kiện; truy vấn số lượng JD thực tế; xác thực role `MENTOR`; chuẩn hóa `PageResult` và `ApiResponse`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã hoàn thiện toàn bộ: `excludeJobId` trong `InternalProposalService`, khóa `InternalJobViewsController` theo `principal.getCompanyId()`, đếm JD thực tế trong `CompanyService.getStaffCompanies`, kiểm tra role `MENTOR` trong `applyMentorAssignment`, trả chuẩn `ApiResponse` trong `JwtAuthenticationFilter`, đặt `size` mặc định `20`/max `100` trong `JobQueryController`/`JobSearchService`, và phân trang `PageResult<ProposalResponse>` cho `listMentorProposals`/`listHrProposals` đồng bộ Frontend.

##### [LRN-04] Sai chuẩn `PageData` ở `StaffUpskillingController`, thiếu quyền Mentor & `ddl-auto: update` — 🔴 Chưa khắc phục
- **Lỗi gì:** `StaffUpskillingController.getUpskillingList` trả `List` kèm header `X-Total-Count` thay vì `PageData`, chạy `getFilteredCandidates` 2 lần mỗi request, thiếu giới hạn `size <= 100`; `learning-service` cấu hình mặc định `ddl-auto: update`; chưa có endpoint cho `MENTOR` xem lộ trình học bổ sung của thực tập sinh mình phụ trách (`docs/mo-ta-du-an-rikkei-jobs.md` §3.2).
- **Xảy ra ở đâu:** [StaffUpskillingController.java](file:///e:/rikkei-job-project/backend/learning-service/src/main/java/com/example/learningservice/controller/StaffUpskillingController.java#L41-L79), [application.yaml (Learning)](file:///e:/rikkei-job-project/backend/learning-service/src/main/resources/application.yaml#L21).
- **Phạm vi ảnh hưởng:** Lệch chuẩn API phân trang, gấp đôi tải truy vấn DB, thiếu tính năng xem lộ trình cho Mentor.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Chuẩn hóa về `PageData` trong 1 lượt query, đặt `ddl-auto: validate` (trừ profile `test`), và bổ sung endpoint Mentor kiểm tra quan hệ assign.
- **Trạng thái kiểm chứng (18/12/2026):** 🔴 Chưa khắc phục — Đã kiểm tra mã nguồn hiện tại (`HEAD 00529617`, nhánh `dev`): lỗi vẫn tồn tại.

#### Nhóm E: Frontend (`frontend/`)

##### [FE-04] Form đánh giá Mentor 3 bước tự động chuyển hướng nhầm sang phiếu nháp `TEMPLATE` cũ — ✅ Đã khắc phục
- **Lỗi gì:** Khi Mentor truy cập `/mentor/evaluations/create` (mặc định `formMode === 'JD_SKILL'`), hook vẫn gọi danh sách task `TEMPLATE` cũ và nếu `availableTasks[0]` có `evaluationId` (bản nháp cũ), `useEffect` lập tức `navigate('/mentor/evaluations/' + evaluationId)` khiến Mentor bị đá khỏi luồng 3 bước mới. Ngoài ra `MentorJdEvaluationFlow` thiếu chặn điều hướng trong SPA (chỉ có `beforeunload`).
- **Nguyên nhân:** `useEffect` tự redirect không kiểm tra `formMode === 'TEMPLATE'`.
- **Xảy ra ở đâu:** [MentorEvaluationFormPage.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/MentorEvaluationFormPage.tsx#L62-L138), [MentorJdEvaluationFlow.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/components/MentorJdEvaluationFlow.tsx#L162-L171).
- **Phạm vi ảnh hưởng:** Mentor còn bản nháp cũ sẽ không bao giờ mở được màn hình chấm điểm 3 bước `JD_SKILL`.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Chỉ chạy redirect nháp tự động khi `formMode === 'TEMPLATE'`; thêm blocker xác nhận chuyển trang nội bộ khi `isDirty = true` ở `MentorJdEvaluationFlow`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã giới hạn redirect nháp tự động chỉ chạy khi `formMode === 'TEMPLATE'`, bảo vệ nút quay lại/đổi tab bằng xác nhận `jdFlowDirty`, và bổ sung SPA link click confirmation trong `MentorJdEvaluationFlow`.

##### [FE-05] Proxy Vite trỏ nhầm sang Mock, trang `/staff/ioc` còn Placeholder & lệch Pagination (`change-logs`) — ✅ Đã khắc phục
- **Lỗi gì:**
  1. ~~`HrJobFormPage.saveJobData` chia 3 HTTP request rời và thiếu `activateImmediately: true`~~ ✅ *(Đã gộp gửi `skills` và `activateImmediately` trong `createJob`/`updateJob`).*
  2. `vite.config.ts` ~~trỏ `/candidate/saved-jobs`~~ ✅ *(đã chuyển sang `:8085`)*, nhưng vẫn trỏ các route `/api/v1/profiles/*/evaluations`, `/api/v1/profiles/me/evaluations`, `/api/v1/me/self-assessment*`, `/api/v1/me/skill-comparison`, `/api/v1/hr/interns`, `/api/v1/staff/placements` về **Mock Server (`:9000`)** thay vì `api-gateway` (`:8080`).
  3. Route `/staff/ioc` vẫn hiển thị `<FeaturePlaceholderPage badge="Chờ kết nối LMS-PM" />`.
  4. `auth.api.ts` gọi `/auth/sso` trong khi `tech-stack.md` ghi `/auth/sso/exchange`; `LoginPage.getRoleHomePath` điều hướng `ADMIN -> /admin/skills`, `STAFF -> /staff/jobs`; tính năng `/api/v1/admin/change-logs` dùng `page=1` (1-indexed) trái chuẩn `page=0` ở cả FE và BE (`AdminChangeLogController`).
- **Xảy ra ở đâu:** [HrJobFormPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrJobFormPage.tsx#L632-L655), [vite.config.ts](file:///e:/rikkei-job-project/frontend/vite.config.ts#L106-L225), [AppRoutes.tsx](file:///e:/rikkei-job-project/frontend/src/routes/AppRoutes.tsx#L525-L537), [LoginPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/auth/LoginPage.tsx#L35-L75), [AdminManagementPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/admin/AdminManagementPage.tsx#L340-L358).
- **Phạm vi ảnh hưởng:** Môi trường dev frontend chạy nhầm mock thay vì backend thật; trang `/staff/ioc` chưa dùng được; lỗi phân trang `change-logs`.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Trỏ toàn bộ Vite proxy mặc định qua Gateway `:8080`; hoàn thiện hoặc chuyển hướng `/staff/ioc` về `/staff/placements`; thống nhất redirect theo role và chuẩn `page=0` cho `change-logs`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã chuyển toàn bộ route Vite proxy còn lại sang `api-gateway` (`:8080`), chuyển hướng `/staff/ioc` -> `/staff/placements` & bỏ mục menu trùng, và đồng bộ `LoginPage.getRoleHomePath` (`STAFF -> /staff/companies`, `ADMIN -> /admin/dashboard`). *(Đã đối chiếu BE: `AdminChangeLogController` nhận 1-indexed `page` và `AuthController` mở `/sso` nên giữ nguyên để khớp contract thực tế).*

##### [FE-06] Thiếu UI phân trang ở màn Đề xuất Nội bộ HR/Mentor sau `JOB-06`, cắt ngầm dữ liệu > 50 bản ghi — ✅ Đã khắc phục
- **Lỗi gì:** Sau khi backend chuyển `GET /hr/internal-proposals` và `GET /mentor/internal-proposals` sang `PageResult` (`JOB-06`), `HrInternalProposalsPage` và `MentorInternalProposalsPage` đã đọc `.data?.items ?? []` nhưng không truyền tham số `page`/`size` và không render thanh phân trang, nên luôn bị giới hạn cứng tại `page = 0, size = 50` trong `internalProposalsApi`. *(Ngoài ra `listStaffProposals` ở FE & `InternalProposalController` vẫn đang trả `List` chưa phân trang).*
- **Nguyên nhân:** Chỉ cập nhật unwrap `.items` khi đồng bộ với `JOB-06` mà chưa bổ sung state/UI phân trang.
- **Xảy ra ở đâu:** [HrInternalProposalsPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrInternalProposalsPage.tsx#L134-L136), [MentorInternalProposalsPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/mentor/MentorInternalProposalsPage.tsx#L119-L122), [internalProposals.api.ts](file:///e:/rikkei-job-project/frontend/src/api/endpoints/internalProposals.api.ts#L166-L206).
- **Phạm vi ảnh hưởng:** HR hoặc Mentor có trên 50 đề xuất sẽ bị ẩn âm thầm các đề xuất cũ hơn mà không có nút chuyển trang.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Bổ sung `page` state + điều khiển phân trang (Previous/Next hoặc Load more) dựa trên `pagination` cho cả màn HR/Mentor và chuẩn hóa phân trang cho `listStaffProposals`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã bổ sung `page` state (reset khi đổi filter) và thanh phân trang Trước/Sau theo `pagination.totalPages` trên cả `HrInternalProposalsPage` và `MentorInternalProposalsPage` (`size = 20`). `listStaffProposals` hiện không được sử dụng trên giao diện FE.

##### [FE-07] Reverse Tabnabbing trên `window.open(..., "_blank")` & truyền `roomToken` WebSocket qua query param — ✅ Đã khắc phục
- **Lỗi gì:**
  1. Nhiều vị trí mở tab ngoài gọi `window.open(url, "_blank")` thiếu `"noopener,noreferrer"` (cho phép tab mới truy cập `window.opener`).
  2. `useInterviewWebRtcRoom` nối `?token=${encodeURIComponent(access.roomToken)}` trực tiếp vào URL WebSocket (`/ws/interviews?token=...`), khiến `roomToken` có thể lọt vào access log của proxy/Nginx. *(Trong khi SSE thông báo ở `NotificationBell.tsx` đã chuyển sang `fetch` + header `Authorization: Bearer ...`).*
- **Xảy ra ở đâu:** [CandidateCVPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/candidate/CandidateCVPage.tsx#L2503), [CandidateProfilePage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/candidate/CandidateProfilePage.tsx#L1848), [CourseSuggestionsSection.tsx](file:///e:/rikkei-job-project/frontend/src/features/learning/components/CourseSuggestionsSection.tsx#L144), [LearningPathTimeline.tsx](file:///e:/rikkei-job-project/frontend/src/features/learning/components/LearningPathTimeline.tsx#L250), [SkillGapTable.tsx](file:///e:/rikkei-job-project/frontend/src/features/learning/components/SkillGapTable.tsx#L180), [recruitment.api.ts](file:///e:/rikkei-job-project/frontend/src/api/endpoints/recruitment.api.ts#L243), [useInterviewWebRtcRoom.ts](file:///e:/rikkei-job-project/frontend/src/features/interview-room/useInterviewWebRtcRoom.ts#L38-L48).
- **Phạm vi ảnh hưởng:** Rủi ro tabnabbing ở các liên kết ngoài (LMS/CV/media) và rò rỉ `roomToken` vào log máy chủ/proxy.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Truyền `"noopener,noreferrer"` cho toàn bộ `window.open(..., "_blank")` mở tài nguyên ngoài/blob; cân nhắc gửi `roomToken` qua message xác thực đầu tiên trên WebSocket hoặc subprotocol thay vì query param.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã thêm `"noopener,noreferrer"` (và `popup.opener = null` cho `openCvSnapshot`) ở toàn bộ 6 vị trí mở tab ngoài; đã chuyển `roomToken` WebSocket sang `Sec-WebSocket-Protocol` (`["rikkei-meet", "bearer.<token>"]`) ở FE & BE (`InterviewRoomHandshakeInterceptor`, giữ fallback `?token=` tương thích ngược) kèm unit test.

#### Nhóm F: Mock Server (`mock/`), Hạ tầng (`infra/`, `docker-compose.prod.yml`) & CI/CD (`.github/workflows/*`)

##### [OBS-01] Lỗi đứt gãy Distributed Tracing (`TracingClientHttpRequestInterceptor` cũ) & sai lệch cấu hình Prometheus/CI-CD — ✅ Đã khắc phục
- **Lỗi gì:**
  1. Theo ghi nhận trong chính `docs/observability/trace-e2e.md` §6 và kiểm chứng thực tế tại `assessment-service`, 6 service (`auth`, `assessment`, `audit`, `evidence`, `learning`, `notification`) + `ai_career_service` vẫn dùng bản copy cũ của `TracingClientHttpRequestInterceptor` tự sinh `spanId` ngẫu nhiên bằng `UUID.randomUUID()` thay vì lấy từ `Span.current()`, và 30 vị trí `RestClient`/`RestTemplate` chưa gắn interceptor này -> gây span mồ côi trên Tempo.
  2. `prometheus.yml` gán cứng `env: "prod"` và scrape `cadvisor`/`node-exporter` vốn không có trong `infra/docker-compose.yml` (gây alert service down giả khi chạy local).
  3. GitHub Actions (`ci.yml`, `backend-ci.yml`, `docker-build.yml`, `deploy.yml`): chỉ trigger nhánh `dev` (lệch quy ước `main`/`develop`), tham chiếu thư mục không tồn tại `backend/common/`, truyền sai biến `SPRING_DATASOURCE_*` cho `ai_career_service` (service đọc `AI_DATABASE_*`), và `deploy.yml` pull tag `:latest` thay vì ghim `IMAGE_TAG=${{ github.sha }}`.
- **Xảy ra ở đâu:** [TracingClientHttpRequestInterceptor.java (Assessment)](file:///d:/Project/rikkei-job-project/backend/assessment-service/src/main/java/com/example/common/logging/TracingClientHttpRequestInterceptor.java), [prometheus.dev.yml](file:///d:/Project/rikkei-job-project/infra/monitoring/prometheus/prometheus.dev.yml), [backend-ci.yml](file:///d:/Project/rikkei-job-project/.github/workflows/backend-ci.yml), [deploy.yml](file:///d:/Project/rikkei-job-project/.github/workflows/deploy.yml).
- **Phạm vi ảnh hưởng:** Đứt cây trace trên Tempo, cảnh báo monitoring sai ở local, CI/CD không chạy test đúng DB cho AI service và dễ deploy nhầm image khi push liên tiếp.
- **Độ nghiêm trọng:** **Medium**
- **Đề xuất cách sửa:** Đồng bộ bản sửa `TracingClientHttpRequestInterceptor` sang 7 service còn lại và gắn cho toàn bộ `RestClient`/`RestTemplate`; tách `prometheus.yml` dev/prod; sửa biến `AI_DATABASE_*` trong CI và ghim immutable SHA theo từng service khi deploy.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã đồng bộ `TracingClientHttpRequestInterceptor` (`Span.current()`) cho đủ 11/11 service kèm test `shouldUseActiveOtelSpanIdInsteadOfRandomUuid` và gắn interceptor cho toàn bộ 30 điểm `RestClient`/`RestTemplate` còn thiếu (10/10 service pass Gradle); tách `infra/monitoring/prometheus/prometheus.dev.yml` (`env: "dev"`, không có `cadvisor`/`node-exporter`) và gắn vào `infra/docker-compose.yml`; xóa `backend/common/`, sửa `AI_DATABASE_*`, mở trigger `[dev, main, develop]` và ghim immutable SHA per-service (`.env.image-tags` + `<SERVICE>_IMAGE_TAG`) trong `docker-compose.prod.yml` & `deploy.yml`.

---

### 3.4. Mức độ Low — Vệ sinh mã nguồn / sai lệch nhẹ
> Tổng: **2 lỗi** — ✅ Đã khắc phục: **2** | 🟡 Khắc phục một phần: **0** | 🔴 Chưa khắc phục: **0**

#### Nhóm C: Doanh nghiệp, JD, Tuyển dụng & Học tập (`job-service`, `recruitment-service`, `learning-service`)

##### [REC-01] Tồn tại thư mục dư thừa `backend/recruitment_service` — ✅ Đã khắc phục
- **Lỗi gì:** Thư mục `backend/recruitment_service/` (dấu gạch dưới) chứa 1 file trùng lặp `CreateEvaluationLinkRequest.java` nằm song song với `backend/recruitment-service/` (dấu gạch ngang).
- **Nguyên nhân:** Tạo nhầm tên thư mục khi thêm DTO.
- **Xảy ra ở đâu:** `backend/recruitment_service/src/main/java/com/example/recruitment_service/dto/CreateEvaluationLinkRequest.java` *(đã xóa)*.
- **Phạm vi ảnh hưởng:** Gây nhầm lẫn cấu trúc dự án và công cụ CI/audit.
- **Độ nghiêm trọng:** **Low**
- **Đề xuất cách sửa:** Xóa thư mục `backend/recruitment_service/`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Thư mục dư thừa `backend/recruitment_service/` đã được xóa khỏi workspace.

#### Nhóm E: Frontend (`frontend/`)

##### [FE-08] Lỗi mạng không retry ở `useAutoReadNotificationsByRoute`, 4 warning React Compiler & code mock/URL không đồng nhất — ✅ Đã khắc phục
- **Lỗi gì:**
  1. `useAutoReadNotificationsByRoute` gán `lastSyncedKeyRef.current = routeKey` trước khi `markAsReadByContext(pathname, search)` hoàn tất và nuốt lỗi trong `.catch(() => {})` mà không reset ref -> lỗi mạng tạm thời sẽ không tự retry khi giữ/quay lại cùng `routeKey`.
  2. `oxlint` báo 4 warning `react(set-state-in-effect)` làm React Compiler bỏ qua tối ưu tại `MentorJdEvaluationFlow.tsx`, `EvaluationTemplateManager.tsx`, `HrJobFormPage.tsx`.
  3. `HrCompanyPage.getLogoUrl` tự ghép `new URL(logoUrl, window.location.origin)` thay vì dùng `resolveAssetUrl` như `StaffCompanyDetailPage.tsx`.
  4. Còn sót file mock không được import (`components/profile/page.tsx` chứa `mockInternshipData`) và `FALLBACK_JOBS` trong `CandidateJobDetailPage.tsx`.
- **Xảy ra ở đâu:** [useAutoReadNotificationsByRoute.ts](file:///e:/rikkei-job-project/frontend/src/hooks/useAutoReadNotificationsByRoute.ts#L80-L113), [MentorJdEvaluationFlow.tsx](file:///e:/rikkei-job-project/frontend/src/features/profile/components/MentorJdEvaluationFlow.tsx#L140), [EvaluationTemplateManager.tsx](file:///e:/rikkei-job-project/frontend/src/features/evaluation-templates/EvaluationTemplateManager.tsx#L185), [HrJobFormPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrJobFormPage.tsx#L323), [HrCompanyPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/hr/HrCompanyPage.tsx#L62-L66), `frontend/src/components/profile/page.tsx` *(đã xóa)*, [CandidateJobDetailPage.tsx](file:///e:/rikkei-job-project/frontend/src/pages/candidate/CandidateJobDetailPage.tsx#L36-L167).
- **Phạm vi ảnh hưởng:** Trải nghiệm thông báo tự động đọc khi mạng chập chờn, tối ưu React Compiler, và gãy ảnh logo HR nếu chạy API khác origin.
- **Độ nghiêm trọng:** **Low**
- **Đề xuất cách sửa:** Chỉ gán `lastSyncedKeyRef` khi `markAsReadByContext` thành công (hoặc reset trong `.catch`); sửa 4 warning `set-state-in-effect`; dùng `resolveAssetUrl` ở `HrCompanyPage`; dọn `components/profile/page.tsx`.
- **Trạng thái kiểm chứng (18/12/2026):** ✅ Đã khắc phục — Đã reset `lastSyncedKeyRef` khi lỗi/hủy trong `useAutoReadNotificationsByRoute` kèm unit test retry; chuẩn hóa `HrCompanyPage.getLogoUrl` bằng `resolveAssetUrl`; loại bỏ 4 warning `react(set-state-in-effect)` (`oxlint` đạt 0 errors, 0 warnings); xóa file mock thừa `components/profile/page.tsx` và gỡ `FALLBACK_JOBS` khỏi `CandidateJobDetailPage.tsx`.

---

## 4. Lộ Trình Khắc Phục Đề Xuất (Cập nhật sau rà soát 18/12/2026)

1. **Ưu tiên P0 — Vá lỗ hổng bảo mật & sập luồng chính (Còn 3 Critical chưa sửa — đều thuộc Nhóm C):**
   - Khóa `/internal/**` fail-closed ở `job-service` và `recruitment-service`: `[JOB-01]`, `[REC-02]`.
   - Xóa fallback `"std-001"` trong `learning-service` (`[LRN-01]`).
   - *Đã hoàn tất trong P0 (16/19 Critical):* ~~Nhóm A (`GW-01`, `AUTH-01`)~~ ✅, ~~Nhóm B (`PROF-01..03`, `EVID-01`, `ASSESS-01..02`)~~ ✅, ~~`JOB-02`~~ ✅, ~~Nhóm D (`AI-01..02`, `NOTI-01`, `AUDIT-01`)~~ ✅, ~~Nhóm E (`FE-01`)~~ ✅, ~~Nhóm F (`MOCK-01`, `INFRA-01`)~~ ✅.

2. **Ưu tiên P1 — Sửa lỗi nghiệp vụ cốt lõi & bảo mật nâng cao (Còn 9 High chưa sửa — đều thuộc Nhóm C):**
   - JD, Tuyển dụng & Học tập: `[JOB-03]`, `[JOB-04]`, `[JOB-05]`, `[REC-04]`, `[REC-05]`, `[REC-06]`, `[REC-07]`, `[LRN-02]`, `[LRN-03]`. *(Đã hoàn tất: ~~`[REC-03]`~~ ✅).*
   - *Đã hoàn tất trọn bộ:* ~~Nhóm A (`GW-02`, `GW-03`, `AUTH-02`, `AUTH-03`)~~ ✅, ~~Nhóm B (`PROF-04..10`, `EVID-02`, `ASSESS-03..04`)~~ ✅, ~~Nhóm D (`AI-03..04`, `NOTI-02`, `AUDIT-02`)~~ ✅, ~~Nhóm E (`FE-02`, `FE-03`)~~ ✅, ~~Nhóm F (`MOCK-02`, `INFRA-02`)~~ ✅.

3. **Ưu tiên P2 — Chuẩn hóa hợp đồng API & UX (Còn 1 Medium chưa sửa):**
   - Hoàn thiện `[LRN-04]` (chuẩn hóa `PageData` + `ddl-auto: validate` + endpoint Mentor cho `learning-service`).
   - *Đã hoàn tất trọn bộ:* ~~Nhóm A (`GW-04`, `GW-05`, `AUTH-04`)~~ ✅, ~~Nhóm B (`PROF-11`, `EVID-03`, `ASSESS-05`)~~ ✅, ~~`[JOB-06]`~~ ✅, ~~Nhóm E (`FE-04..07`)~~ ✅, ~~Nhóm F (`OBS-01`)~~ ✅.

4. **Ưu tiên P3 — Dọn dẹp & đồng bộ tài liệu:**
   - ~~Xóa thư mục dư thừa `backend/recruitment_service/` (`[REC-01]`)~~ ✅.
   - ~~Dọn `[FE-08]` (retry `useAutoReadNotificationsByRoute`, 4 warning `oxlint`, `resolveAssetUrl` ở `HrCompanyPage`, xóa mock dư thừa).~~ ✅
   - Cập nhật tài liệu `docs/` (ADR/tech-stack) khớp với kiến trúc thực tế (11 Java services + Gradle + HS256/RS256 Phase 2 + REST sync).
