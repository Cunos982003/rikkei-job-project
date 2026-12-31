# Đặc Tả Bảo Mật Hệ Thống (Security Specification)

Tài liệu này tổng hợp toàn bộ cơ chế bảo mật đang được thực thi trong mã nguồn **Rikkei Jobs** ở tầng xác thực, phân quyền, giao tiếp nội bộ, bảo vệ dữ liệu cá nhân (PII), upload tệp và quản lý bí mật (Secrets).

---

## 1. Xác thực người dùng (Authentication)

### 1.1. JWT (`HS256`)
- Phát hành bởi `auth-service` và xác thực đồng nhất tại `api-gateway` cùng toàn bộ 10 backend service bằng cùng khóa `JWT_SECRET`.
- **Yêu cầu độ mạnh khóa ở production**: `JWT_SECRET` tối thiểu **32 byte** (khuyến nghị sinh bằng `openssl rand -hex 32`). Ở cấu hình `prod`, `JWT_ENFORCE_STRONG_SECRET` mặc định là **`true`**, khiến cả `auth-service` và `api-gateway` fail-fast khi phát hiện khóa rỗng, khóa dev mặc định hoặc ngắn hơn 32 byte.
- **Cô lập phạm vi Token (`Token Scope / Domain Separation`)**: Toàn bộ bộ giải mã JWT tại `api-gateway` và các backend microservice bắt buộc kiểm tra trường `exp`, từ chối `tokenUse != "access"` / `type != "access"` (chặn dùng `refresh`, `INTERVIEW_ROOM`, `INTERVIEW_RECORDING_STREAM` làm Bearer API token; `grafana-sso` chỉ hợp lệ trên `/api/v1/monitoring/**`) và chặn token `mustChangePassword = true` ở tất cả API nghiệp vụ (Frontend đồng thời chặn toàn bộ ProtectedRoute bằng `ForceChangePasswordModal`). Token phòng Meet và link recording được `InterviewRoomTokenService` ký tách biệt bằng `INTERVIEW_ROOM_JWT_SECRET` (hoặc khóa SHA-256 domain-separated).
- **Fail-closed khi thiếu `role` claim**: Các bộ giải mã JWT (như `UserContextHelper` ở `learning-service`, `JwtAuthenticationFilter` ở các service) bắt buộc từ chối (`403 Forbidden` / `401 Unauthorized`) nếu token thiếu hoặc rỗng trường `role`.
- **Tắt mật khẩu tự sinh mặc định của Spring Security**: Toàn bộ các service stateless JWT (`api-gateway`, `assessment`, `audit`, `evidence`, `job`, `notification`, `recruitment`, `ai_career_service`) đều cấu hình `@Bean UserDetailsService` fail-closed (`throw UsernameNotFoundException`), tuyệt đối không dùng tài khoản `user` + generated password mặc định.

### 1.2. Đăng nhập SSO & Tài khoản HR
- **SSO (Nội bộ: `CANDIDATE`, `MENTOR`, `STAFF`, `ADMIN`)**: dùng vé một lần từ LMS có hiệu lực tối đa **60 giây**, lưu bảng `used_sso_tickets` để chặn replay attack.
- **HR Account**:
  - Mật khẩu băm bằng **`BCryptPasswordEncoder`**, giới hạn tối đa **128 ký tự** trên DTO xác thực (`LoginRequest`, `ChangePasswordRequest`, `FirstTimePasswordRequest`, `ResetPasswordRequest`) để chống DoS chi phí băm.
  - Tự động trích xuất IP đăng nhập (`LoginHistoryService`) từ phải sang trái trên `X-Forwarded-For` (bỏ qua proxy tin cậy, chặn spoof đầu chuỗi), xoay vòng refresh token dùng một lần (fail-closed nếu Redis lỗi khi đang xoay vòng token), gắn `id`/`sid` cho cookie `grafana-sso`, và giữ nguyên header `X-Forwarded-Proto` từ TLS proxy ngoài qua Nginx (`$forwarded_proto`) để cookie `rikkei_refresh_token` bật cờ `Secure` trên HTTPS.
  - Bắt buộc đổi mật khẩu ở lần đăng nhập đầu tiên (`must_change_password`).
  - Khóa tài khoản **15 phút** sau **5 lần nhập sai** liên tiếp (`failed_attempts`, `locked_until`).
  - Liên kết quên mật khẩu lưu dạng băm trong `password_reset_tokens`, dùng một lần và hết hạn sau **30 phút**.

