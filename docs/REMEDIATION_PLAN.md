# Phương Án Tối Ưu Khắc Phục Lỗi Toàn Dự Án (`rikkei-job-project`)

> Tài liệu tham chiếu: [PROJECT_AUDIT_REPORT.md](./PROJECT_AUDIT_REPORT.md)  
> Nguyên tắc triển khai: **Khắc phục theo 5 giai đoạn từ nền tảng đến tối ưu**, ưu tiên thông build → vá lỗ hổng bảo mật/dữ liệu → sửa routing/infra → ổn định luồng phỏng vấn/ghi hình → tối ưu hiệu năng. Mỗi giai đoạn đều có tiêu chí kiểm chứng độc lập để không gây regression chéo.  
> **Ràng buộc phạm vi:** Không chỉnh sửa các phần liên quan đến CV (`InternalCvDraftController`, link xem CV snapshot trong `InterviewRoomPage`, các file/migration CV ở `profile-service` như `V9__hs04_cv_schema_update.sql`).

---

## Giai đoạn 1: Khôi phục Build & Chuẩn hóa Schema/Flyway (Ưu tiên cao nhất)
**Mục tiêu:** Đảm bảo toàn bộ `frontend` build sạch và các service backend khởi động ổn định trên database sạch lẫn database hiện có.

1. **Sửa lỗi TypeScript build ở Frontend**
   - Đồng bộ interface `UseInterviewRecorderParams` và giá trị trả về của `useInterviewRecorder` với `InterviewRoomPage.tsx`:
     - Hỗ trợ nhận `chatMessages`, `selfPeerId` (nếu ghi hình kèm khung chat) và chuẩn hóa API kết thúc ghi (`stopAndFinalize` hoặc thống nhất dùng `finalizeAndMerge`).
   - **Kiểm chứng:** `npx tsc -b --noEmit` và `npm run build` đạt `0 errors`.

2. **Chuẩn hóa Flyway & Hibernate**
   - **`job-service`**:
     - Kiểm tra trạng thái DB hiện tại: nếu `V14__seed_jobs.sql` và `V15__seed_job_skills.sql` chỉ dùng cho dữ liệu mẫu dev, sửa lại đúng cột của `V4__create_jobs_and_job_skills.sql` (hoặc chuyển sang dữ liệu seed dev có điều kiện / migration mới nếu DB dùng chung đã chạy).
   - **Xử lý `ddl-auto` & `flyway.repair()`**:
     - Gỡ bỏ `flyway.repair()` tự động khi khởi động ở `job-service` (`FlywayConfig.java`) và `notification-service` (`FlywayConfig.java`) để không che giấu lỗi migration.
     - Đặt `spring.jpa.hibernate.ddl-auto: validate` (tối thiểu ở profile `prod`, khuyến nghị cho mọi service đã bật Flyway như `auth-service`, `notification-service`, `profile-service`, `learning-service`, `ai_career_service`).
   - **Dọn trùng lặp migration an toàn**: Không sửa/xóa migration đã chạy trên DB dùng chung; với index trùng (`recruitment-service`, `job-service`, `notification-service`), ghi nhận và bổ sung migration mới nếu cần chuẩn hóa thêm (giữ nguyên các migration CV của `profile-service`).

---

## Giai đoạn 2: Vá Lỗ Hổng Bảo Mật, Auth & Cô Lập Tenant
**Mục tiêu:** Loại bỏ hoàn toàn nguy cơ lộ credentials, giả mạo danh tính qua header, IDOR giữa các công ty/ứng viên và chạy filter `dev` trên production.

1. **Loại bỏ Secrets & cấu hình Dev bị lộ**
   - Xóa Gmail App Password thật và `mail.smtp.ssl.trust: "*"` khỏi `auth-service` và `profile-service` `application.yaml`; đọc hoàn toàn từ biến môi trường (`SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`).
   - Bổ sung `SPRING_PROFILES_ACTIVE=prod` cho `ai-career-service` trong `docker-compose.prod.yml` để tắt `DevBearerAuthFilter`.
   - Sửa `AICareerController.getRecommendations` đọc `X-User-Id` / `X-User-Role` (kèm kiểm tra role `CANDIDATE`) giống các controller khác của `ai_career_service` thay vì phụ thuộc `Principal` của `dev` filter.
   - Bỏ fallback secret yếu (`dev-key`, `pm-service-key`, `jwt.secret` mặc định, DB password `123`) ở profile `prod`; sửa `JwtTokenProvider` (`auth-service`) fail-fast nếu secret < 32 bytes.

