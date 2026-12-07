# Báo Cáo Rà Soát Lỗi & Lỗi Tiềm Ẩn Toàn Dự Án (`rikkei-job-project`)

> Ngày rà soát: 2026-12-07  
> Phạm vi: `frontend/`, `backend/` (10 microservices), `ai_career_service/`, `infra/`, `docker-compose.prod.yml`, `.env.example`

---

## Tóm tắt nhanh theo mức độ

| Mức độ | Số lượng | Nhóm chính |
|---|---:|---|
| **Critical** | 8 | Lỗi build TypeScript (`tsc`), auth/tenant bypass (`learning-service`, `notification-service`, `profile-service`, `ai-career-service` `dev` profile), Flyway seed hỏng (`job-service`), lộ SMTP credentials |
| **High** | 12 | Routing shadow `/me/**` ở `api-gateway`, lộ endpoint internal qua gateway, SSO account takeover/passwordless overwrite (`auth-service`), race condition & FFmpeg/WebM desync (`recruitment-service` + `frontend` recorder), WebRTC glare, `frontend.prod.conf` thiếu `/me/`, `ddl-auto: update` trong prod |
| **Medium** | 19 | Lỗ hổng/bất nhất cấu hình Flyway, N+1 queries, thread pool exhaustion (`ai_career_service`), `RestClient` thiếu timeout, SSE error dispatch, WebSocket room-removal race, `pickSlot` double-booking, form state bị refetch ghi đè |
| **Low** | 10 | Cảnh báo lint, query key invalidation lệch, thiếu pagination, lỗi off-by-one chuỗi, file/config dư thừa |

---

## 1. Frontend (`frontend/`)

### Lỗi Build & Lint hiện tại
- `npx tsc -b --noEmit` **thất bại (exit code 1)**:
  1. `frontend/src/pages/common/InterviewRoomPage.tsx:112-113` (`TS2353`): truyền `chatMessages` và `selfPeerId` vào `useInterviewRecorder`, nhưng `UseInterviewRecorderParams` (`useInterviewRecorder.ts:32-44`) không khai báo 2 trường này.
  2. `frontend/src/pages/common/InterviewRoomPage.tsx:189` (`TS2339`): gọi `recorder.stopAndFinalize()` trong `handleStopAndFinalizeRecording`, nhưng `useInterviewRecorder` chỉ export `finalizeAndMerge` (`useInterviewRecorder.ts:790-802`).
- `npx oxlint src/`: `0 errors`, `28 warnings` (chủ yếu `react(set-state-in-effect)`, `react(incompatible-library)` với `watch()`, `react(preserve-manual-memoization)`).

### Danh sách lỗi & lỗi tiềm ẩn
1. **[Critical] Build lỗi & crash runtime khi bấm Dừng ghi hình**
   - Vị trí: `frontend/src/pages/common/InterviewRoomPage.tsx:112-113, 189, 1191, 1210`; `frontend/src/features/interview-room/useInterviewRecorder.ts:32-44, 790-802`
   - Nguyên nhân: Lệch interface giữa `InterviewRoomPage` và `useInterviewRecorder` (`stopAndFinalize` không tồn tại → `TypeError` khi chạy).
2. **[High] Auto-rotate ghi hình gây mất đoạn ngắn, ngắt ghi khi lỗi mạng và tạo khoảng trống video**
   - Vị trí: `frontend/src/features/interview-room/useInterviewRecorder.ts:439-504, 669-682`
   - Nguyên nhân: `rotateTimer` (60s) chờ `stopCurrentSegment()` upload xong qua mạng mới gọi lại `startRecording()`; nếu upload lỗi (`return false`) thì không quay tiếp; nếu `blob.size < 4096` thì trả về `false` và bỏ đoạn ghi sau khi đã gọi `clearLiveChunks()`.