---

## 2. Phân quyền theo vai trò & Quyền sở hữu (RBAC + Ownership)

Hệ thống áp dụng **Defense-in-Depth**: Frontend route guard chỉ phục vụ trải nghiệm UI; mọi kiểm tra quyền thực sự đều nằm ở Backend API:

| Vai trò | Phạm vi quyền cốt lõi ở Backend |
|---|---|
| `CANDIDATE` | Chỉ sửa hồ sơ/CV/portfolio/consent của chính mình; tự phê duyệt/từ chối yêu cầu mở thông tin liên hệ gửi tới mình (`/api/v1/me/contact-requests/**`); ứng tuyển `PUBLIC` JD (bị chặn `403 PRIVATE_JOB_DIRECT_APPLY_FORBIDDEN` với `PRIVATE` JD); rút đơn; tự đánh giá; xem lộ trình học bù & dùng AI trên dữ liệu của chính mình |
| `HR` | Chỉ thao tác trên công ty/JD/đơn ứng tuyển thuộc doanh nghiệp của mình (`verifyHrOwnership`); không thấy Email/SĐT ứng viên khi tìm kiếm công khai cho đến khi ứng viên nộp đơn vào JD của mình hoặc chính ứng viên chấp thuận yêu cầu mở khóa |
| `MENTOR` | Chấm phiếu đánh giá & kỹ năng JD cho ứng viên thuộc phạm vi phân công; xem lộ trình học bù của thực tập sinh mình phụ trách (`JobServiceClient.isMentorAssignedToCandidate`) |
| `STAFF` | Duyệt hồ sơ công khai, duyệt JD (`PUBLIC` & `PRIVATE` IOC), ghép đợt thực tập IOC, theo dõi đào tạo bổ sung, giám sát (chỉ xem) lịch sử yêu cầu mở liên hệ và nhật ký truy cập PII |
| `ADMIN` | Toàn quyền cấu hình hệ thống (`system_settings`, `ai_config`), quản lý tài khoản, danh mục kỹ năng/trọng số/huy hiệu, xử lý báo sai & khiếu nại, xem audit log bất biến |

---

## 3. Bảo mật giao tiếp nội bộ & Hệ thống ngoài

| Kênh | Cơ chế xác thực | Chính sách khi thiếu/sai |
|---|---|---|
| **Service ↔ Service (`/internal/**`)** | Header `X-Internal-Service-Token` khớp `INTERNAL_SERVICE_TOKEN` (so sánh `MessageDigest.isEqual`) | **Fail-closed → `403 Forbidden`** (không có giá trị fallback hardcoded, không bypass bằng JWT user). Bao gồm `auth-service` (`/internal/settings/**`, `/internal/hr-accounts/*/lock|unlock`, `/internal/users/mentor-session` chỉ cấp vai trò `MENTOR`, `/internal/*/erasure` chặn xóa `ADMIN` hoạt động cuối cùng và ghi audit log) và endpoint erasure/IOC nội bộ ở các service. `api-gateway` từ chối mọi request ngoài đi vào `/**internal/**`, `**/actuator/**` và các route `swagger-ui`/`h2-console`. |
| **Backend ↔ LMS / Exam / PM / Mock** | Header `X-Service-Key` khớp `LMS_SERVICE_KEY` / `PM_SERVICE_KEY` (`api-gateway` chỉ forward `X-Service-Key` trên `POST /integrations/pm/evaluation-links`; `PM_SERVICE_KEY` tách độc lập, fail-closed nếu để trống; Frontend production không chứa `X-Service-Key`) | Trả `401 Unauthorized` |
| **Đổi liên kết đánh giá ngoài (`Evaluate`)** | `POST /api/v1/evaluate/exchange` (chỉ nhận `token` một lần trong JSON body, xóa cookie refresh phiên trước đó khi mở link) | Từ chối token hết hạn/đã sử dụng; tránh prefetch và rò rỉ token qua URL GET |
| **Metrics Prometheus (`/actuator/prometheus`)** | Chỉ cho phép nội bộ trực tiếp không qua proxy (`X-Forwarded-For` rỗng + IP nội bộ Docker/loopback) hoặc phiên `ROLE_ADMIN` | Trả `403 Forbidden` |
| **Client → Gateway (`X-User-Id`)** | `IdentityHeaderFilter` xóa header client gửi và ghi đè từ JWT đã xác minh | Chống giả mạo danh tính (Header Spoofing) |

