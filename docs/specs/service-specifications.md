# Đặc Tả Chi Tiết Từng Microservice (11 Services)

Tài liệu này chuẩn hóa đặc tả cho **toàn bộ 11 microservice** trong dự án **Rikkei Jobs** theo cùng một khuôn mẫu: *Trách nhiệm chính → Cơ sở dữ liệu & lưu trữ → Phụ thuộc (Inbound / Outbound) → Biến môi trường bắt buộc → Tài liệu API chi tiết*.

> Tất cả 11 service sử dụng **Java 17**, **Spring Boot 4.1.2**, **Gradle**, chuẩn hóa **`springdoc-openapi` + `@Operation(summary)` tiếng Việt** (`428` endpoint đồng bộ với 11 file `api-docs.md`), xuất log JSON (Loki), metric `/actuator/prometheus` (Prometheus) và OpenTelemetry trace (Tempo).

---

## 1. `api-gateway` (`:8080`)
- **Mã nguồn**: `backend/api-gateway` · **API docs**: [backend/api-gateway/api-docs.md](../../backend/api-gateway/api-docs.md) · **Đặc tả sâu**: [api-gateway-specification.md](api-gateway-specification.md)
- **Trách nhiệm**: Điểm vào duy nhất (Single Entry Point) định tuyến REST tới 10 backend service; xác thực chữ ký JWT `HS256`; chèn `X-User-Id`/`X-User-Role` đã xác minh; áp dụng rate limiting (Redis); kiểm soát chế độ bảo trì (`MaintenanceModeFilter`); chuẩn hóa CORS tập trung.
- **Lưu trữ**: Redis 7 (rate limit counter & token revocation check); không có PostgreSQL DB riêng.
- **Giao tiếp**:
  - *Inbound*: Frontend SPA / Nginx reverse proxy.
  - *Outbound*: Toàn bộ 10 backend service qua `GATEWAY_*_URL`.
- **Biến môi trường chính**: `JWT_SECRET`, `REDIS_HOST`, `REDIS_PORT`, `GATEWAY_ALLOWED_ORIGINS`, `GATEWAY_RATE_LIMIT_PER_MINUTE`, `GATEWAY_AUTH_RATE_LIMIT_PER_MINUTE`, `GATEWAY_*_URL`.

---

## 2. `auth-service` (`:8081`)
- **Mã nguồn**: `backend/auth-service` · **API docs**: [backend/auth-service/api-docs.md](../../backend/auth-service/api-docs.md)
- **Trách nhiệm**: Xác thực đăng nhập HR/nội bộ (`BCrypt`), đổi vé SSO dùng một lần (hiệu lực 60 giây, chống phát lại), khóa tài khoản sau 5 lần nhập sai (15 phút), quên/đặt lại mật khẩu (token hash 30 phút), phát hành JWT `HS256`, quản lý tài khoản Admin & cấu hình hệ thống (`system_settings`), tra cứu nội bộ `lmsUserId`.
- **Cơ sở dữ liệu**: `auth_db` (5 bảng, 11 Flyway migrations: `users`, `used_sso_tickets`, `password_reset_tokens`, `login_histories`, `system_settings`) + Redis 7.
- **Giao tiếp**:
  - *Inbound*: `api-gateway`, `learning-service` (`/api/v1/auth/internal/users/{userId}`), `recruitment-service`, `job-service`, `ai_career_service`.
  - *Outbound*: `notification-service` (email reset mật khẩu/cấp tài khoản), LMS/Mock (`POST /lms/sso/verify` kèm `X-Service-Key`).
- **Biến môi trường chính**: `SPRING_DATASOURCE_URL` (`auth_db`), `JWT_SECRET`, `JWT_ENFORCE_STRONG_SECRET`, `INTERNAL_SERVICE_TOKEN`, `MOCK_SERVER_URL`/`LMS_BASE_URL`, `LMS_SERVICE_KEY`, `NOTIFICATION_SERVICE_URL`.

---

