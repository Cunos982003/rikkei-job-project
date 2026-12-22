# Tổng Hợp Inter-Service Communication Flow & Data Flow

Tài liệu tổng hợp toàn bộ cơ chế giao tiếp liên dịch vụ (**Inter-Service Communication Flow**) và luồng dữ liệu nghiệp vụ xuyên dịch vụ (**Inter-Service Data Flow**) của hệ thống **Rikkei Jobs** (11 microservice Java Spring Boot + dịch vụ hỗ trợ), đối chiếu trực tiếp từ mã nguồn thực tế.

> **Tài liệu liên quan:**
> - Đặc tả quy chuẩn giao tiếp: [service-communication.md](specs/service-communication.md)
> - Đặc tả API Gateway: [api-gateway-specification.md](specs/api-gateway-specification.md)
> - Mô tả Database-per-Service: [DATABASE.md](DATABASE.md)
> - Đặc tả tích hợp AI: [ai-integration-specification.md](specs/ai-integration-specification.md)

---

## 1. Bản đồ Dịch vụ & Giao thức Giao tiếp

### 1.1. Danh sách 11 Microservice & Thành phần Hạ tầng

| STT | Service / Thành phần | Cổng mặc định | Database / Lưu trữ | Vai trò chính trong luồng dữ liệu |
|---:|---|---:|---|---|
| 1 | `api-gateway` | `8080` | Redis (rate limit, cache bảo trì) | Cửa ngõ định tuyến duy nhất, xác thực JWT, strip/inject header danh tính & trace |
| 2 | `auth-service` | `8081` | `auth_db` + Redis | Đăng nhập, SSO LMS, JWT, quản lý tài khoản/HR/Mentor/Staff, lock user, system settings |
| 3 | `profile-service` | `8082` | `profile_db` + S3/LocalStorage | Hồ sơ ứng viên, CV PDF/snapshot, portfolio, mở khóa liên hệ, lịch sử thực tập IOC, đồng bộ ngoài, GDPR erasure |
| 4 | `evidence-service` | `8083` | `evidence_db` | Báo sai bằng chứng kỹ năng & đơn khiếu nại/báo cáo vi phạm thực tập |
| 5 | `assessment-service` | `8084` | `assessment_db` | Danh mục kỹ năng, trọng số, bằng chứng điểm (`LMS/EXAM/IOC/MENTOR/SELF`), đánh giá Mentor, tự đánh giá, huy hiệu |
| 6 | `job-service` | `8085` | `job_db` | Công ty, JD Public & Private IOC, đề xuất nội bộ (`internal_proposals`), danh sách ứng viên ghi danh IOC, Match Score, tìm ứng viên, lưu việc & lời mời |
| 7 | `recruitment-service` | `8086` | `recruitment_db` | Quy trình ứng tuyển (`SUBMITTED → HIRED`), lịch & phòng phỏng vấn WebRTC, ghi hình, Offer, Batch/Placement IOC, link đánh giá PM, Admin Dashboard stats |
| 8 | `notification-service` | `8087` | `notification_db` | Thông báo in-app (idempotent), đẩy realtime qua **SSE**, template email, gửi mail SMTP, thông báo toàn hệ thống |
| 9 | `audit-service` | `8088` | `audit_db` | Nhật ký thao tác bất biến (`audit_logs`) & lịch sử thay đổi (`edit_history`), tổng hợp & xuất báo cáo |
| 10 | `learning-service` | `8089` | `learning_db` | Mục tiêu nghề nghiệp, Skill Gap Analysis, gợi ý khóa học LMS, ghi danh LMS & đồng bộ tiến độ/chứng chỉ |
| 11 | `ai-career-service` | `8090` | `ai_db` | Gợi ý việc làm AI, chatbot Rikkei Buddy (SSE), AI viết nháp CV, luyện phỏng vấn theo JD, che PII, quản trị quota/log AI |
| — | `mock-api` (dev/demo) | `9000` | JSON fixtures | Giả lập hệ thống ngoài: **LMS**, **Khảo thí (Exam)**, **PM**, **Rikkei Meet** |

### 1.2. Kênh & Giao thức truyền thông

| Kênh giao tiếp | Công nghệ thực tế | Mục đích & Đặc điểm |
|---|---|---|
| **Browser ↔ Nginx ↔ Gateway** | HTTP/1.1 REST (`ApiResponse<T>`) | Toàn bộ API nghiệp vụ từ Frontend SPA đi qua Nginx (`/api/`, `/me/`, `/ai-career/`) vào `api-gateway` |
| **Realtime Notification** | **SSE** (`SseEmitter`) | `GET /api/v1/notifications/stream` (`notification-service`) giữ kết nối stream + heartbeat `keepalive` |
| **AI Chat Streaming** | **SSE** (`SseEmitter`) | `POST /me/conversations/{id}/messages/stream` (`ai-career-service`), chunk phản hồi theo sự kiện `user_message` / `delta` / `done` |
| **Interview Room Signaling** | **WebSocket** + WebRTC | `/ws/interviews` (`recruitment-service`: `InterviewRoomSignalingHandler`), truyền SDP/ICE/waiting-room/recording state |
| **Service ↔ Service (nội bộ)** | HTTP/1.1 REST đồng bộ (`RestClient`) | Không dùng Kafka/RabbitMQ; mọi đồng bộ nội bộ chạy qua `RestClient` kèm timeout ngắn (`2s–5s`) và `afterCommit` async cho side-effect |
| **Tích hợp ngoài** | HTTP/1.1 REST + SMTP | Gọi LMS / Khảo thí / PM / Meet (`X-Service-Key`), gọi Gemini / OpenAI / Claude API, gửi Email (`JavaMailSender` / SMTP) |

### 1.3. Chuỗi Filter Bảo mật & Lan truyền Ngữ cảnh

```mermaid
flowchart LR
    SPA["Frontend SPA"] --> NGX["Nginx Reverse Proxy"]
    NGX -->|"/api/**, /me/**, /ai-career/**"| GW["api-gateway (:8080)"]
    NGX -->|"/ws/interviews"| REC_WS["recruitment-service (:8086) WebSocket"]
    GW --> F1["TraceCorrelationFilter (traceId, spanId)"]
    F1 --> F2["MaintenanceModeFilter (Redis/Auth flag)"]
    F2 --> F3["RateLimitFilter (Redis: 300/m general, 20/m auth)"]
    F3 --> F4["JwtAuthenticationFilter (Verify HS256 JWT)"]
    F4 --> F5["IdentityHeaderFilter (Strip & Inject X-User-Id/Role/CompanyId)"]
    F5 -->|"Forward JWT + Traceparent"| SVC["Microservice đích"]
    SVC -->|"RestClient + TracingClientHttpRequestInterceptor"| INT["Internal Endpoint (/internal/**)"]
```

- **`X-Internal-Service-Token` (Fail-Closed)**: Mọi endpoint nội bộ (`/internal/**` hoặc `/api/v1/*/internal/**`) so sánh hằng thời gian `MessageDigest.isEqual` với `INTERNAL_SERVICE_TOKEN`. Thiếu hoặc rỗng cấu hình → trả `403 Forbidden`. `IdentityHeaderFilter` tại Gateway luôn xóa `X-Internal-Service-Token` nếu request đến từ ngoài.
- **`Authorization` Forwarding**: Khi một service gọi service khác để đọc tài nguyên có kiểm tra quyền sở hữu (như `recruitment-service` hoặc `learning-service` gọi `job-service` đọc **Private JD**, `job-service` gọi `recruitment-service` `/api/v1/me/recruitments`, `ai-career-service` gọi `profile-service` đọc CV), client nội bộ phải forward `Authorization: Bearer <JWT>`.
- **`X-Service-Key`**: Dùng cho tích hợp ngoài (LMS/Exam/PM/Meet hoặc PM gọi `POST /integrations/pm/evaluation-links` xuyên qua Gateway) và một số endpoint đồng bộ nội bộ như `mark-stale`.
- **Distributed Tracing**: Mọi `RestClient` nội bộ gắn `TracingClientHttpRequestInterceptor` để lan truyền `X-Correlation-Id`, W3C `traceparent`, `X-User-Id`, `X-User-Role` về Grafana Tempo & Loki.