---

## 4. Bảo vệ dữ liệu cá nhân (PII), Upload & Audit Log

1. **Consent công khai tức thì**: Hồ sơ mặc định riêng tư; chỉ xuất hiện với doanh nghiệp khi có cả `public_consent = true` và phê duyệt của `STAFF`. Thu hồi công khai có hiệu lực ngay tại thời điểm truy vấn (ngoại lệ: doanh nghiệp đã nhận đơn trước khi rút).
2. **Che PII trước khi gọi AI (`AiPiiMasker`)**: Tự động che Email, SĐT, mã học viên/CCCD trước khi gửi prompt ra LLM ngoài; không lưu dữ liệu nhạy cảm thô trong `ai_logs` và tự động dọn log sau `AI_LOG_RETENTION_DAYS=90`.
3. **Che PII trong Log hệ thống**: Các service dùng `PiiMaskingConverter` + `StructuredJsonLayout` (không in mật khẩu, token, thông tin liên hệ thô ra log Loki).
4. **Upload & Sở hữu tệp an toàn (`profile-service`, `job-service`, `recruitment-service`)**:
   - Giới hạn dung lượng mặc định (chứng chỉ ≤ `5 MB`, avatar ≤ `2 MB`; Admin có thể tùy chỉnh động trong khoảng `1 – 10 MB` qua `system_settings`: `profile.max_certificate_size_mb`, `profile.max_avatar_size_mb`, đồng bộ vào `profile-service` qua `UploadLimitSettingsClient`).
   - Kiểm tra phần mở rộng + **magic bytes/MIME thật**, chặn tuyệt đối `.svg`, `.html`, `.js` để chống Stored XSS.
   - Kiểm soát quyền sở hữu tệp (`FileOwnershipService`): ghi nhận người tải lên vào bảng `files`, chặn gán chéo URL `/api/v1/files/...` của người khác vào chứng chỉ/avatar/CV của mình và chỉ xóa tệp vật lý khi không còn tài khoản nào tham chiếu. `CVService` chỉ nạp avatar nội bộ (từ MinIO hoặc `/api/v1/files/`), không fetch URL `http(s)` bên ngoài để loại bỏ SSRF / DNS Rebinding; `profile-service` giới hạn CORS qua `APP_CORS_ALLOWED_ORIGINS`.
