# Rikkei Jobs – Thiết Kế Cơ Sở Dữ Liệu (PostgreSQL 17 – Database-per-Service)

Tài liệu này mô tả kiến trúc dữ liệu thực tế của hệ thống **Rikkei Jobs** trên cụm **PostgreSQL 17** theo mô hình **Database-per-Service** gồm **10 cơ sở dữ liệu độc lập** (khởi tạo tự động bởi [infra/init-db/01-create-databases.sql](../infra/init-db/01-create-databases.sql)), quản lý phiên bản schema bằng **Flyway** (tổng cộng **108 migration**).

> **Nguyên tắc sở hữu dữ liệu:** Mỗi microservice chỉ kết nối và truy vấn duy nhất database của riêng mình (`ddl-auto: validate` & `validate-on-migrate: true` ở production). Mọi liên kết giữa các service được tham chiếu qua khóa logic (`UUID`, ví dụ `user_id`, `job_id`, `recruitment_id`) và trao đổi qua REST nội bộ (`X-Internal-Service-Token`).

---

## 1. Tổng quan 10 Cơ Sở Dữ Liệu

| # | Database | Service sở hữu | Số Flyway Migrations | Nhóm nghiệp vụ chính |
|---:|---|---|---:|---|
| 1 | `auth_db` | `auth-service` (`:8081`) | 8 | Tài khoản, SSO ticket chống dùng lại, đặt lại mật khẩu, lịch sử đăng nhập, cấu hình hệ thống |
| 2 | `profile_db` | `profile-service` (`:8082`) | 23 | Hồ sơ ứng viên, CV & các mục CV, portfolio & media, học vấn, chứng chỉ, tệp, consent, mở khóa liên hệ, đồng bộ nguồn ngoài |
| 3 | `evidence_db` | `evidence-service` (`:8083`) | 5 | Báo sai bằng chứng, báo cáo vi phạm, khiếu nại thực tập sinh & lịch sử xử lý |
| 4 | `assessment_db` | `assessment-service` (`:8084`) | 9 | Danh mục kỹ năng & đề đánh giá, bằng chứng & điểm kỹ năng có trọng số, phiếu đánh giá Mentor (kèm kỹ năng JD), tự đánh giá, huy hiệu (Badge) |
| 5 | `job_db` | `job-service` (`:8085`) | 23 | Doanh nghiệp, JD (`PUBLIC` & `PRIVATE` IOC), kỹ năng JD, điểm khớp (`match_scores`), ứng viên ghi danh thực tập, đề xuất IOC, kỷ luật thực tập, lưu việc & lời mời |
| 6 | `recruitment_db` | `recruitment-service` (`:8086`) | 21 | Đơn ứng tuyển (`@Version`), lịch sử trạng thái, vòng/khung giờ/lịch/ghi hình phỏng vấn, Offer, đợt & phân công thực tập IOC, link đánh giá |
| 7 | `notification_db` | `notification-service` (`:8087`) | 5 | Thông báo in-app (idempotency key), thông báo toàn hệ thống, mẫu email |
| 8 | `audit_db` | `audit-service` (`:8088`) | 2 | Nhật ký thao tác bất biến (`audit_logs`) và lịch sử chỉnh sửa (`edit_history`) |
| 9 | `learning_db` | `learning-service` (`:8089`) | 6 | Vị trí mục tiêu, phân tích Skill Gap, ánh xạ kỹ năng–khóa học LMS, ghi danh (`skill_synced`), lộ trình & bước học bổ sung |
| 10 | `ai_db` | `ai_career_service` (`:8090`) | 6 | Gợi ý việc làm AI, luyện phỏng vấn giả định, hội thoại chat, nháp CV, giới hạn quota theo ngày, cấu hình & log AI |

> **Giám sát CSDL:** Script [infra/init-db/02-create-monitoring-user.sql](../infra/init-db/02-create-monitoring-user.sql) tạo role chỉ đọc `prometheus_exporter` (quyền `pg_monitor`) để `postgres-exporter` thu thập metric cho Prometheus/Grafana trên toàn bộ 10 database.

---

## 2. Sơ đồ quan hệ tổng thể theo miền nghiệp vụ