3. **[High] Race condition IndexedDB live-chunk & thiếu `MediaRecorder.onerror`**
   - Vị trí: `frontend/src/features/interview-room/useInterviewRecorder.ts:400-406, 452-471, 686-698`; `frontend/src/features/interview-room/recordingStorage.ts:114-180`
   - Nguyên nhân: `ondataavailable` gọi `void appendLiveChunk(...)` không await nên có thể race với `clearLiveChunks()`; `rec.onerror` không được bắt nên promise dừng ghi có thể treo vĩnh viễn; đóng/mở `IDBDatabase` mỗi 2 giây.
4. **[High] WebRTC glare & bỏ qua renegotiation khi `signalingState !== "stable"`**
   - Vị trí: `frontend/src/features/interview-room/useInterviewWebRtcRoom.ts:490-510, 680-695, 791-806`
   - Nguyên nhân: `acquireAndAttachTrack` và `toggleScreenShare` bỏ qua việc gửi `OFFER` nếu `signalingState !== "stable"` mà không retry; không xử lý collision khi 2 peer gửi `OFFER` đồng thời (`InvalidStateError`).
5. **[High] Link xem CV snapshot mở tab mới không kèm `Authorization` header**
   - Vị trí: `frontend/src/pages/common/InterviewRoomPage.tsx:551, 882`; `frontend/src/api/endpoints/recruitment.api.ts:235-237`
   - Nguyên nhân: Dùng `<a href=... target="_blank">` trỏ thẳng API yêu cầu Bearer JWT.
6. **[High] Tự động logout & xóa sạch `sessionStorage` ngay khi gặp bất kỳ `401` nào**
   - Vị trí: `frontend/src/api/client.ts:97-111, 295-300`
   - Nguyên nhân: Không có cơ chế refresh token hoặc queue request; bất kỳ `401` nào từ downstream service đều gọi `clearAuthSession()` (`sessionStorage.clear()`).
7. **[Medium] Canvas mixer bị throttle ở background tab & rò rỉ `MediaStreamTrack` / `video` element**
   - Vị trí: `frontend/src/features/interview-room/useInterviewRecorder.ts:225-241, 326-344, 382, 385-388`
   - Nguyên nhân: `setInterval(drawMixerFrame, 40)` bị trình duyệt giảm còn ~1fps khi chuyển tab; `cleanupMixer` chưa `.stop()` track của `canvasStream`/`audioDest.stream`; `getOrCreateVideoEl` thay thế entry mà không clear `oldEl.srcObject = null`.
8. **[Medium] Khôi phục IndexedDB giữ trùng dữ liệu khi upload lỗi**
   - Vị trí: `frontend/src/features/interview-room/useInterviewRecorder.ts:726-746`
9. **[Medium] Tên/vai trò peer giữ nguyên `"Thành viên"` nếu `OFFER` đến trước `PEER_JOINED`**
   - Vị trí: `frontend/src/features/interview-room/useInterviewWebRtcRoom.ts:183-186, 454, 494-495`
10. **[Medium] `stopScreenTrackOnly` thiếu `try/catch` & WebSocket mất kết nối là thoát về lobby luôn**
    - Vị trí: `frontend/src/features/interview-room/useInterviewWebRtcRoom.ts:160-171, 576-585`
11. **[Medium] Form đánh giá trong phòng phỏng vấn bị ghi đè khi query refetch nền**
    - Vị trí: `frontend/src/pages/common/InterviewRoomPage.tsx:89-98`
12. **[Medium] Không nhất quán `baseURL` & `fetchRecordingBlob` dùng raw `fetch()`**
    - Vị trí: `frontend/src/api/client.ts:165` vs `frontend/src/api/endpoints/interviews.api.ts:253, 293-315`
13. **[Medium] `ProtectedRoute` quay spinner vô hạn khi `isAuthenticated && !user`**
    - Vị trí: `frontend/src/components/auth/ProtectedRoute.tsx:24-33`
14. **[Medium] Invalidate sai/thiếu query keys trong `InterviewRoomPage`**
    - Vị trí: `frontend/src/pages/common/InterviewRoomPage.tsx:191-193, 215-237, 255-257` (thiếu `["companyInterviews"]`, `["companyInterviewHistory"]`)