---

## 2. Sơ đồ Tổng thể Giao tiếp Liên Dịch vụ (Topology)

```mermaid
flowchart LR
    GW["api-gateway :8080"] --> AUTH["auth-service :8081"]
    GW --> PROF["profile-service :8082"]
    GW --> EVID["evidence-service :8083"]
    GW --> ASSESS["assessment-service :8084"]
    GW --> JOB["job-service :8085"]
    GW --> REC["recruitment-service :8086"]
    GW --> NOTI["notification-service :8087"]
    GW --> AUDIT["audit-service :8088"]
    GW --> LEARN["learning-service :8089"]
    GW --> AI["ai-career-service :8090"]

    AUTH -->|"force-private"| PROF
    AUTH -->|"SSO verify"| MOCK["External / Mock :9000 (LMS, Exam, PM, Meet)"]

    PROF -->|"recompute, skills, self-skills, erasure"| ASSESS
    PROF -->|"company names, mark-stale"| JOB
    PROF -->|"applications check-batch"| REC
    PROF -->|"mentor candidates"| LEARN
    PROF -->|"evidences erasure"| EVID
    PROF -->|"users, reviewers, hr, settings"| AUTH
    PROF -->|"erasure fan-out (all 9)"| AI
    PROF -->|"LMS/Exam/PM pull"| MOCK

    ASSESS -->|"candidates, internships, visibility"| PROF
    ASSESS -->|"enrolled candidates, skills, mark-stale"| JOB
    ASSESS -->|"mentor-rounds, placements"| REC
    ASSESS -->|"target position"| LEARN
    ASSESS -->|"users, mentors"| AUTH

    EVID -->|"evidence lock/resolve"| ASSESS
    EVID -->|"close JD, lock company, complaint saga"| JOB
    EVID -->|"users, mentors, lock user"| AUTH

    JOB -->|"public candidates, batch profiles"| PROF
    JOB -->|"skills catalog & scores"| ASSESS
    JOB -->|"ioc-enroll, unenroll, release, batches, applied"| REC
    JOB -->|"hr accounts, mentors, reviewers"| AUTH

    REC -->|"CV PDF, batch names, courses"| PROF
    REC -->|"JD detail, job views, admin stats"| JOB
    REC -->|"AI match-score, AI stats"| AI
    REC -->|"users, hr, stats"| AUTH
    REC -->|"PM batches, Meet rooms"| MOCK

    LEARN -->|"user/lmsUserId"| AUTH
    LEARN -->|"skills & sync lms-evidence"| ASSESS
    LEARN -->|"candidates/search"| PROF
    LEARN -->|"JD & mentor JDs"| JOB
    LEARN -->|"courses & enrollments"| MOCK

    AI -->|"CV snapshot, apply-draft, profile"| PROF
    AI -->|"skills"| ASSESS
    AI -->|"jobs list, job match"| JOB
    AI -->|"admins"| AUTH
    AI -->|"HTTPS"| LLM["LLM APIs (Gemini / OpenAI / Claude)"]

    AUTH -->|"send / render"| NOTI
    PROF -->|"send / render"| NOTI
    ASSESS -->|"send / render"| NOTI
    EVID -->|"send / render"| NOTI
    JOB -->|"send / render"| NOTI
    REC -->|"send / render"| NOTI
    LEARN -->|"send / render"| NOTI
    AI -->|"send / render"| NOTI

    AUTH -->|"logs"| AUDIT
    PROF -->|"logs"| AUDIT
    ASSESS -->|"logs"| AUDIT
    EVID -->|"events"| AUDIT
    JOB -->|"logs"| AUDIT
    REC -->|"logs"| AUDIT
    NOTI -->|"logs"| AUDIT

    NOTI -->|"user/role lookup"| AUTH
    AUDIT -->|"user/role lookup"| AUTH
```

---

## 3. Ma trận Chi tiết Các Kênh Gọi Nội bộ (Outbound → Inbound)

### 3.1. `auth-service` (`:8081`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `LmsClient` | External / `mock-api :9000` | `POST /lms/sso/verify` (hoặc `app.lms.verify-endpoint`) | Xác thực vé/token LMS SSO, ánh xạ `lmsUserId` & email |
| `ProfileVisibilityClient` | `profile-service :8082` | `POST /api/v1/profiles/internal/{userId}/force-private` | Sau commit khóa user hoặc đổi role rời `CANDIDATE`: ép hồ sơ về `PRIVATE` |
| `InAppNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Gửi thông báo in-app (ví dụ tài khoản, bảo mật) |
| `NotificationTemplateClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/email-templates/{code}/render` | Render mẫu email động (xác thực/đặt lại mật khẩu/tài khoản HR) |
| `AuditLogClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi nhận sự kiện đăng nhập, khóa/mở khóa, đổi vai trò, cài đặt hệ thống |

### 3.2. `profile-service` (`:8082`)

| Client Class / Service | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `AuthClient` | `auth-service :8081` | `GET /api/v1/auth/internal/users/{userId}`, `/reviewers`, `/hr-accounts` | Lấy thông tin user, danh sách Staff reviewer, tài khoản HR |
| `UploadLimitSettingsClient` | `auth-service :8081` | `GET /api/v1/auth/internal/settings/{key}` | Đọc cấu hình giới hạn dung lượng file upload từ admin settings |
| `ExternalMockClient` & `LmsClient` | External / `mock-api :9000` | `GET /lms/students/{userId}`, `/lms/students/{id}/results`, `/exam/students/{id}/results`, `/pm/students/{id}/internships` | Kéo kết quả học LMS, điểm Khảo thí và đánh giá dự án PM về `external_records` |
| `AssessmentServiceClient` | `assessment-service :8084` | `GET /api/v1/profiles/internal/{userId}/latest-mentor-comment`, `/pm-source-codes`, `/{userId}/self-skills-json`, `/{userId}/skills`, `/{userId}/badges`, `POST /skills/batch`, `GET /api/v1/skill-catalog`, `POST /api/v1/profiles/internal/{userId}/recompute` | Lấy điểm kỹ năng, huy hiệu (cho mục `BADGES` trong CV), catalog, self-skills, nhận xét mentor và kích hoạt tính lại `skill_scores` |
| `JobMatchStaleClient` | `job-service :8085` | `POST /api/v1/jobs/internal/match-scores/mark-stale/{userId}` | Đánh dấu điểm khớp việc làm (`match_scores`) bị cũ sau khi đổi hồ sơ/ẩn hồ sơ/đồng bộ thực tập |
| `ContactAccessService` | `job-service :8085` | `POST /api/v1/jobs/internal/companies/names` | Resolve tên doanh nghiệp theo danh sách `companyId` cho log mở khóa liên hệ |
| `CandidateDirectoryController` | `recruitment-service :8086` | `POST /api/v1/recruitment/applications/check-batch` | Kiểm tra theo lô (tối đa 500 user) xem ứng viên đã nộp đơn vào công ty hay chưa |
| `CandidateDirectoryController` | `learning-service :8089` | `GET /api/v1/learning/internal/mentor/candidates` | Lấy danh sách ứng viên được Mentor phụ trách (khi duyệt thư mục ứng viên) |
| `GdprErasureClient` | `auth` + 8 service khác | `DELETE /api/v1/auth/internal/{userId}/erasure` rồi fan-out `DELETE .../internal/{userId}/erasure` (`assessment`, `evidence`, `learning`, `job`, `recruitment`, `ai-career`, `notification`, `audit`) | Thực thi quyền xóa dữ liệu cá nhân (GDPR Erasure) xuyên suốt 10 service |
| `ProfileNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Gửi thông báo duyệt hồ sơ, yêu cầu mở khóa liên hệ, đồng bộ dữ liệu |
| `ProfileAuditClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi audit thay đổi hồ sơ, duyệt hồ sơ, mở khóa liên hệ, GDPR erasure |