2. **Chặn giả mạo Header & Bảo vệ Internal APIs**
   - **`api-gateway`**: Chặn truy cập từ bên ngoài tới mọi đường dẫn `/api/v1/**/internal/**` (chỉ cho phép gọi nội bộ trong mạng Docker/service-to-service); đồng bộ rule `/api/v1/files/**` với `profile-service`.
   - **`profile-service`**:
     - Trong `JwtAuthenticationFilter`, bỏ fallback tin `X-User-Id` / `X-User-Role` khi JWT thiếu hoặc không hợp lệ.
     - Trong `SecurityConfig`, giới hạn `/api/v1/candidates/**` chỉ `.permitAll()` cho `HttpMethod.GET` (hoặc yêu cầu auth cho toàn bộ thao tác ghi).
     - Bảo vệ `InternalEvidenceController`, `InternalSkillScoreController` bằng `X-Internal-Service-Token` (so sánh constant-time bằng `MessageDigest.isEqual`) — giữ nguyên phần CV (`InternalCvDraftController`).
     - Sửa `ContactController.getCompanyIdForHr(...)`: lấy `companyId` thực tế của HR thay vì hardcode `00000000-0000-0000-0000-000000000001`.
   - **`notification-service` & `learning-service`**:
     - Bổ sung xác thực JWT / Gateway trust (hoặc `SecurityFilterChain`), xóa fallback `"cand-001"` trong `NotificationController`, bảo vệ `/internal/send` bằng service token và `/api/v1/staff/**` bằng `@PreAuthorize("hasAnyRole('STAFF','ADMIN')")`.

3. **Siết chặt `auth-service`**
   - **`SsoService`**: Không tự động liên kết/ghi đè `role` của tài khoản nội bộ theo `email` và không tự mở khóa tài khoản đang bị `LOCKED`; kiểm tra `issuedAt` không ở tương lai và validate `email`/`fullName` non-blank.
   - **`HrAuthService`**: Trong `firstTimePassword`, bắt buộc `user.isMustChangePassword() == true`; đồng thời bổ sung filter/interceptor chặn user có `mustChangePassword == true` gọi các API nghiệp vụ khác trước khi đổi mật khẩu.
   - **`LmsClient`**: Bắt đúng `ResourceAccessException` trước khi bọc `SsoException` để vòng retry hoạt động thực tế.

---

## Giai đoạn 3: Sửa Routing, Infra & Cấu Hình Production
**Mục tiêu:** Đảm bảo mọi API đi qua Gateway/Nginx đúng service đích và cấu hình Docker/Prometheus khớp 100% với script kiểm tra.

1. **Routing Gateway & Nginx**
   - `api-gateway/application.yaml`: Đặt `order: -1` (hoặc đưa lên trước route `profile`) cho route `learning` (`/me/target`, `/me/gap-analysis`, `/me/course-suggestions`, `/me/enrollments/**`, `/me/learning-path/**`); xóa route `job-jobs` bị trùng.
   - `infra/docker/frontend.prod.conf`: Bổ sung block `location /me/` proxy sang `http://api-gateway:8080/me/` (tương đồng với `frontend.conf`).

2. **Đồng bộ `docker-compose.prod.yml`, `prometheus.yml` & `ai_career_service`**
   - Rà soát `docker-compose.prod.yml` theo `infra/tests/validate-production-compose.ps1` (quyết định rõ có giữ `notification-service`/`mailpit` hay tách profile, đặt `AI_PROVIDER_API_KEY` đúng chuẩn bắt buộc nếu script yêu cầu).
   - Cập nhật `prometheus.yml` bỏ các scrape target chưa triển khai (`evidence`, `assessment`, `audit`) hoặc tách sang profile tương ứng; sửa `nginx-exporter` dependency và dọn key trùng trong `.env.example`.
   - Sửa model Gemini mặc định từ `gemini-3.8-flash` sang `gemini-2.0-flash` và sửa `AiConfigService` để không bị seed `mock` vô hiệu hóa cấu hình env khi mới triển khai.

---

## Giai đoạn 4: Ổn Định Luồng Phỏng Vấn Trực Tuyến, Ghi Hình & WebRTC
**Mục tiêu:** Xử lý triệt để các lỗi mất đoạn ghi, lệch tiếng/hình, race condition khi kết thúc phòng và rớt kết nối WebRTC.

1. **Backend `InterviewRecordingService` (`recruitment-service`)**
   - Dùng lock theo `scheduleId` (`ConcurrentHashMap<UUID, ReentrantLock>`) + kiểm tra trạng thái `PROCESSING` để ngăn `finalizeRecording` và `autoFinalizeAbandonedRecordings` chạy song song trên cùng file `.mp4`.
   - Khi dọn sau merge, chỉ xóa đúng danh sách file segment đã xử lý (`snapshot`) thay vì xóa cả `tmpDir` (tránh xóa nhầm segment mới đang upload).
   - Tách phần cập nhật DB (`interview_recordings` + `interview_schedules`) vào method `@Transactional` riêng sau khi FFmpeg chạy xong.
   - Chuẩn hóa `runFfmpegMerge` cho cả trường hợp `segments.size() == 1` (`fps=25`, `format=yuv420p`, `aresample=async=1`) và `segments.size() > 1` (kiểm tra `hasAudioStream`, chèn `anullsrc` nếu thiếu audio, giới hạn đọc log FFmpeg); trả `416` khi `Range` header không hợp lệ.