15. **[Low]** `/interviews/room/:scheduleId` thiếu `RoleGuard` (`AppRoutes.tsx:149`); `RoleGuard.tsx:14-16` redirect về `/unauthorized` thay vì `/login` nếu chưa đăng nhập.

---

## 2. Backend — `api-gateway`, `auth-service`, `notification-service`, `profile-service`

### `api-gateway`
1. **[High] Route `/me/**` của `profile` nuốt toàn bộ `/me/*` của `learning-service`**
   - Vị trí: `backend/api-gateway/src/main/resources/application.yaml:121-125` vs `177-181`
   - Nguyên nhân: Route `profile` khai báo `/me/**` với `order: 0` trước route `learning` (`/me/target`, `/me/gap-analysis`, `/me/learning-path/**`, ...), nên request bị đẩy nhầm sang `profile-service:8082`.
2. **[High] Gateway mở `/api/v1/notifications/internal/send` cho mọi user đã đăng nhập**
   - Vị trí: `backend/api-gateway/src/main/resources/application.yaml:182-186`; `backend/api-gateway/src/main/java/com/example/apigateway/security/SecurityConfig.java:79`
3. **[Medium]** Thiếu route WebSocket cho `notification-service`; route `job-jobs` (`160-164`) trùng lặp với `job` (`143-147`).
4. **[Medium]** `/actuator/**` `.permitAll()` kèm `health.show-details: always`; `GET /api/v1/files/**` mở ở gateway (`SecurityConfig.java:75`) nhưng `profile-service` lại yêu cầu auth (`SecurityConfig.java:97`).
5. **[Low]** `RateLimitFilter.java:227` dùng `getRemoteAddr()` (sai khi đứng sau reverse proxy nếu thiếu forward-headers); `JwtAuthenticationFilter.java:53` ép kiểu `claims.get("roles", String.class)`.

### `auth-service`
1. **[Critical] Hardcode mật khẩu Gmail App Password thật & tắt xác thực SSL SMTP**
   - Vị trí: `backend/auth-service/src/main/resources/application.yaml:30-31, 40, 56` (`haikhac23122004@gmail.com` / `ipqlsxoxdwismvdq`, `ssl.trust: "*"`).
2. **[High] `SsoService` có nguy cơ chiếm quyền tài khoản qua `findByEmail` & tự mở khóa tài khoản**
   - Vị trí: `backend/auth-service/src/main/java/com/example/authservice/service/SsoService.java:79-80, 110-145`
   - Nguyên nhân: Khớp email LMS với tài khoản nội bộ sẽ ghi đè `lmsUserId`, `role`, đặt `status = ACTIVE` và xóa `lockedUntil`; không chặn `issuedAt` ở tương lai.
3. **[High] `firstTimePassword` cho phép đổi mật khẩu không cần mật khẩu cũ dù `mustChangePassword = false`**
   - Vị trí: `backend/auth-service/src/main/java/com/example/authservice/service/HrAuthService.java:150-166`; `JwtAuthenticationFilter.java:68-70`
4. **[Medium]** `LmsClient.verifyTicket` có vòng retry nhưng là dead code vì `executeVerify()` đã bọc mọi exception thành `SsoException` (`LmsClient.java:47-95`).
5. **[Medium]** `SecurityConfig.java:116-125, 133` hardcode lỗi `"MUST_CHANGE_PASSWORD"` cho mọi 403 và mở `/h2-console/**`; `GlobalExceptionHandler.java:144-150` map mọi `DataIntegrityViolationException` thành `TICKET_ALREADY_USED`; `JwtTokenProvider.java:33-38` zero-pad secret ngắn thay vì fail-fast.
6. **[Low]** `HrAccountAdminService.java:96-104` trả `temporaryPassword` plaintext và gán `emailSent` trước khi gửi async; `HrAuthService.java:139` có thể truyền `null` vào `passwordEncoder.matches()`.