### 3.3. `assessment-service` (`:8084`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `AuthClient` | `auth-service :8081` | `GET /api/v1/auth/internal/users/{userId}`, `/search-ids`, `/mentors` | Tra cứu hồ sơ user & danh sách Mentor |
| `ProfileServiceClient` | `profile-service :8082` | `GET /api/v1/profiles/internal/visibility/{userId}`, `/candidates/{userId}`, `POST /candidates/batch`, `GET /candidates/search`, `/internships/user/{userId}/summary`, `/internships/mentor`, `/internships/user/{userId}/tasks`, `/internships/user/{userId}`, `/mentor/assigned-candidates` | Kiểm tra quyền xem hồ sơ, tải dữ liệu thực tập IOC để tính badge/năng lực tổng hợp & phân công Mentor |
| `JobInternalClient` | `job-service :8085` | `GET /api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates`, `/candidates/{userId}/jds`, `/{jobId}/skills-detail` | Lấy danh sách học viên ghi danh JD nội bộ và kỹ năng yêu cầu của JD cho Mentor chấm điểm theo JD |
| `JobMatchStaleClient` | `job-service :8085` | `POST /api/v1/jobs/internal/match-scores/mark-stale/{userId}` | Đánh dấu `match_scores` cần tính lại khi `verified_score` thay đổi sau chấm điểm / recompute |
| `RecruitmentInternalClient` | `recruitment-service :8086` | `GET /api/v1/recruitment/internal/mentor-rounds`, `/api/v1/recruitments/internal/candidates/{userId}/placements` | Lấy các vòng phỏng vấn Mentor tham gia & lịch sử placement của ứng viên |
| `LearningTargetClient` | `learning-service :8089` | `GET /api/v1/me/target` | Lấy vị trí/JD mục tiêu để chọn khung tự đánh giá phù hợp (`SelfAssessmentService`) |
| `AssessmentNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Thông báo khi có đánh giá Mentor mới hoặc thay đổi điểm xác thực |
| `AssessmentAuditClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi audit thay đổi trọng số, danh mục kỹ năng, điểm xác thực, xóa dữ liệu |