2. **Frontend Ghi Hình & WebRTC (`useInterviewRecorder`, `useInterviewWebRtcRoom`, `InterviewRoomPage`)**
   - **Ghi hình**:
     - Tách vòng đời quay và upload: upload segment theo hàng đợi nền (background queue) thay vì chờ upload xong mới `startRecording()` lại khi auto-rotate; bỏ giới hạn xóa mất đoạn `< 4096` bytes khi dừng chủ động; gắn `rec.onerror` để không treo Promise; đảm bảo `appendLiveChunk` hoàn tất trước khi `clearLiveChunks`; stop `canvasStream` tracks trong `cleanupMixer`.
   - **WebRTC**:
     - Áp dụng mô hình *polite peer* để xử lý offer collision (glare) và xếp hàng đợi renegotiation nếu `signalingState !== "stable"`.
     - Cập nhật lại `remotePeers` info khi `PEER_JOINED` đến sau `OFFER`; bọc `try/catch` trong `stopScreenTrackOnly`; bổ sung cơ chế reconnect WebSocket khi rớt mạng tạm thời.
   - **UI Phòng phỏng vấn (`InterviewRoomPage`)**:
     - Dùng ref đánh dấu `dirty` cho form đánh giá để query refetch nền không ghi đè dữ liệu HR đang gõ; đồng bộ `queryKey` invalidation (`["companyInterviews"]`, `["companyInterviewHistory"]`) — giữ nguyên phần link xem CV snapshot.

3. **Signaling & Đặt lịch (`InterviewRoomSignalingHandler`, `InterviewScheduleService`)**
   - Di chuyển `rooms.remove(scheduleId, room)` vào bên trong khối `synchronized (room)` và đưa truy vấn DB `hydrateRoomState` ra ngoài `computeIfAbsent`.
   - Reset `recordingActive = false` khi `handleEndRoom`.
   - Thêm `@Lock(LockModeType.PESSIMISTIC_WRITE)` trong `pickSlot` để chống double-booking; bổ sung fallback `jobServiceClient` khi `company_id == null` trong `getRoomAccess`/`completeInterview`.

---

## Giai đoạn 5: Tối Ưu Hiệu Năng, Chống Treo & Dọn Dẹp Code
**Mục tiêu:** Tăng khả năng chịu tải đồng thời, loại bỏ N+1 queries và cải thiện trải nghiệm người dùng.

1. **`ai_career_service`**:
   - Nâng cấp `aiExecutor` sang `ThreadPoolTaskExecutor` có queue/timeout rõ ràng; bỏ `Thread.sleep(15L)` giữ thread trong `streamMessage`; sửa lỗi lặp tin nhắn user cuối trong `ConversationService.sendMessage`; không gọi `completeWithError` sau khi đã gửi SSE event; cấu hình `connectTimeout`/`readTimeout` cho toàn bộ `RestClient`.
2. **`job-service` & `learning-service`**:
   - Khắc phục N+1 queries trong `JobService.getHrJobs` / `listStaffJobs` bằng batch query (`findByJobIdIn`, `findAllById`).
   - Đẩy lọc và phân trang `StaffUpskillingServiceImpl` xuống tầng DB (`Pageable`/`Specification`) thay vì load toàn bộ bảng vào RAM.
   - Neutralize ký tự đầu `=`, `+`, `-`, `@` trong `ExcelExportService` để chống Formula Injection.
3. **Frontend Auth & DX**:
   - Điều chỉnh interceptor `401` trong `src/api/client.ts` (tránh `sessionStorage.clear()` và logout hàng loạt khi chỉ một request phụ hoặc token hết hạn cần refresh); xử lý trạng thái `isAuthenticated && !user` trong `ProtectedRoute`; xử lý `28` cảnh báo `oxlint` và xóa artifact thừa `docker-build-recruitment/app.jar`.

---

## Thứ tự thực hiện đề xuất
1. **Bước 1 (Giai đoạn 1):** Sửa lỗi TypeScript build Frontend + chuẩn hóa Flyway/Hibernate.
2. **Bước 2 (Giai đoạn 2 + 3):** Vá toàn bộ lỗ hổng bảo mật/auth/tenant + sửa routing `/me/` và cấu hình Docker/Env.
3. **Bước 3 (Giai đoạn 4):** Fix triệt để luồng ghi hình (FFmpeg + lock + recorder queue) và WebRTC/InterviewRoom.
4. **Bước 4 (Giai đoạn 5):** Tối ưu hiệu năng (`RestClient` timeout, N+1, phân trang DB, Excel export, auth interceptor).