### `notification-service`
1. **[Critical] Không có Spring Security, fallback cứng `"cand-001"`, lộ `/internal/send`**
   - Vị trí: `backend/notification-service/src/main/java/com/example/notificationservice/controller/NotificationController.java:26-90`
   - Nguyên nhân: Thiếu `X-User-Id` tự lấy `"cand-001"` (IDOR); `POST /api/v1/notifications/internal/send` không kiểm tra role/internal token.
2. **[Low] Flyway**: Index trùng (`V1:15` vs `V2:49`), `Notification.body` `nullable = false` lệch SQL, `FlywayConfig.java:11-16` tự chạy `flyway.repair()` mỗi lần khởi động.

### `profile-service`
1. **[Critical] Hardcode `companyId` trong `ContactController` phá vỡ cô lập dữ liệu giữa các công ty (IDOR)**
   - Vị trí: `backend/profile-service/src/main/java/com/example/profileservice/controller/ContactController.java:36-73, 153-157`; `SecurityConfig.java:89`
   - Nguyên nhân: `getCompanyIdForHr` luôn trả về `00000000-0000-0000-0000-000000000001`; `/api/v1/candidates/**` đang `.permitAll()` cho mọi HTTP method.
2. **[Critical] Các `Internal*Controller` (`/api/v1/profiles/internal/**`) mở cho mọi user đã đăng nhập**
   - Vị trí: `InternalEvidenceController.java:28-91`, `InternalCvDraftController.java:25-198`, `InternalSkillScoreController.java:26-140`, `SecurityConfig.java:99`
   - Tác động: Bất kỳ user đăng nhập nào có thể tự bơm điểm LMS evidence giả, đọc/ghi đè CV của user khác, hoặc xem điểm `PRIVATE`.
3. **[High] `JwtAuthenticationFilter` tin tưởng `X-User-Id` / `X-User-Role` khi thiếu/sai JWT**
   - Vị trí: `backend/profile-service/src/main/java/com/example/profileservice/security/JwtAuthenticationFilter.java:40-60`
4. **[High] Hardcode SMTP credentials & MinIO defaults trong `application.yaml`**
   - Vị trí: `backend/profile-service/src/main/resources/application.yaml:38-39, 48, 67, 70-71`
5. **[Medium] Flyway**: Lỗ hổng version `V1..V9` nhảy sang `V11` (thiếu `V10`); `V9__hs04_cv_schema_update.sql:48-67` xóa cột `content_json` và map cả `summary` + `personal_info` thành `SUMMARY` (sẽ lỗi unique constraint nếu CV có cả 2); `schema.sql` lỗi thời; `MinioFileUploadService.java:85,161` cắt prefix sai 1 ký tự (`substring(19)` thay vì `20`).

---

## 3. Backend — `recruitment-service`, `job-service`, `learning-service`, `assessment/evidence/audit`

### Flyway & Cấu hình chung
1. **[Critical] `job-service` Flyway `V14__seed_jobs.sql` và `V15__seed_job_skills.sql` lỗi schema trên DB sạch**
   - Vị trí: `backend/job-service/src/main/resources/db/migration/V14__seed_jobs.sql:1-15`, `V15__seed_job_skills.sql:5-8`, `V4__create_jobs_and_job_skills.sql:1-35`
   - Nguyên nhân: `V14` insert các cột không tồn tại (`category_id`, `location_id`, `experience_level`, `job_type`, `work_location`, `expires_at`) và thiếu `V10__seed_companies.sql` (nhảy cóc `V10`, `V12`); `V15` insert cột `id` vào `job_skills` dù PK là `(job_id, skill_id)`.
2. **[High] `learning-service` bật `hibernate.ddl-auto: update` cả ở `prod` cùng `validate-on-migrate: false`**
   - Vị trí: `backend/learning-service/src/main/resources/application.yaml:21, 30-35, 115-127`