### 3.4. `evidence-service` (`:8083`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `AuthServiceClient` | `auth-service :8081` | `GET /api/v1/auth/internal/users/{userId}`, `/by-email`, `/mentors`, `/admins`, `/reviewers`, `POST /users/{id}/lock` | Tra cứu danh tính/người xử lý và **khóa tài khoản** khi thi hành kỷ luật |
| `AssessmentServiceClient` | `assessment-service :8084` | `GET /api/v1/profiles/internal/evidences/{evidenceId}`, `PUT .../mentor-resolve`, `GET /api/v1/admin/evidences/{evidenceId}`, `PUT .../mentor` | Khóa, đối chiếu và cập nhật kết quả bằng chứng kỹ năng từ báo sai / giải quyết mentor |
| `JobServiceClient` | `job-service :8085` | `POST /api/v1/jobs/internal/{id}/close`, `/companies/{id}/lock`, `GET /{jobId}/enrollment-context/{candidateId}`, `POST /{jobId}/execute-complaint-action`, `POST /complaints/{complaintId}/compensate` | Đóng tin/khóa công ty vi phạm, đọc ngữ cảnh IOC, thực thi quyết định khiếu nại thực tập & rollback bù trừ |
| `NotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Gửi thông báo tiến trình xử lý báo sai bằng chứng & khiếu nại thực tập |
| `AuditEventClient` | `audit-service :8088` | `POST /events` | Ghi nhận sự kiện audit bất biến cho báo cáo vi phạm, override & khiếu nại |

### 3.5. `job-service` (`:8085`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `RestAuthClient` | `auth-service :8081` | `GET/POST /api/v1/auth/internal/hr-accounts/**`, `GET /users/{userId}`, `/mentors`, `/reviewers` | Quản lý tài khoản HR của công ty, tra cứu Mentor & Staff reviewer |
| `RestCandidateSkillClient` | `profile-service :8082` & `assessment-service :8084` | `GET /api/v1/profiles/internal/{userId}/skill-scores` (`assessment`), `GET /public-user-ids`, `POST /batch-summary` (`profile`) | Lấy điểm kỹ năng (`verifiedScore`) tính độ khớp JD và lọc ứng viên công khai |
| `RestPublicCandidateClient` | `profile-service :8082` | `GET /public-candidates`, `/public-user-ids`, `POST /batch-public-candidates` (`profile`) | Tìm kiếm ứng viên công khai; kiểm tra header `X-Assessments-Degraded` để tránh ghi cache lỗi |
| `RestSkillCatalogClient` | `assessment-service :8084` | `GET /api/v1/skills` | Đồng bộ từ điển kỹ năng chuẩn (`skillId`, `skillCode`, `name`) |
| `InternalIocSyncClient` | `recruitment-service :8086` & `profile-service :8082` | `POST /api/v1/recruitments/internal/ioc-enroll`, `/ioc-unenroll`, `/ioc-placements/release`, `GET /ioc-batches`, `POST /candidates/active-internships/check`; `POST /api/v1/profiles/internal/candidates/batch`, `/candidates/search`, `/internships/enroll`, `/unenroll`, `/status` | Điều phối toàn bộ vòng đời thực tập nội bộ IOC (đồng bộ ghi danh, kiểm tra xung đột thực tập, hủy ghi danh, giải phóng) |
| `RestRecruitmentSyncClient` | `recruitment-service :8086` | `GET /api/v1/me/recruitments` (forward JWT) | Loại bỏ hoặc đánh dấu các tin ứng viên đã nộp đơn (không `WITHDRAWN`) |
| `RestNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Gửi thông báo duyệt/từ chối/đóng JD, lời mời ứng tuyển, kích hoạt Private JD (`PRIVATE_JD_ENROLLED`), trao đổi đề xuất |
| `JobAuditClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi audit tạo/sửa/duyệt/đóng JD, khóa công ty, hạn chế thực tập |

### 3.6. `recruitment-service` (`:8086`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `RestAuthHrClient` & `RestUserClient` | `auth-service :8081` & `profile-service :8082` | `GET /api/v1/auth/internal/hr-accounts`, `/users/{userId}`; `POST /api/v1/profiles/internal/batch-candidate-names` | Lấy danh sách HR nhận thông báo, tra cứu user, resolve hàng loạt tên ứng viên |
| `CvServiceClient` | `profile-service :8082` | `GET /api/v1/profiles/me/cvs/{cvId}/pdf` (forward JWT) | Tải snapshot/file CV PDF khi ứng viên nộp đơn ứng tuyển |
| `ReportProfileClient` | `profile-service :8082` | `GET /api/v1/profiles/internal/candidate-courses` | Lấy thông tin khóa học/lớp của học viên phục vụ báo cáo thực tập/tuyển dụng |
| `JobServiceClient` | `job-service :8085` | `GET /api/v1/jobs/internal/{jobId}`, `GET /api/v1/jobs/{jobId}` (forward JWT) | Lấy chi tiết JD (kể cả Private JD theo quyền) khi nộp đơn/tạo lịch/đánh giá |
| `ReportJobClient` | `job-service :8085` | `GET /internal/job-views/stats`, `GET /jobs`, `/jobs/{jobId}` | Lấy thống kê lượt xem JD & metadata tin tuyển dụng cho báo cáo |
| `AiCareerServiceClient` | `ai-career-service :8090` | `GET /internal/v1/recruitments/{userId}/jobs/{jobId}/match-score` | Lấy điểm & giải thích mức độ phù hợp từ `ai-career-service` hiển thị trên bảng HR/Kanban |
| `AdminDashboardUpstreamClient` | `auth`, `job`, `ai-career` | `GET /api/v1/auth/internal/users/stats`, `/api/v1/jobs/internal/admin-stats`, `/internal/v1/ai/stats` | Tổng hợp số liệu Dashboard Quản trị (cờ `degraded: true` nếu upstream lỗi) |
| `PmBatchClient` | External / `mock-api :9000` | `GET /pm/batches`, `GET /pm/batches/{batchId}/members` (`X-Service-Key`) | Đồng bộ danh sách đợt thực tập IOC & thành viên từ hệ thống PM |
| `RikkeiMeetClient` | External / `mock-api :9000` | `POST /meet/rooms` (`X-Service-Key`) | Tạo phòng họp phỏng vấn trực tuyến & link tham gia |
| `RestNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send`, `POST .../email-templates/{code}/render` | Gửi thông báo in-app & render template email phỏng vấn, offer, kết quả, hủy lịch |
| `RecruitmentAuditClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi audit thay đổi trạng thái đơn, phỏng vấn, offer, placement, xóa dữ liệu |

### 3.7. `learning-service` (`:8089`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `AuthServiceClient` | `auth-service :8081` | `GET /api/v1/auth/internal/users/{userId}` | Lấy `lmsUserId` và email ứng viên trước khi gọi LMS |
| `ProfileServiceClient` | `assessment-service :8084` & `profile-service :8082` | `GET /api/v1/profiles/internal/{userId}/skills`, `POST /api/v1/profiles/internal/lms-evidence` (`assessment`); `GET /api/v1/profiles/internal/mentor/assigned-candidates` (`profile`) | Đọc kỹ năng đã xác thực cho Gap Analysis & đẩy bằng chứng hoàn thành khóa LMS về `assessment-service` |
| `JobServiceClient` | `job-service :8085` | `GET /api/v1/jobs/{jobId}` (forward JWT), `GET /api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates` | Đọc kỹ năng yêu cầu của JD mục tiêu và kiểm tra phạm vi Mentor xem lộ trình học viên |
| `LmsClient` | External / `mock-api :9000` | `GET /lms/courses`, `GET /lms/enrollments/{lmsUserId}`, `POST /lms/enrollments` (`X-Service-Key`) | Lấy danh mục khóa học LMS, kiểm tra tiến độ/hoàn thành & ghi danh khóa bổ trợ |
| `LearningNotificationClient` | `notification-service :8087` | `POST /api/v1/notifications/internal/send` | Thông báo nhắc học, hoàn thành khóa & gợi ý lộ trình |

### 3.8. `ai-career-service` (`:8090`)

| Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|
| `HttpAIDraftDataSource` & `CandidateContextService` | `profile-service :8082` & `job-service :8085` | `GET /api/v1/profiles/me`, `/api/v1/profiles/internal/cvs/{cvId}/snapshot` (`profile`, forward JWT); `GET /api/v1/jobs/{jobId}` (`job`) | Lấy hồ sơ tóm tắt (không contact PII) và snapshot CV + JD để viết nháp CV & ground chatbot |
| `HttpAIDraftCvWriter` | `profile-service :8082` | `POST /api/v1/profiles/internal/cvs/{cvId}/apply-draft` | Ghi nội dung bản nháp AI đã được ứng viên chấp nhận vào CV |
| `HttpRecommendationDataSource` & `CandidateContextService` | `assessment-service :8084` & `job-service :8085` | `GET /api/v1/profiles/internal/{userId}/skills` (`assessment`), `GET /api/v1/jobs/internal/{jobId}/match/{userId}`, `GET /jobs` (`job`) | Lấy điểm kỹ năng (`verifiedScore`, fallback `selfScore` ở ngữ cảnh chat) & độ khớp JD cho gợi ý việc làm AI / phỏng vấn giả định |
| `AiNotificationClient` | `auth-service :8081` & `notification-service :8087` | `GET /api/v1/auth/internal/users/admins` (`auth`), `POST /api/v1/notifications/internal/send` (`notification`) | Cảnh báo Admin khi phát hiện Prompt Injection hoặc thay đổi cấu hình AI |
| `GeminiProvider` / `OpenAIProvider` / `ClaudeProvider` | External LLM APIs | HTTPS POST (`generativelanguage.googleapis.com`, `api.openai.com`, `api.anthropic.com`) | Sinh gợi ý nghề nghiệp, chat Rikkei Buddy, viết nháp CV & chấm bài luyện phỏng vấn (đã che PII qua `AiPiiMasker`) |

### 3.9. `notification-service` (`:8087`) & `audit-service` (`:8088`)

| Service | Client Class | Service đích | Endpoint & Method | Mục đích dữ liệu |
|---|---|---|---|---|
| `notification-service` | `AuthServiceClient` | `auth-service :8081` | `GET /api/v1/auth/internal/user-counts-by-roles`, `/user-ids-by-roles`, `/active-users-by-roles` | Đếm & lấy danh sách người nhận cho thông báo toàn hệ thống (`AdminAnnouncements`) |
| `notification-service` | `AuditLogClient` | `audit-service :8088` | `POST /internal/audit-logs` | Ghi audit khi quản trị viên tạo thông báo hệ thống / sửa mẫu email |
| `audit-service` | `AuthUserClient` | `auth-service :8081` | `GET /api/v1/auth/internal/users/{userId}`, `POST /api/v1/auth/internal/users/batch` | Bổ sung thông tin tên/email/vai trò của `actorId` khi hiển thị nhật ký audit |

---

## 4. Chi tiết Các Luồng Dữ liệu Nghiệp vụ Chính (End-to-End Data Flows)

### 4.1. Luồng Đồng bộ Dữ liệu Ngoài (LMS / Exam / PM) & Tính lại Điểm Kỹ năng

```mermaid
sequenceDiagram
    autonumber
    actor Staff as Cán bộ vận hành / Cron
    participant PROF as profile-service (:8082)
    participant MOCK as External LMS / Exam / PM (:9000)
    participant ASSESS as assessment-service (:8084)
    participant JOB as job-service (:8085)
    participant NOTI as notification-service (:8087)

    Staff->>PROF: POST /api/v1/staff/sync/...
    PROF->>MOCK: GET /lms|exam|pm/students/{studentId}/results|internships (X-Service-Key)
    MOCK-->>PROF: JSON kết quả học tập / điểm thi / thực tập
    PROF->>PROF: Lưu external_records & internships
    PROF->>ASSESS: POST /api/v1/profiles/internal/{userId}/recompute (Dtos)
    ASSESS->>ASSESS: Cập nhật skill_evidences & tính lại skill_scores.verified_score
    ASSESS-->>PROF: OK / PARTIAL
    ASSESS--)JOB: [afterCommit] POST /api/v1/jobs/internal/match-scores/mark-stale/{userId}
    PROF--)NOTI: [afterCommit] POST /api/v1/notifications/internal/send
```

- **Luồng xử lý & Điểm chốt nhất quán:**
  - `DataSyncService` (`profile-service`) resolve `studentId` từ `userId`/`email` rồi gọi `ExternalMockClient` kéo kết quả LMS (`/lms/students/{studentId}/results`), Khảo thí (`/exam/students/{studentId}/results`) và PM (`/pm/students/{studentId}/internships`) kèm `X-Service-Key`.
  - Dữ liệu được lưu vào `external_records` & `internships` trong `profile_db`, sau đó đẩy sang `assessment-service` (`POST /api/v1/profiles/internal/{userId}/recompute`) để cập nhật `skill_evidences` và tính lại `skill_scores.verified_score`.
  - Nếu `recompute` thất bại, `SyncRun` ghi nhận trạng thái `PARTIAL` để Staff kiểm tra và đồng bộ lại; khi thành công, `assessment-service` gọi `mark-stale` sang `job-service` sau commit để vô hiệu hóa `match_scores` cũ, đồng thời `profile-service` gửi thông báo qua `notification-service`.
  - Để cắt vòng lặp đệ quy `profile ↔ assessment`, `InternshipSyncService` (`profile-service`) chỉ kích hoạt `recomputeSkills` sau khi transaction DB đã commit (`afterCommit()`).

---

### 4.2. Luồng Tìm kiếm Ứng viên & Tính Độ khớp Việc làm (`Matching`)

```mermaid
sequenceDiagram
    autonumber
    actor HR as HR / Candidate
    participant JOB as job-service (:8085)
    participant PROF as profile-service (:8082)
    participant ASSESS as assessment-service (:8084)
    participant REC as recruitment-service (:8086)

    HR->>JOB: GET /api/v1/jobs/{jobId}/match/me hoặc Tìm ứng viên công khai
    alt Tìm ứng viên công khai (Search / Batch)
        JOB->>PROF: GET /api/v1/profiles/internal/public-user-ids
        JOB->>PROF: POST /api/v1/profiles/internal/batch-public-candidates (chunk=200)
        PROF->>ASSESS: POST /api/v1/profiles/internal/skills/batch (chunk=200)
        ASSESS-->>PROF: Danh sách verified_score theo userId
        PROF-->>JOB: Hồ sơ + kỹ năng (gắn header X-Assessments-Degraded nếu lỗi)
        Note over JOB: Nếu X-Assessments-Degraded=true -> KHÔNG lưu cache match_scores
    else Tính match cho 1 ứng viên
        JOB->>ASSESS: GET /api/v1/profiles/internal/{userId}/skill-scores
        ASSESS-->>JOB: verifiedScore (MatchCalculator TUYỆT ĐỐI KHÔNG dùng selfScore)
    end
    opt Kiểm tra ứng viên đã nộp đơn chưa (Candidate Directory)
        PROF->>REC: POST /api/v1/recruitment/applications/check-batch (max 500 IDs, trừ WITHDRAWN/REJECTED)
        REC-->>PROF: Map userId -> đã ứng tuyển
    end
```

- **Tìm kiếm ứng viên công khai (`job-service` ↔ `profile-service` ↔ `assessment-service`)**:
  - `job-service` lấy danh sách `public-user-ids`, sau đó gọi `POST /api/v1/profiles/internal/batch-public-candidates` theo từng lô **200 user/request**; phía `profile-service` tiếp tục gom lô gọi `POST /api/v1/profiles/internal/skills/batch` (chunk `200`) sang `assessment-service`.
  - Khi `assessment-service` gặp lỗi tạm thời, `profile-service` gắn header `X-Assessments-Degraded: true` để `job-service` (`RestPublicCandidateClient`) không ghi cache `match_scores` sai lệch.
- **Tính độ khớp 1 ứng viên (`MatchCalculator`)**:
  - Lấy `verifiedScore` từ `assessment-service` (`GET /api/v1/profiles/internal/{userId}/skill-scores`); chỉ dùng điểm đã xác thực (`verifiedScore`), **không** dùng `selfScore`.
- **Kiểm tra ứng tuyển hàng loạt (`CandidateDirectoryController`)**:
  - `profile-service` gọi `POST /api/v1/recruitment/applications/check-batch` (tối đa **500 IDs/lượt**, loại trừ trạng thái `WITHDRAWN` và `REJECTED`) thay cho việc lặp N+1 từng hồ sơ.

---

### 4.3. Luồng Tự đánh giá, Đánh giá Mentor & Lộ trình Học bổ trợ (`Upskilling`)

```mermaid
sequenceDiagram
    autonumber
    actor User as Candidate / Mentor
    participant ASSESS as assessment-service (:8084)
    participant LEARN as learning-service (:8089)
    participant AUTH as auth-service (:8081)
    participant JOB as job-service (:8085)
    participant PROF as profile-service (:8082)
    participant LMS as External LMS (:9000)
    participant NOTI as notification-service (:8087)

    alt Tự đánh giá năng lực (Self-Assessment)
        User->>ASSESS: GET /api/v1/me/self-assessment/template
        ASSESS->>LEARN: GET /api/v1/me/target
        User->>ASSESS: POST /api/v1/me/self-assessments (cooldown 7 ngày)
        ASSESS->>ASSESS: Lưu skill_evidences (SELF) & skill_scores.self_score (giữ verified_score)
    else Đánh giá từ Mentor (Mentor Evaluation)
        User->>ASSESS: Lấy danh sách phân công & JD/kỹ năng
        ASSESS->>JOB: GET /internal/mentor/{id}/enrolled-candidates & /{jobId}/skills-detail
        ASSESS->>PROF: GET /api/v1/profiles/internal/internships/mentor
        User->>ASSESS: Submit phiếu đánh giá -> tính lại verified_score
        ASSESS--)JOB: [afterCommit] POST /api/v1/jobs/internal/match-scores/mark-stale/{userId}
        ASSESS--)NOTI: [afterCommit] POST /api/v1/notifications/internal/send
    else Phân tích lỗ hổng & Ghi danh LMS (Upskilling)
        User->>LEARN: POST /api/v1/me/gap-analysis (REQUIRES_NEW)
        LEARN->>ASSESS: GET /api/v1/profiles/internal/{userId}/skills
        LEARN->>JOB: GET /api/v1/jobs/{jobId}
        User->>LEARN: Đăng ký khóa LMS bổ trợ
        LEARN->>AUTH: GET /api/v1/auth/internal/users/{userId} (lmsUserId)
        LEARN->>LMS: POST /lms/enrollments (X-Service-Key)
        Note over LEARN,ASSESS: DailyEnrollmentSyncJob kiểm tra hoàn thành khóa -> đồng bộ về assessment
        LEARN->>LMS: GET /lms/enrollments/{lmsUserId}
        LEARN->>ASSESS: POST /api/v1/profiles/internal/lms-evidence (cờ skill_synced)
    end
```

- **Tự đánh giá (`assessment-service`)**:
  - `SelfAssessmentService` gọi `learning-service` (`GET /api/v1/me/target`) để chọn đúng template kỹ năng theo mục tiêu hiện tại.
  - Khi ứng viên nộp bản tự đánh giá (cooldown 7 ngày/lần), `assessment-service` ghi `skill_evidences (source='SELF')` và cập nhật `skill_scores.self_score`, **giữ nguyên** `verified_score`.
  - `self_score` được dùng cho **So sánh năng lực** (`/me/skill-comparison`) và làm ngữ cảnh phụ trong **Rikkei Buddy** (`CandidateContextService`) khi chưa có `verified_score`; **không** tham gia vào `MatchCalculator` (`job-service`) hay `GapAnalysisServiceImpl` (`learning-service`).
- **Đánh giá Mentor (`assessment-service`)**:
  - Hỗ trợ 2 chế độ: theo khung tiêu chí hoặc theo kỹ năng JD nội bộ (`JD_SKILL`).
  - Tra cứu phạm vi phân công qua `job-service` (`/internal/mentor/{mentorId}/enrolled-candidates`, `/{jobId}/skills-detail`), `profile-service` (`/internships/mentor`), `recruitment-service` (`/mentor-rounds`).
  - Khi submit đánh giá, `assessment-service` tính lại `verified_score` → đánh dấu `mark-stale` bên `job-service` → gửi thông báo qua `notification-service`.
- **Phân tích lỗ hổng & Ghi danh LMS (`learning-service`)**:
  - `GapAnalysisServiceImpl` chạy `@Transactional(propagation = REQUIRES_NEW)` để lấy kỹ năng đã xác thực từ `assessment-service` + yêu cầu JD từ `job-service`.
  - Khi ứng viên ghi danh khóa bổ trợ: `learning-service` tra `lmsUserId` từ `auth-service` → gọi `POST /lms/enrollments` (`mock-api`) → khi hoàn thành khóa, `DailyEnrollmentSyncJob` đẩy `POST /api/v1/profiles/internal/lms-evidence` sang `assessment-service` (dùng cột `enrollments.skill_synced` để retry nếu lỗi; mã chuẩn `JAVA_CORE`).

---

### 4.4. Luồng Tuyển dụng, Phỏng vấn Trực tuyến & Offer (`Recruitment Lifecycle`)

```mermaid
sequenceDiagram
    autonumber
    actor Cand as Candidate
    actor HR as HR / Interviewer
    participant REC as recruitment-service (:8086)
    participant JOB as job-service (:8085)
    participant PROF as profile-service (:8082)
    participant AI as ai-career-service (:8090)
    participant MEET as Rikkei Meet / Mock (:9000)
    participant NOTI as notification-service (:8087)

    Cand->>REC: POST /api/v1/jobs/{jobId}/apply (cvId, coverLetter)
    REC->>JOB: GET /api/v1/jobs/{jobId} (forward JWT)
    REC->>PROF: GET /api/v1/profiles/me/cvs/{cvId}/pdf (forward JWT -> chụp snapshot CV)
    REC-->>NOTI: [afterCommit] Thông báo HR + xác nhận ứng viên
    HR->>REC: Xem Kanban Board (/api/v1/jobs/{jobId}/board)
    REC->>AI: GET /internal/v1/recruitments/{userId}/jobs/{jobId}/match-score
    HR->>REC: Tạo lịch phỏng vấn & phòng họp
    REC->>MEET: POST /meet/rooms (X-Service-Key)
    MEET-->>REC: roomCode & joinUrl
    REC->>NOTI: Render template & gửi email + SSE mời phỏng vấn
    Cand->>REC: WS /ws/interviews (WebRTC signaling + Upload recording <=200MB)
    HR->>REC: Gửi Offer -> Cand chấp nhận
    REC->>REC: Tạo employment_records & placement (nếu INTERNSHIP)
    REC--)NOTI: [afterCommit] Thông báo Offer / Nhận việc
```

- **Nộp đơn & Snapshot CV (`recruitment-service` → `job-service`, `profile-service`)**:
  - Khi ứng viên nộp đơn, `recruitment-service` forward JWT gọi `job-service` (`GET /api/v1/jobs/{jobId}`) để kiểm tra trạng thái/quyền JD (kể cả Private JD) và gọi `profile-service` (`GET /api/v1/profiles/me/cvs/{cvId}/pdf`) lưu snapshot CV tại thời điểm ứng tuyển; sau commit gửi thông báo in-app & email cho HR và ứng viên.
- **Kanban Board & AI Match Score (`recruitment-service` → `ai-career-service`)**:
  - Khi HR mở bảng ứng viên (`/api/v1/jobs/{jobId}/board`), `recruitment-service` tra cứu điểm & giải thích phù hợp từ `ai-career-service` (`GET /internal/v1/recruitments/{userId}/jobs/{jobId}/match-score`).
- **Phỏng vấn trực tuyến & Offer (`recruitment-service` → `RikkeiMeet`, `notification-service`)**:
  - Khi tạo lịch phỏng vấn, `recruitment-service` gọi `RikkeiMeetClient` (`POST /meet/rooms` kèm `X-Service-Key`), render email template qua `notification-service` để gửi mail + thông báo SSE; trong buổi phỏng vấn, signaling WebRTC chạy qua WebSocket `/ws/interviews` và hỗ trợ upload file ghi hình tối đa `200MB`.
  - Khi Offer được chấp nhận, `recruitment-service` ghi `employment_records` (và `placement` nếu là thực tập) rồi phát thông báo hoàn tất sau commit.

---

### 4.5. Luồng JD Thực tập Nội bộ Private IOC (Handshake 2 chiều `HR ↔ Staff` → Candidate)

```mermaid
sequenceDiagram
    autonumber
    participant HR as HR Doanh nghiệp
    participant STAFF as Staff Vận hành
    participant JOB as job-service (:8085)
    participant AUTH as auth-service (:8081)
    participant REC as recruitment-service (:8086)
    participant PROF as profile-service (:8082)
    participant NOTI as notification-service (:8087)
    participant AUDIT as audit-service (:8088)

    Note over HR,STAFF: Pha 1 — Thương thảo 2 chiều trên Proposal (V28, chưa tạo bảng jobs)
    alt HR khởi tạo JD trước
        HR->>JOB: POST /api/v1/hr/internal-proposals/private-jd (jdDraft + skills)
        JOB->>AUTH: GET /api/v1/auth/internal/users/reviewers
        JOB--)NOTI: afterCommit gửi HR_PRIVATE_JD_PROPOSED -> Staff (awaitingParty = STAFF)
    else Staff gửi Đợt IOC, Mentor, Ứng viên (tùy chọn kèm jdDraft)
        STAFF->>JOB: GET .../eligibility & GET .../companies/{id}/hr-accounts
        JOB->>REC: POST /api/v1/recruitments/internal/candidates/active-internships/check
        STAFF->>JOB: POST /api/v1/staff/internal-proposals/private-jd
        JOB--)NOTI: afterCommit gửi STAFF_PRIVATE_JD_PROPOSED -> targetHrId (awaitingParty = HR)
    end

    loop Trao đổi & chỉnh sửa luân phiên (nếu có thay đổi dữ liệu)
        STAFF->>JOB: PUT /api/v1/internal-proposals/{id}/staff-review -> awaitingParty = HR
        JOB--)NOTI: afterCommit gửi STAFF_REVIEW_AWAITING_HR -> targetHrId
        HR->>JOB: PUT /api/v1/internal-proposals/{id}/hr-review -> awaitingParty = STAFF
        JOB--)NOTI: afterCommit gửi HR_REVIEW_AWAITING_STAFF -> Staff
    end

    Note over HR,AUDIT: Pha 2 — Bên giữ lượt chốt cuối -> Tạo & Kích hoạt Job + Đồng bộ 2 pha IOC
    HR->>JOB: POST /api/v1/internal-proposals/{id}/confirm (hoặc Staff gọi khi awaitingParty = STAFF)
    JOB->>REC: POST /api/v1/recruitments/internal/ioc-enroll
    REC-->>JOB: { acceptedUserIds, rejected }
    JOB->>PROF: POST /api/v1/profiles/internal/internships/enroll (chỉ với acceptedUserIds)
    PROF-->>JOB: SYNCED / PARTIAL_FAILED
    JOB--)NOTI: afterCommit gửi PROPOSAL_CONFIRMED_JOB_CREATED & PRIVATE_JD_ENROLLED -> Candidate, Mentor & bên còn lại
    JOB--)AUDIT: afterCommit POST /internal/audit-logs

    Note over JOB,PROF: Pha 3 — Đóng Private JD / Batch IOC / completePlacement: giải phóng 1 chiều
    Note over JOB,PROF: POST /jobs/internal/ioc-enrollments/release, /recruitments/internal/ioc-placements/release, /profiles/internal/internships/status
```

- **Thương thảo 2 chiều (`InternalProposalService`, Migration `V28`)**:
  - Public JD (`INTERNSHIP`) không gắn đợt thực tập IOC; riêng Private JD tách rạch ròi vai trò: **HR** chỉ soạn nội dung JD + kỹ năng (`jdDraft`), **Staff** chỉ chọn Đợt IOC (`iocBatchId`), Mentor phụ trách (`mentorId`), Mẫu đánh giá (`evaluationTemplateId`) và Danh sách ứng viên (`job_enrolled_candidates`).
  - Mọi lượt khởi tạo hoặc chỉnh sửa (`POST .../private-jd`, `PUT .../staff-review`, `PUT .../hr-review`) chỉ lưu trạng thái trên `internal_internship_proposals` (tăng `revisionCount`, đảo `awaitingParty`) và phát thông báo bất đồng bộ sau commit (`afterCommit` qua `auth-service` + `notification-service`), **không** tạo `Job` sớm trước khi hai bên thống nhất.
  - **Tùy chọn mở rộng (chốt 1 lượt)**: Khi Staff khởi tạo kèm đầy đủ `jdDraft` + `skills` (`awaitingParty = "HR"`) và HR không chỉnh sửa thêm, HR có thể gọi thẳng `POST /api/v1/internal-proposals/{id}/confirm` ngay ở lượt đầu.
- **Chốt cuối & Đồng bộ 2 pha (`confirmProposal` → `InternalIocSyncClient`)**:
  - Chỉ bên đang giữ `awaitingParty` khi đồng ý hoàn toàn mới gọi `POST /api/v1/internal-proposals/{id}/confirm` để `createActivatedPrivateJobFromProposal` tạo `Job` (`PRIVATE`, `APPROVED`), rồi đồng bộ 2 pha sang `recruitment-service` (`POST /api/v1/recruitments/internal/ioc-enroll`, lọc xung đột thực tập trả `{ acceptedUserIds, rejected }`) và `profile-service` (`POST /api/v1/profiles/internal/internships/enroll` chỉ với `acceptedUserIds`).
- **Tương thích ngược & Giải phóng thực tập sinh**:
  - Các đề xuất cũ từ Mentor (`createdByRole = MENTOR`), JD Private cũ đã có `createdJobId` (`POST /api/v1/hr/internal-proposals/{id}/accept`, `POST /api/v1/staff/jobs/{id}/approve`) và các JD `PUBLIC`/`PRIVATE` đang vận hành tiếp tục hoạt động bình thường.
  - Khi đóng Private JD, đóng Batch IOC hoặc hoàn tất placement (`completePlacement`), 3 endpoint `POST /api/v1/jobs/internal/ioc-enrollments/release`, `POST /api/v1/recruitments/internal/ioc-placements/release` và `POST /api/v1/profiles/internal/internships/status` đồng bộ giải phóng trạng thái thực tập sinh 1 chiều sau commit.

---

### 4.6. Luồng Báo sai Bằng chứng & Khiếu nại Thực tập (Saga 2 Vòng & Bù trừ)

```mermaid
sequenceDiagram
    autonumber
    actor Requester as Candidate / HR / Mentor / Staff
    participant EVID as evidence-service (:8083)
    participant ASSESS as assessment-service (:8084)
    participant JOB as job-service (:8085)
    participant AUTH as auth-service (:8081)
    participant NOTI as notification-service (:8087)
    participant AUDIT as audit-service (:8088)

    alt Báo sai bằng chứng (Evidence Dispute)
        Requester->>EVID: Gửi báo sai bằng chứng / Chuyển Mentor
        EVID->>ASSESS: GET /evidences/{id}, PUT /evidences/{id}/mentor-resolve
        ASSESS-->>EVID: Kết quả xác minh lại từ Mentor
    else Khiếu nại thực tập & Kỷ luật (Intern Complaint Saga)
        Requester->>EVID: HR/Mentor gửi khiếu nại -> Staff phê duyệt thi hành
        EVID->>JOB: GET /api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}
        EVID->>JOB: POST /api/v1/jobs/internal/{jobId}/execute-complaint-action (readTimeout=20s)
        JOB->>REC: (Nếu gỡ khỏi IOC) POST /api/v1/recruitments/internal/ioc-unenroll
        JOB->>PROF: (Nếu gỡ khỏi IOC) POST /api/v1/profiles/internal/internships/unenroll
        opt Nếu execute-complaint-action thất bại -> Staff REJECT_FOR_REVISION / cancel
            EVID->>JOB: POST /api/v1/jobs/internal/complaints/{complaintId}/compensate
        end
        opt Quyết định khóa tài khoản / đóng JD / khóa công ty
            EVID->>AUTH: POST /api/v1/auth/internal/users/{id}/lock
            EVID->>JOB: POST /api/v1/jobs/internal/{id}/close hoặc /companies/{id}/lock
        end
    end
    EVID--)NOTI: Thông báo kết quả xử lý tới các bên
    EVID--)AUDIT: POST /events
```

- **Báo sai bằng chứng (`Evidence Dispute`)**:
  - Ứng viên gửi báo sai cho bằng chứng kỹ năng từ hồ sơ hoặc kết quả IOC; `evidence-service` có thể chuyển Mentor xác minh lại qua `assessment-service` (`GET /api/v1/profiles/internal/evidences/{evidenceId}`, `PUT .../mentor-resolve`), cập nhật trạng thái/bằng chứng nếu có sai lệch và thông báo cho các bên.
- **Khiếu nại Thực tập & Saga 2 vòng (`Intern Complaint`)**:
  - HR/Mentor gửi khiếu nại và Staff phê duyệt thi hành; `evidence-service` đọc ngữ cảnh ghi danh qua `GET /api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}`, sau đó gọi `POST /api/v1/jobs/internal/{jobId}/execute-complaint-action` (`readTimeout = 20s`, không retry lỗi `4xx`). Nếu quyết định là gỡ thực tập sinh khỏi IOC, `job-service` đồng bộ hủy ghi danh sang `recruitment-service` (`/ioc-unenroll`) và `profile-service` (`/internships/unenroll`).
- **Bù trừ & Chế tài (`Compensate & Enforcement`)**:
  - Nếu bước thực thi phía `job-service` lỗi (`EXECUTION_FAILED`) và Staff chọn `REJECT_FOR_REVISION` hoặc hủy đơn, `evidence-service` gọi `POST /api/v1/jobs/internal/complaints/{complaintId}/compensate` để hoàn tác trạng thái.
  - Với vi phạm nghiêm trọng, `evidence-service` gọi `auth-service` (`POST /api/v1/auth/internal/users/{id}/lock`) để khóa tài khoản hoặc `job-service` (`/internal/{id}/close`, `/companies/{id}/lock`) để đóng tin / khóa doanh nghiệp, đồng thời gửi thông báo và ghi `POST /events` sang `audit-service`.

---

### 4.7. Luồng AI Career Assistant, Khóa Tài khoản & GDPR Erasure

```mermaid
sequenceDiagram
    autonumber
    actor Cand as Candidate
    participant AI as ai-career-service (:8090)
    participant PROF as profile-service (:8082)
    participant ASSESS as assessment-service (:8084)
    participant JOB as job-service (:8085)
    participant AUTH as auth-service (:8081)
    participant NOTI as notification-service (:8087)
    participant LLM as Gemini / OpenAI / Claude

    Cand->>AI: POST /me/conversations/{id}/messages/stream hoặc /cvs/{cvId}/ai-write
    AI->>PROF: GET /profiles/me hoặc /cvs/{cvId}/snapshot (forward JWT)
    AI->>ASSESS: GET /api/v1/profiles/internal/{userId}/skills
    AI->>JOB: GET /jobs hoặc /api/v1/jobs/{jobId}
    alt Phát hiện Prompt Injection (PromptInjectionGuard)
        AI->>AUTH: GET /api/v1/auth/internal/users/admins
        AI--)NOTI: POST /api/v1/notifications/internal/send (AI_ALERT)
        AI-->>Cand: Chặn yêu cầu (BLOCKED)
    else Hợp lệ -> Che PII & Gọi LLM
        AI->>AI: AiPiiMasker mask PII + trừ quota ngày
        AI->>LLM: HTTPS GenerateContent / ChatCompletions / Messages
        LLM-->>AI: Response (lỗi/block -> hoàn quota & log ERROR)
        AI->>AI: Khôi phục tên ứng viên & lưu ai_logs
        AI-->>Cand: SSE stream (user_message / delta / done)
        opt Ứng viên chấp nhận nháp CV (Accept Draft)
            Cand->>AI: POST /api/v1/ai-drafts/{draftId}/accept
            AI->>PROF: POST /api/v1/profiles/internal/cvs/{cvId}/apply-draft
        end
    end
```

```mermaid
sequenceDiagram
    autonumber
    actor AdminOrCand as Admin / Candidate
    participant AUTH as auth-service (:8081)
    participant PROF as profile-service (:8082)
    participant JOB as job-service (:8085)
    participant OTHERS as 8 Services còn lại (Assessment, Evidence, Learning, Job, Rec, AI, Noti, Audit)

    alt Khóa user hoặc Đổi vai trò rời CANDIDATE
        AdminOrCand->>AUTH: Lock user / Change role
        AUTH--)PROF: [afterCommit] POST /api/v1/profiles/internal/{userId}/force-private
        PROF->>PROF: Đặt visibility = PRIVATE
        PROF--)JOB: [afterCommit] POST /api/v1/jobs/internal/match-scores/mark-stale/{userId}
    else GDPR Erasure (Quyền xóa dữ liệu)
        AdminOrCand->>PROF: DELETE /api/v1/profiles/me/erasure
        PROF->>AUTH: DELETE /api/v1/auth/internal/{userId}/erasure (chặn login trước)
        PROF->>OTHERS: Fan-out DELETE .../internal/{userId}/erasure
        PROF->>PROF: Xóa profile_db & file trên S3/LocalStorage
    end
```

- **AI Chat (SSE), AI CV Draft & Luyện phỏng vấn (`ai-career-service`)**:
  1. Nhận request qua Gateway (`/ai-career/**` hoặc `/me/conversations/**`, `/cvs/*/ai-write`, `/me/job-recommendations/**`, `/me/interview-practices/**`).
  2. Lấy ngữ cảnh hồ sơ không PII từ `profile-service` (`/profiles/me`, `/cvs/{cvId}/snapshot`), kỹ năng từ `assessment-service` (`/skills`), và JD/Match từ `job-service` (`/jobs`, `/match/{userId}`).
  3. Quét `PromptInjectionGuard` (nếu nghi vấn → chặn `BLOCKED` & cảnh báo Admin qua `auth` + `notification-service`), kiểm tra & trừ quota, che PII qua `AiPiiMasker` (kể cả pseudonymize tên ứng viên), gọi `GeminiProvider` / `OpenAIProvider` / `ClaudeProvider` (timeout chat `60s`, mặc định `max_tokens = 4096`), hoàn quota nếu provider lỗi/chặn, giải mã tên và stream SSE về client.
  4. Khi ứng viên bấm chấp nhận nháp CV → gọi `POST /api/v1/profiles/internal/cvs/{cvId}/apply-draft`.
- **Khóa tài khoản / Đổi vai trò (`auth-service` → `profile-service` → `job-service`)**:
  - `auth-service` commit xong giao dịch khóa user hoặc đổi role rời `CANDIDATE` → `afterCommit` gọi `POST /api/v1/profiles/internal/{userId}/force-private` → `profile-service` đặt `visibility = PRIVATE` và gọi `mark-stale` sang `job-service`.
- **GDPR Erasure (`DELETE /api/v1/profiles/me/erasure`)**:
  - `profile-service` điều phối qua `GdprErasureClient`: xóa tài khoản/token tại `auth-service` (`/api/v1/auth/internal/{userId}/erasure`) trước để chặn đăng nhập mới, sau đó fan-out `DELETE .../internal/{userId}/erasure` lần lượt tới `assessment`, `evidence`, `learning`, `job`, `recruitment`, `ai-career`, `notification`, `audit` và tự dọn `profile_db` + file S3/local.

---

## 5. Tổng hợp Cơ chế Độ tin cậy & Vận hành

| Cơ chế | Giá trị / Quy chuẩn thực tế | Ghi chú áp dụng |
|---|---|---|
| **Timeout chuẩn** | Connect `2s–3s`; Read nội bộ `3s–5s`; Complaint Saga `20s`; AI Chat `60s`; Gateway streaming `35m` | Tránh nghẽn thread pool Tomcat khi một service downstream chậm/khởi động lại |
| **Nginx Proxy Timeout** | `/api/v1/notifications/stream`, `/ws/interviews`, `/ai-career/`: `proxy_read_timeout 3600s`, `proxy_buffering off` | Giữ ổn định SSE Notification, SSE AI Chat & WebSocket phòng phỏng vấn |
| **Transaction Boundary** | Không gọi notification/email/WebSocket/cross-service non-transactional trong `@Transactional` | Dùng `TransactionSynchronizationManager.registerSynchronization(afterCommit)` + async executor |
| **Idempotency** | `notification-service` dùng `(user_id, idempotency_key)`; `ioc-enrollments/release` & `erasure` idempotent | An toàn khi retry hoặc chạy job bù |
| **Degraded Mode** | `AdminDashboard` trả `degraded: true`; `batch-public-candidates` trả header `X-Assessments-Degraded: true` | Tránh làm sập toàn trang hoặc lưu cache điểm khớp sai (`0` điểm giả) |
| **Batch Chunking** | `skills/batch` & `batch-public-candidates`: `200` user/chunk; `applications/check-batch`: tối đa `500` IDs/lượt | Chống N+1 HTTP call ở màn hình tìm ứng viên & Kanban |
| **Docker Internal DNS** | Biến `*_SERVICE_URL` trong Compose dùng `http://<service-name>:<port>` | Không fallback về `localhost` bên trong container |