## 3. `profile-service` (`:8082`)
- **Mã nguồn**: `backend/profile-service` · **API docs**: [backend/profile-service/api-docs.md](../../backend/profile-service/api-docs.md)
- **Trách nhiệm**: Quản lý hồ sơ ứng viên (`candidate_profiles`), CV chuẩn & xuất PDF (Dejavu fonts), portfolio & media, học vấn, chứng chỉ, upload tệp an toàn (kiểm tra magic bytes/MIME, chặn `.svg`/`.html`), consent công khai (opt-in & thu hồi tức thì), duyệt hồ sơ, yêu cầu mở khóa liên hệ, đồng bộ dữ liệu LMS/Khảo thí/PM, quyền xóa dữ liệu cá nhân.
- **Cơ sở dữ liệu & Volume**: `profile_db` (20 bảng hoạt động, 23 Flyway migrations) + volume `profile-uploads`.
- **Giao tiếp**:
  - *Inbound*: `api-gateway`, `recruitment-service` (lấy CV snapshot/mở khóa liên hệ), `job-service` (tìm hồ sơ công khai), `ai_career_service` (đọc CV/hồ sơ).
  - *Outbound*: `assessment-service`, `audit-service`, `notification-service`, LMS/Exam/PM (`X-Service-Key`).
- **Biến môi trường chính**: `PROFILE_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `ASSESSMENT_SERVICE_URL`, `AUDIT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `MOCK_SERVER_URL`, `LMS_SERVICE_KEY`.

---