3. **[Medium]**
   - `job-service/FlywayConfig.java:11-16` chạy `flyway.repair()` tự động mỗi lần boot; index trùng `idx_job_skills_job_id` (`V11:3`, `V16:14`).
   - `recruitment-service` có 2 migration trùng index `idx_recruitments_job_status` (`V20261202_03` và `V20261204_01`).
   - Secret fallback yếu (`jwt.secret`, `pm-service-key`, `dev-key`, DB pass `123`), và `recruitment-service/application.yaml:57` map nhầm `meet-service-key` sang `${LMS_SERVICE_KEY:}`.

### `recruitment-service`
1. **[High] Race condition khi finalize & upload segment trong `InterviewRecordingService`**
   - Vị trí: `backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewRecordingService.java:159-199, 250-430, 558-568`
   - Nguyên nhân: Không có lock theo `scheduleId` hoặc kiểm tra `PROCESSING`; `autoFinalizeAbandonedRecordings` và `finalizeRecording` có thể chạy đè lên nhau cùng đọc/ghi 1 file `.mp4`; `executeFinalizeMerge` xóa `tmpDir` (`:412`) có thể xóa mất segment mới vừa upload; `executeFinalizeMerge` thiếu `@Transactional`.
2. **[High] WebM VFR/PTS desync & crash FFmpeg khi ghép nhiều segment**
   - Vị trí: `InterviewRecordingService.java:623-678`
   - Nguyên nhân: Nhánh `segments.size() == 1` chuyển mã thẳng `.webm` từ trình duyệt sang `.mp4` mà không chuẩn hóa `fps=25` / `-vsync cfr` / `aresample=async=1`; nhánh `segments.size() > 1` luôn giả định mọi input đều có luồng audio `[%d:a]`; đọc toàn bộ `ffmpeg-merge.log` vào RAM (`:675`).
3. **[Medium] WebSocket room-removal race & blocking JDBC trong `InterviewRoomSignalingHandler`**
   - Vị trí: `InterviewRoomSignalingHandler.java:59, 167-191, 412-433, 479-500`
   - Nguyên nhân: `rooms.remove(scheduleId, room)` nằm ngoài `synchronized (room)` có thể xóa nhầm phòng vừa có người mới vào; gọi `scheduleRepository.findById` trong `computeIfAbsent`; `handleEndRoom` không reset `recordingActive = false`.
4. **[Medium] `InterviewScheduleService.pickSlot` có thể double-book khi 2 request đồng thời & lỗi `company_id == null`**
   - Vị trí: `InterviewScheduleService.java:395-509, 1161, 1207`
5. **[Low]** `streamRecording` (`:542-546`) ném 500 thay vì 416 khi `Range` header không hợp lệ; `BoardService.java:85, 93-94` NPE nếu `appliedAt == null` và gán nhầm `companyName` cho `jobTitle`; `EvaluationLinkController.java:35` so sánh service key không constant-time; `RecruitmentService.list` thiếu pagination.

### `job-service` & `learning-service`
1. **[Critical] `learning-service` bypass hoàn toàn auth/role qua header giả mạo `X-User-Id` / `X-User-Role`**
   - Vị trí: `backend/learning-service/src/main/java/com/example/learningservice/security/UserContextHelper.java:33-38, 75-85`
2. **[Medium] `job-service` `MatchController.markUserScoresStale` cho phép user bất kỳ đánh dấu stale của user khác**
   - Vị trí: `backend/job-service/src/main/java/com/example/jobservice/match/controller/MatchController.java:37, 68-89`
3. **[Medium] `job-service` N+1 / 2N+1 queries trong `getHrJobs` và `listStaffJobs`**
   - Vị trí: `backend/job-service/src/main/java/com/example/jobservice/job/service/JobService.java:427-445, 486-502`
4. **[Medium] `learning-service` phân trang trong RAM (gọi `getFilteredCandidates` 2 lần/request) & lỗ hổng Formula Injection khi xuất Excel**
   - Vị trí: `StaffUpskillingController.java:66-67, 118`; `StaffUpskillingServiceImpl.java:74-133`; `ExcelExportService.java:89-96`