```mermaid
flowchart TB
    AUTH[("auth_db\nusers, used_sso_tickets,\npassword_reset_tokens,\nlogin_histories, system_settings")]
    PROF[("profile_db\ncandidate_profiles, cvs, cv_sections,\nportfolio_projects, certificates, files,\ncontact_requests, external_records")]
    ASSESS[("assessment_db\nskills, skill_evidences, skill_scores,\nscore_weights, evaluations,\nevaluation_jd_skill_scores, profile_badges")]
    EVID[("evidence_db\nevidence_reports, violation_reports,\nintern_complaints, intern_complaint_histories")]
    JOB[("job_db\ncompanies, jobs, job_skills,\nmatch_scores, job_enrolled_candidates,\ninternal_internship_proposals")]
    REC[("recruitment_db\nrecruitments, recruitment_status_history,\ninterview_rounds/slots/schedules/recordings,\noffers, internship_batches/placements")]
    LEARN[("learning_db\ncandidate_targets, gap_results,\nskill_course_mappings, enrollments,\nlearning_paths, learning_path_steps")]
    AI[("ai_db\njob_recommendations, interview_practices,\nchat_conversations, ai_drafts,\nai_usage, ai_logs")]
    NOTI[("notification_db\nnotifications, system_announcements,\nemail_templates")]
    AUDIT[("audit_db\naudit_logs, edit_history\n(append-only)")]

    AUTH -. "user_id (UUID)" .-> PROF
    AUTH -. "user_id (UUID)" .-> JOB
    AUTH -. "user_id (UUID)" .-> REC
    AUTH -. "user_id (UUID)" .-> LEARN
    AUTH -. "user_id (UUID)" .-> AI
    PROF -. "profile / cv / skills" .-> ASSESS
    JOB -. "job_id / company_id" .-> REC
    JOB -. "job_id / skills" .-> LEARN
    EVID -. "complaint / report" .-> ASSESS
    EVID -. "disciplinary execution" .-> JOB
    REC -. "events (REST)" .-> NOTI
    JOB -. "events (REST)" .-> NOTI
    LEARN -. "events (REST)" .-> NOTI
    REC -. "audit (REST)" .-> AUDIT
    EVID -. "audit (REST)" .-> AUDIT
    ASSESS -. "audit (REST)" .-> AUDIT
```

---

## 3. Chi tiết bảng theo từng Database

### 3.1. `auth_db` (`backend/auth-service`)
- **`users`**: Tài khoản người dùng toàn hệ thống (`UUID id`, `email`, `password_hash` BCrypt, `role`, `lms_user_id`, `must_change_password`, `failed_attempts`, `locked_until`, trạng thái hoạt động).
- **`used_sso_tickets`**: Lưu vé SSO đã tiêu thụ để chống phát lại (replay attack) trong khung hiệu lực 60 giây.
- **`password_reset_tokens`**: Token đặt lại mật khẩu dạng băm (hết hạn 30 phút, dùng một lần).
- **`login_histories`**: Nhật ký lịch sử đăng nhập theo tài khoản.
- **`system_settings`**: Cấu hình vận hành hệ thống do `ADMIN` quản lý.

### 3.2. `profile_db` (`backend/profile-service`)
- **Hồ sơ & CV**: `candidate_profiles` (trạng thái công khai, `public_consent`, duyệt hồ sơ), `cvs`, `cv_sections`, `educations`, `certificates`, `portfolio_projects`, `portfolio_media`, `files`.
- **Duyệt hồ sơ & Quyền liên hệ**: `profile_reviews`, `profile_edits`, `contact_requests`, `contact_access_logs`.
- **Thực tập & Đồng bộ nguồn ngoài**: `internships`, `internship_tasks`, `external_records`, `manual_overrides`, `sync_runs`, `sync_run_sources`, `mentor_candidate_assignments`.
- **Bảng kế thừa giai đoạn chuyển giao sang `assessment-service`**: `skills`, `skill_mappings`, `skill_evidences`, `skill_scores`, `score_weights`, `score_source_weights`, `score_adjustments`, `candidate_composite_scores`, `badge_rules`, `profile_badges`, `evaluation_templates`, `evaluation_criteria`, `evaluations`, `evaluation_scores`, `change_logs`, `data_reports` *(nguồn dữ liệu chuẩn hiện tại nằm tại `assessment_db` và `evidence_db`)*.

### 3.3. `assessment_db` (`backend/assessment-service`)
- **Kỹ năng & Đề đánh giá**: `skills`, `skill_mappings`, `assessment_types`, `assessments`, `assessment_questions`, `assessment_attempts`.
- **Bằng chứng & Chỉ số năng lực**: `skill_evidences`, `skill_scores`, `score_weights`, `score_adjustments`, `candidate_composite_scores`, `change_logs`.
- **Phiếu đánh giá Mentor & Tự đánh giá**: `evaluation_templates`, `evaluation_criteria`, `evaluations`, `evaluation_scores`, `evaluation_jd_skill_scores` (đánh giá năng lực ứng viên theo từng kỹ năng JD), `self_assessments`, `self_assessment_scores`.
- **Huy hiệu**: `badge_rules`, `profile_badges`.

### 3.4. `evidence_db` (`backend/evidence-service`)
- **`evidence_reports`**: Yêu cầu "Báo sai" bằng chứng của ứng viên chờ quản trị xử lý.
- **`violation_reports`**: Báo cáo vi phạm từ người dùng/doanh nghiệp.
- **`intern_complaints`**, **`intern_complaint_histories`**: Khiếu nại trong quá trình thực tập IOC và lịch sử xử lý từng bước.