## 4. `evidence-service` (`:8083`)
- **Mã nguồn**: `backend/evidence-service` · **API docs**: [backend/evidence-service/api-docs.md](../../backend/evidence-service/api-docs.md)
- **Trách nhiệm**: Tiếp nhận và xử lý yêu cầu "Báo sai" bằng chứng (`evidence_reports`), báo cáo vi phạm (`violation_reports`), quy trình khiếu nại thực tập sinh IOC (`intern_complaints` & `intern_complaint_histories`) giữa HR / Mentor / Staff.
- **Cơ sở dữ liệu**: `evidence_db` (4 bảng, 5 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway` (kèm rewrite `/api/v1/evidence-disputes -> /reports`, `/api/v1/admin/overrides -> /violations`, `/api/v1/*/intern-complaints`).
  - *Outbound*: `assessment-service`, `job-service` (thực thi kỷ luật thực tập nội bộ), `audit-service`, `notification-service`, `auth-service`, `profile-service`.
- **Biến môi trường chính**: `EVIDENCE_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `ASSESSMENT_SERVICE_URL`, `JOB_SERVICE_URL`, `AUDIT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`.

---

## 5. `assessment-service` (`:8084`)
- **Mã nguồn**: `backend/assessment-service` · **API docs**: [backend/assessment-service/api-docs.md](../../backend/assessment-service/api-docs.md)
- **Trách nhiệm**: Nguồn dữ liệu chuẩn (Source of Truth) cho danh mục kỹ năng (`skills`), bài đánh giá (`assessments`), bằng chứng kỹ năng (`skill_evidences`), trọng số nguồn (`score_weights`), tính toán chỉ số kỹ năng & năng lực tổng hợp (`skill_scores`, `candidate_composite_scores`), huy hiệu điều kiện kép (`badge_rules`, `profile_badges`), phiếu đánh giá Mentor (`evaluations`, `evaluation_jd_skill_scores`), tự đánh giá (`self_assessments`) và `change_logs`.
- **Cơ sở dữ liệu**: `assessment_db` (21 bảng, 9 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway` (`/api/v1/skills`, `/api/v1/profiles/*/skills|badges|competency|evaluations`, `/api/v1/mentor/**`, `/api/v1/admin/skills|badges|score-weights/**`), `learning-service` (đọc kỹ năng & đồng bộ bằng chứng LMS), `job-service` (tính matching), `recruitment-service`, `ai_career_service`, `evidence-service`.
  - *Outbound*: `job-service`, `profile-service`, `notification-service`, `audit-service`, `learning-service`.
- **Biến môi trường chính**: `ASSESSMENT_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `JOB_SERVICE_URL`, `PROFILE_SERVICE_URL`, `AUDIT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`.

---

## 6. `job-service` (`:8085`)
- **Mã nguồn**: `backend/job-service` · **API docs**: [backend/job-service/api-docs.md](../../backend/job-service/api-docs.md)
- **Trách nhiệm**: Quản lý doanh nghiệp (`companies`), tin tuyển dụng (`jobs` hỗ trợ `PUBLIC` & `PRIVATE` IOC, duyệt JD), yêu cầu kỹ năng (`job_skills`), tính điểm khớp (`match_scores`), tìm ứng viên khớp, lưu việc (`saved_jobs`), lời mời ứng tuyển (`job_invitations`), quản lý ghi danh thực tập (`job_enrolled_candidates`), đề xuất thực tập nội bộ (`internal_internship_proposals`) và hạn chế kỷ luật thực tập (`intern_disciplinary_restrictions`).
- **Cơ sở dữ liệu & Volume**: `job_db` (15 bảng, 23 Flyway migrations) + volume `job-uploads`.
- **Giao tiếp**:
  - *Inbound*: `api-gateway`, `recruitment-service`, `learning-service` (đọc JD & kiểm tra phân công Mentor), `evidence-service` (thực thi kỷ luật), `ai_career_service` (đọc danh sách JD).
  - *Outbound*: `profile-service`, `assessment-service`, `recruitment-service` (đồng bộ ghi danh IOC), `notification-service`, `audit-service`.
- **Biến môi trường chính**: `SPRING_DATASOURCE_URL` (`job_db`), `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `PROFILE_SERVICE_URL`, `ASSESSMENT_SERVICE_URL`, `RECRUITMENT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `AUDIT_SERVICE_URL`.

---

## 7. `recruitment-service` (`:8086`)
- **Mã nguồn**: `backend/recruitment-service` · **API docs**: [backend/recruitment-service/api-docs.md](../../backend/recruitment-service/api-docs.md)
- **Trách nhiệm**: State machine đơn ứng tuyển (`recruitments` có `@Version` optimistic locking, `recruitment_status_history`), chặn ứng tuyển trực tiếp vào Private JD, phỏng vấn nhiều vòng (`interview_rounds`, `interview_slots`, `interview_schedules`), tự động hủy lịch/đóng phòng WebRTC khi `REJECTED`/`WITHDRAWN`, phòng phỏng vấn WebRTC signaling + ghi hình (`interview_recordings`), Offer & tự động hết hạn (`offers`), đợt thực tập IOC (`internship_batches`, `internship_placements`), link đánh giá (`evaluation_links`) và Admin Dashboard.
- **Cơ sở dữ liệu & Volume**: `recruitment_db` (17 bảng, 21 Flyway migrations) + volume `recruitment-uploads`.
- **Giao tiếp**:
  - *Inbound*: `api-gateway` (HTTP + WebSocket signaling), `job-service` (đồng bộ IOC enrollment).
  - *Outbound*: `job-service`, `profile-service`, `assessment-service`, `auth-service`, `notification-service`, `audit-service`, `ai_career_service`, Coturn / Rikkei Meet.
- **Biến môi trường chính**: `SPRING_DATASOURCE_URL` (`recruitment_db`), `JWT_SECRET`, `INTERVIEW_ROOM_JWT_SECRET`, `PM_SERVICE_KEY`, `INTERNAL_SERVICE_TOKEN`, `JOB_SERVICE_URL`, `PROFILE_SERVICE_URL`, `ASSESSMENT_SERVICE_URL`, `AUTH_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `AUDIT_SERVICE_URL`, `PUBLIC_BASE_URL`, cấu hình Coturn/TURN (`INTERVIEW_TURN_CREDENTIAL`).

---

## 8. `notification-service` (`:8087`)
- **Mã nguồn**: `backend/notification-service` · **API docs**: [backend/notification-service/api-docs.md](../../backend/notification-service/api-docs.md)
- **Trách nhiệm**: Lưu trữ và đẩy thông báo trong ứng dụng thời gian thực qua WebSocket (chống trùng bằng `idempotency_key`), gửi email SMTP theo template (`email_templates`), quản lý thông báo toàn hệ thống (`system_announcements`).
- **Cơ sở dữ liệu**: `notification_db` (3 bảng, 5 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway` (REST & WebSocket), toàn bộ các service nghiệp vụ gọi nội bộ gửi thông báo/email.
  - *Outbound*: SMTP server (Mailpit ở dev, SMTP thật ở production).
- **Biến môi trường chính**: `NOTIFICATION_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`.

---

## 9. `audit-service` (`:8088`)
- **Mã nguồn**: `backend/audit-service` · **API docs**: [backend/audit-service/api-docs.md](../../backend/audit-service/api-docs.md)
- **Trách nhiệm**: Lưu trữ bất biến (append-only) toàn bộ nhật ký thao tác hệ thống (`audit_logs`) và lịch sử chỉnh sửa dữ liệu nhạy cảm (`edit_history`), cung cấp API lọc/tra cứu cho `STAFF` và `ADMIN`.
- **Cơ sở dữ liệu**: `audit_db` (2 bảng, 2 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway` (rewrite `/api/v1/admin/audit-logs -> /logs`), các service nghiệp vụ gửi sự kiện audit qua REST nội bộ (`X-Internal-Service-Token`).
  - *Outbound*: Không gọi sang service khác.
- **Biến môi trường chính**: `AUDIT_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`.

---

## 10. `learning-service` (`:8089`)
- **Mã nguồn**: `backend/learning-service` · **API docs**: [backend/learning-service/api-docs.md](../../backend/learning-service/api-docs.md)
- **Trách nhiệm**: Phân tích khoảng thiếu hụt năng lực (`GapAnalysisService` chạy `REQUIRES_NEW`), gợi ý khóa học & lộ trình học bổ sung (`learning_paths`, `learning_path_steps`), ghi danh & đồng bộ tiến độ LMS định kỳ (`DailyEnrollmentSyncJob`, retry cờ `skill_synced`), theo dõi upskilling cho Staff (`PageData`, xuất Excel) và cho Mentor xem lộ trình thực tập sinh phụ trách (`/api/v1/learning/mentor/candidates/{candidateId}/learning-path`).
- **Cơ sở dữ liệu**: `learning_db` (11 bảng, 6 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway`.
  - *Outbound*: `auth-service` (tra cứu `lmsUserId`), `assessment-service` (đọc kỹ năng & đẩy bằng chứng LMS), `job-service` (đọc JD & kiểm tra phân công Mentor), `notification-service`, LMS/Mock (`X-Service-Key`).
- **Biến môi trường chính**: `LEARNING_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `AUTH_SERVICE_URL`, `ASSESSMENT_SERVICE_URL`, `JOB_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `MOCK_SERVER_URL`/`LMS_BASE_URL`, `LMS_SERVICE_KEY`.

---

## 11. `ai_career_service` (`:8090`)
- **Mã nguồn**: `ai_career_service` · **API docs**: [ai_career_service/docs/api-docs.md](../../ai_career_service/docs/api-docs.md) · **Đặc tả sâu**: [ai-integration-specification.md](ai-integration-specification.md)
- **Trách nhiệm**: Trợ lý nghề nghiệp bằng AI: gợi ý việc làm (`job_recommendations`), viết/góp ý nháp CV (`ai_drafts`), luyện phỏng vấn giả định theo JD (`interview_practices`), chat tư vấn (`chat_conversations`), che PII trước khi gọi LLM (`AiPiiMasker`), quản lý hạn mức theo ngày (`ai_usage`, `ai_draft_usage`), cấu hình động (`ai_config`) và tự động dọn `ai_logs` sau 90 ngày.
- **Cơ sở dữ liệu**: `ai_db` (10 bảng, 6 Flyway migrations).
- **Giao tiếp**:
  - *Inbound*: `api-gateway`, `recruitment-service`.
  - *Outbound*: `profile-service`, `assessment-service`, `job-service`, `notification-service`, `auth-service`, LLM APIs (`OpenAI` / `Gemini` / `Claude`).
- **Biến môi trường chính**: `AI_DATABASE_URL`, `JWT_SECRET`, `INTERNAL_SERVICE_TOKEN`, `AI_PROVIDER`, `AI_OPENAI_API_KEY`, `AI_GEMINI_API_KEY`, `AI_CLAUDE_API_KEY`, `PROFILE_SERVICE_URL`, `ASSESSMENT_SERVICE_URL`, `JOB_SERVICE_URL`.