*(Ghi chú: `assessment-service`, `evidence-service`, `audit-service` hiện mới chỉ có khung khởi tạo + `V1__init_*.sql`, chưa có controller/service nghiệp vụ).*

---

## 4. `ai_career_service/` & Hạ tầng (`infra/`, `docker-compose.prod.yml`)

### `ai_career_service` (Spring Boot)
1. **[Critical] Profile `dev` & `DevBearerAuthFilter` chạy luôn trong production**
   - Vị trí: `ai_career_service/src/main/resources/application.yml:17-18`; `DevBearerAuthFilter.java:22-24`; `docker-compose.prod.yml:308-344`
   - Nguyên nhân: `docker-compose.prod.yml` không set `SPRING_PROFILES_ACTIVE=prod` cho `ai-career-service`, khiến `DevBearerAuthFilter` đọc claim `sub`/`role` của JWT **mà không verify chữ ký**.
2. **[High] `GET /me/job-recommendations` trả `401` khi tắt `dev` profile**
   - Vị trí: `ai_career_service/src/main/java/com/example/ai_career_service/controller/AICareerController.java:31-46`
   - Nguyên nhân: Chỉ đọc `Principal` (sẽ là `null` khi không có `DevBearerAuthFilter`) thay vì đọc `X-User-Id`/`X-User-Role` như các controller khác.
3. **[High] Biến môi trường `AI_PROVIDER` bị Flyway `V5__ai_governance.sql` ghi đè**
   - Vị trí: `V5__ai_governance.sql:17-19`; `AiConfigService.java:51-53` (luôn ưu tiên bản ghi `mock` trong DB).
4. **[High] Tên model Gemini mặc định không hợp lệ (`gemini-3.8-flash`)**
   - Vị trí: `application.yml:41-42`, `AIProviderConfiguration.java:37`, `AiConfigService.java:34`, `docker-compose.prod.yml:327-328` (so với `gemini-2.0-flash` ở `.env.example:136`).
5. **[Medium]** `ConversationService.sendMessage` (`:171-176, 286-305`) lặp 2 lần tin nhắn user mới nhất trong prompt; `aiExecutor` chỉ có 5 thread nhưng dùng `.join()` + `Thread.sleep(15L)` khi stream (`CareerService.java:113-126`, `ConversationService.java:201-226`); `completeWithError` gọi sau `emitter.send` (`ConversationService.java:260-269`); tất cả `RestClient` thiếu timeout; `ddl-auto: update` bật cùng Flyway.

### `infra/` & `docker-compose.prod.yml`
1. **[High] `docker-compose.prod.yml` mâu thuẫn với script kiểm tra `validate-production-compose.ps1`**
   - Vị trí: `docker-compose.prod.yml:106-107, 254-276, 323-331, 358-363, 450-463`; `infra/tests/validate-production-compose.ps1:47-81, 129-146`
   - Nguyên nhân: Chứa `mailpit` (mở port `1025`, `8025`) và `notification-service` vốn bị script cấm; `AI_PROVIDER_API_KEY` đang để optional.
2. **[High] `infra/docker/frontend.prod.conf` thiếu block `location /me/`**
   - Vị trí: `infra/docker/frontend.prod.conf` (so với `infra/docker/frontend.conf:77-84`)
   - Tác động: Các request trực tiếp tới `/me/...` trên production bị Nginx trả về `index.html` thay vì proxy sang `api-gateway`.
3. **[Medium]** `prometheus.yml` scrape 3 service không có trong `docker-compose.prod.yml` (`evidence`, `assessment`, `audit`); `nginx-exporter` trong `infra/docker-compose.yml:479-485` thiếu `depends_on: frontend`; volume `shared-logs` không được mount.
4. **[Low]** `.env.example` khai báo trùng key (`JWT_SECRET`, `AI_*_API_KEY`, `SMTP_*`) và lệch tên DB (`ai_career_db` vs `ai_db`); `docker-build-recruitment/app.jar` là file build thừa trong repo.