- **Cô lập dữ liệu tra cứu ứng viên IOC & Đồng bộ LMS (`job-service`, `learning-service`, `assessment-service`, `evidence-service`, `recruitment-service`)**:
   - Khi `ROLE_HR` gọi `/api/v1/internal-proposals/candidates/lookup` hoặc `/eligibility`, hệ thống ẩn email, lý do kỷ luật và đơn vị thực tập khác — chỉ trả về tên, lớp và cờ `eligible = true/false`.
   - `evidence-service` tra cứu hạn chế kỷ luật ứng viên từ `job-service` (`findRestrictedPrivateJobIdsForHr`) theo cơ chế **fail-closed** (`503 SERVICE_UNAVAILABLE` nếu thiếu token nội bộ hoặc `job-service` lỗi, tránh bỏ sót chế tài kỷ luật).
   - `learning-service` kiểm tra ánh xạ hợp lệ trong `skill_course_mappings` và bỏ qua đồng bộ nếu LMS chưa có điểm thật; `assessment-service` ghi nhận `SkillEvidence` cho đúng học viên qua `recordLmsEvidenceAndRecompute` mà không chèn vào bảng cấu hình toàn cục `skill_mappings`.
   - `coturn` (`4.6-alpine`, chặn loopback peer theo mặc định) áp dụng xác thực bắt buộc `INTERVIEW_TURN_CREDENTIAL` (`${...?...}`), `--no-multicast-peers` và `--denied-peer-ip` cho loopback/RFC1918/link-local/ULA.
   - **WebSocket & Upload video phỏng vấn (`recruitment-service`)**: `WebSocketConfig` giới hạn origin theo `APP_CORS_ALLOWED_ORIGINS` (không dùng wildcard `*`); `InterviewRoomHandshakeInterceptor` kiểm tra JWT + từ chối kết nối lại nếu JD đã `CLOSED`/`EXPIRED` (`409 Conflict`). `InterviewRecordingService` kiểm tra giới hạn segment/dung lượng (`MAX_SEGMENT_INDEX=2000`, `200 MB`/segment, tối đa `2 GB`/buổi), xác thực chữ ký EBML (`0x1A 0x45 0xDF 0xA3`) ở `segmentIndex=0` và khóa `ffprobe`/`ffmpeg` bằng `-protocol_whitelist file` + `-f matroska,webm` để chặn SSRF/demuxer confusion.
5. **Audit Log bất biến**: `audit_logs` và `edit_history` (`audit_db`) ghi theo cơ chế append-only (không cung cấp API sửa/xóa kể cả với `ADMIN`).
6. **Xóa & ẩn danh dữ liệu theo GDPR (`DELETE /api/v1/profiles/me/erasure`)**: `profile-service` điều phối xóa/ẩn danh xuyên toàn bộ 10 service lưu dữ liệu qua chuẩn idempotent `DELETE <internal-prefix>/{userId}/erasure` (`X-Internal-Service-Token`). Thứ tự bắt buộc: gọi `auth-service` trước để khóa tài khoản + thu hồi toàn bộ JWT/refresh token trên Redis (ngăn request đồng thời tự tạo lại hồ sơ), xóa toàn bộ bảng (`candidate_profiles`, `sync_runs`, `contact_requests` theo `user_id`/`hr_id`) và tệp cục bộ (kể cả đường dẫn trong bảng `files`) tại `profile_db` kèm ghi nhận hàng đợi outbox `gdpr_erasure_jobs`, sau đó fan-out tới 8 service còn lại (`assessment`, `evidence`, `learning`, `job`, `recruitment` — kèm xóa tệp vật lý CV snapshot/recording `.mp4`/`.webm` sau commit, `ai_career` — kèm xóa `ai_practice_usage` & cache, `notification`, `audit` — giữ bản ghi bất biến và xóa cache danh tính); không gửi thông báo in-app mới cho tài khoản vừa xóa, trả `502` nếu có service downstream lỗi và tự động retry nền qua `GdprErasureOutboxService`.
7. **Kiểm soát mở liên hệ PII 3 trạng thái do Ứng viên tự duyệt & Cooldown chống spam (`profile-service`)**: HR chỉ được xem Email & SĐT ứng viên khi ứng viên đã nộp đơn vào công ty (`APPLICATION`) hoặc yêu cầu mở liên hệ được **chính ứng viên** chấp thuận qua `/api/v1/me/contact-requests/{id}/approve|reject` (`APPROVED_REQUEST`, kiểm tra ownership `candidateId == request.userId` và chỉ mở khóa cho đúng tài khoản `hrId` đã gửi yêu cầu — không chia sẻ sang HR khác kể cả cùng doanh nghiệp). Từ chối gửi yêu cầu khi hồ sơ đang `PRIVATE`, khóa trùng `PENDING` theo cặp `(hr_id, user_id)` bằng partial unique index + `@Version` (`V28`), áp dụng thời gian chờ (`profile.contact_request_cooldown_days`, mặc định `1` ngày/lần, Admin tùy chỉnh `0 – 30` ngày qua `system_settings`) sau khi bị từ chối, và trả cờ `contactAccessStatus` (`LOCKED` / `PENDING` / `UNLOCKED`). `STAFF`/`ADMIN` giữ quyền giám sát chỉ xem (`GET /api/v1/staff/contact-requests`, `GET /api/v1/staff/contact-access-logs`), đồng thời chính ứng viên kiểm soát được lượt mở xem tại `GET /api/v1/me/contact-access-logs`.