### 3.5. `job_db` (`backend/job-service`)
- **Doanh nghiệp & Tin tuyển dụng**: `companies`, `company_actions`, `jobs` (hỗ trợ `visibility`: `PUBLIC` / `PRIVATE`, `status`: `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` / `CLOSED`), `job_skills`, `users` (bản sao cục bộ tối thiểu phục vụ truy vấn).
- **Tương tác & Điểm khớp**: `match_scores`, `saved_jobs`, `job_shortlists`, `job_invitations`, `job_views`.
- **Thực tập nội bộ (IOC) & Kỷ luật**: `job_enrolled_candidates`, `internal_internship_proposals`, `internal_internship_proposal_candidates`, `internal_internship_proposal_messages`, `complaint_execution_logs`, `intern_disciplinary_restrictions`.

### 3.6. `recruitment_db` (`backend/recruitment-service`)
- **Đơn ứng tuyển**: `recruitments` (có cột `version` phục vụ optimistic locking `@Version`), `recruitment_status_history` (lưu vết chuyển trạng thái kèm lý do và nhãn vòng bị loại), `employment_records`.
- **Phỏng vấn & Ghi hình**: `interview_rounds`, `interview_slots`, `interview_schedules` (có cột `version`), `interview_recordings`, `evaluation_links`.
- **Offer**: `offers` (có cột `version`, tự động chuyển `EXPIRED` khi quá hạn phản hồi).
- **Thực tập IOC**: `internship_batches`, `internship_placements` (có unique constraint chống trùng phân công active và trạng thái `COMPLETED`).
- **Liên hệ & Shortlist kế thừa**: `partner_accounts`, `shortlists`, `interview_requests`, `interview_request_history`, `contact_grants`, `profile_access_logs`.

### 3.7. `learning_db` (`backend/learning-service`)
- **Mục tiêu & Skill Gap**: `target_positions`, `position_skills`, `candidate_targets`, `gap_results`, `candidate_profiles` (snapshot tối thiểu phục vụ tra cứu upskilling).
- **Khóa học & Ghi danh LMS**: `courses`, `course_skill_map`, `skill_course_mappings`, `enrollments` (có cờ `skill_synced BOOLEAN NOT NULL DEFAULT FALSE` từ `V6__add_enrollment_skill_synced.sql` để tự động retry đồng bộ bằng chứng kỹ năng khi `assessment-service` tạm gián đoạn).
- **Lộ trình học bổ sung**: `learning_paths`, `learning_path_steps`.

### 3.8. `notification_db` (`backend/notification-service`)
- **`notifications`**: Thông báo in-app theo người dùng, có khóa duy nhất `(user_id, idempotency_key)` để chống gửi trùng.
- **`system_announcements`**: Thông báo toàn hệ thống.
- **`email_templates`**: Mẫu nội dung email thông báo.

### 3.9. `audit_db` (`backend/audit-service`)
- **`audit_logs`**: Nhật ký kiểm toán thao tác hệ thống (append-only, không cho phép sửa/xóa).
- **`edit_history`**: Lịch sử chỉnh sửa dữ liệu nhạy cảm (`entity_type`, `entity_id`, giá trị trước/sau, lý do, người thực hiện).

### 3.10. `ai_db` (`ai_career_service`)
- **Tính năng AI**: `job_recommendations`, `interview_practices`, `practice_questions`, `chat_conversations`, `chat_messages`, `ai_drafts`.
- **Kiểm soát & Giám sát AI**: `ai_usage`, `ai_draft_usage` (giới hạn quota theo ngày/tài khoản), `ai_config` (cấu hình provider/model động), `ai_logs` (nhật ký tương tác đã che PII, tự động dọn định kỳ).

---

## 4. Quy tắc quản lý Schema & Migration

1. **Khóa chính**: Thống nhất dùng `UUID` cho các thực thể chính để dễ tham chiếu liên service.
2. **Flyway Migration**:
   - Đặt trong `src/main/resources/db/migration/` của từng service.
   - Không bao giờ có 2 file trùng version prefix (`V<x>__` hoặc `V<YYYYMMDD_NN>__`) trong cùng một service.
   - Môi trường production chạy `ddl-auto: validate` và `validate-on-migrate: true`.
3. **Đồng thời (Concurrency)**: Các thực thể chuyển trạng thái nhạy cảm (`recruitments`, `offers`, `interview_schedules`) sử dụng cột `version` với JPA `@Version` (optimistic locking) để chống ghi đè khi nhiều người thao tác đồng thời.
4. **Tính bất biến (Append-only)**: `audit_logs`, `edit_history`, `recruitment_status_history` chỉ thêm mới bản ghi, không sửa hoặc xóa.