---

## 5. Quản lý Secrets & Cấu hình Production

- **Tuyệt đối không commit** `.env`, `.env.prod`, khóa API hay mật khẩu vào Git.
- Toàn bộ biến bắt buộc ở production (`POSTGRES_PASSWORD`, `POSTGRES_EXPORTER_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `LMS_SERVICE_KEY`, `TURN_PASSWORD`...) được khai báo cú pháp fail-fast `${VAR:?Set VAR in .env.prod}` trong [docker-compose.prod.yml](../../docker-compose.prod.yml).
- Nginx production ([frontend.prod.conf](../../infra/docker/frontend.prod.conf)) bật `server_tokens off`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `X-Frame-Options: SAMEORIGIN` và `CSP: frame-ancestors 'self'` (hỗ trợ nhúng Grafana cùng origin).
- Production tắt Swagger/OpenAPI công khai (`SPRINGDOC_API_DOCS_ENABLED=false`, `SPRINGDOC_SWAGGER_UI_ENABLED=false`) và đặt `management.endpoint.health.show-details=never`.

---

## 6. Bảo mật Phía Client (Frontend SPA)

- **Chống XSS qua URL & `data:` URI**: Mọi URL bên ngoài (`toSafeExternalUrl`), đường dẫn chứng chỉ/tệp (`toSafeFileOrExternalUrl`), liên kết phòng phỏng vấn (`resolveMeetRoomHref`) và media URL (`resolveAssetUrl`) đều lọc bỏ scheme nguy hiểm (`javascript:`, `vbscript:`, `data:text/html`, `data:image/svg+xml`), ký tự điều khiển và protocol-relative (`//`). Mọi liên kết mở tab mới đều gắn `rel="noopener noreferrer"`.
- **Bảo vệ Token trên URL**: Các trang công khai nhận `?token=` qua query string (`ResetPasswordPage`, `InterviewConfirmationPage`) lưu token vào React state rồi xóa ngay `?token=` khỏi `window.history` bằng `stripSensitiveQueryParam` để tránh rò rỉ qua `Referer` hoặc lịch sử trình duyệt.
- **Chống CSV Formula Injection**: Toàn bộ thao tác xuất CSV (`RecruitmentBoardPage`, `StaffContactAccessLogsPage`) chuẩn hóa qua `escapeCsvCell` (thêm tiền tố `'` với ô bắt đầu bằng `=`, `+`, `-`, `@`, `\t`, `\r` và escape dấu `"` theo RFC 4180).
- **Đồng bộ phiên & Refresh Token trên raw `fetch`**: Stream SSE AI chat (`careerChat.api.ts`) và tải video ghi hình (`interviews.api.ts`) đi qua `fetchWithAuthRetry` (đính kèm `credentials: "include"` và tự refresh token 1 lần khi gặp `401`).
- **Khóa UI chỉ đọc cho JD `CLOSED` / `EXPIRED`**: Các màn hình chỉnh sửa JD, chi tiết ứng viên, phòng phỏng vấn Rikkei Meet, bảng Kanban và kênh trao đổi đề xuất đồng bộ khóa thao tác thay đổi khi tin tuyển dụng ở trạng thái `CLOSED` hoặc `EXPIRED` (bổ trợ cho ràng buộc ở Backend).
