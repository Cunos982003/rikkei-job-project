# Rikkei Jobs – Thiết Kế Cơ Sở Dữ Liệu (ERD & DBD – PostgreSQL 17)

Tài liệu này mô tả đầy đủ **ERD (mức khái niệm)** và **DBD (mức vật lý)** của hệ thống **Rikkei Jobs** trên cụm **PostgreSQL 17** theo mô hình **Database-per-Service**: **10 cơ sở dữ liệu độc lập**, **110 bảng hoạt động**, **53 khóa ngoại vật lý** (bao gồm 131 file Flyway migration hiện hành).

> [!TIP]
> **Xuất ảnh PNG/SVG/PDF cho báo cáo hoặc slide:** Toàn bộ 110 bảng đã được xuất sẵn sang file chuẩn DBML tại **[docs/schema.dbml](schema.dbml)** (có phân nhóm `TableGroup` theo màu cho 10 DB). Bạn chỉ cần mở [dbdiagram.io](https://dbdiagram.io) và dán nội dung file `docs/schema.dbml` để tự căn bố cục và xuất ảnh chất lượng cao.

> **Nguyên tắc sở hữu dữ liệu:** Mỗi microservice chỉ kết nối duy nhất database của riêng mình (`ddl-auto: validate` ở production). Khởi tạo cụm DB tự động qua [infra/init-db/01-create-databases.sql](../infra/init-db/01-create-databases.sql) và role giám sát chỉ đọc `prometheus_exporter` qua [infra/init-db/02-create-monitoring-user.sql](../infra/init-db/02-create-monitoring-user.sql). Liên kết xuyên service dùng khóa logic `UUID` qua REST nội bộ (`X-Internal-Service-Token`).

---

## 1. Tổng quan 10 Cơ Sở Dữ Liệu

| # | Database | Service sở hữu | Migrations | Số bảng | Số FK | Nhóm nghiệp vụ chính |
|---:|---|---|---:|---:|---:|---|
| 1 | `auth_db` | `auth-service` (`:8081`) | 11 | 5 | 1 | Tài khoản, SSO ticket chống dùng lại, đặt lại mật khẩu, lịch sử đăng nhập, cấu hình hệ thống |
| 2 | `profile_db` | `profile-service` (`:8082`) | 26 | 21 | 6 | Hồ sơ ứng viên, CV & các mục CV, portfolio & media, học vấn, chứng chỉ, tệp, consent, mở khóa liên hệ, outbox GDPR, đồng bộ nguồn ngoài |
| 3 | `evidence_db` | `evidence-service` (`:8083`) | 8 | 4 | 1 | Báo sai bằng chứng, báo cáo vi phạm, khiếu nại thực tập sinh & lịch sử xử lý |
| 4 | `assessment_db` | `assessment-service` (`:8084`) | 11 | 21 | 19 | Danh mục kỹ năng (`JAVA_CORE` chuẩn hóa) & đề đánh giá, bằng chứng & điểm kỹ năng có trọng số, phiếu đánh giá Mentor (kèm kỹ năng JD), tự đánh giá, huy hiệu |
| 5 | `job_db` | `job-service` (`:8085`) | 25 | 15 | 11 | Doanh nghiệp, JD (PUBLIC & PRIVATE IOC), kỹ năng JD, điểm khớp, ứng viên ghi danh thực tập (`ACTIVE/COMPLETED/CLOSED/REMOVED`), đề xuất IOC, kỷ luật thực tập, lưu việc & lời mời |
| 6 | `recruitment_db` | `recruitment-service` (`:8086`) | 23 | 17 | 8 | Đơn ứng tuyển (@Version), lịch sử trạng thái, vòng/khung giờ/lịch/ghi hình phỏng vấn (index tối ưu lịch & trùng lịch), Offer, đợt & phân công thực tập IOC, link đánh giá |
| 7 | `notification_db` | `notification-service` (`:8087`) | 7 | 3 | 0 | Thông báo in-app (idempotency key), thông báo toàn hệ thống (`@Version`), mẫu email |
| 8 | `audit_db` | `audit-service` (`:8088`) | 3 | 2 | 0 | Nhật ký thao tác bất biến (audit_logs) và lịch sử chỉnh sửa (edit_history) |
| 9 | `learning_db` | `learning-service` (`:8089`) | 7 | 11 | 4 | Vị trí mục tiêu, phân tích Skill Gap, ánh xạ kỹ năng–khóa học LMS, ghi danh (skill_synced), lộ trình & bước học bổ sung |
| 10 | `ai_db` | `ai_career_service` (`:8090`) | 10 | 11 | 3 | Gợi ý việc làm AI, luyện phỏng vấn giả định, hội thoại chat, nháp CV, giới hạn quota theo ngày (chat/CV/luyện PV bất biến), cấu hình & log AI |

---

## 2. Sơ đồ ERD tổng thể (Mức Khái Niệm / Nghiệp Vụ)

Sơ đồ ERD dưới đây thể hiện các thực thể nghiệp vụ cốt lõi và mối quan hệ logic giữa 10 bounded context trong hệ thống:

```mermaid
erDiagram
    USER ||--o| CANDIDATE_PROFILE : "sở hữu (profile_db)"
    USER ||--o{ LOGIN_HISTORY : "đăng nhập (auth_db)"
    USER ||--o{ NOTIFICATION : "nhận (notification_db)"
    USER ||--o{ AUDIT_LOG : "thực hiện (audit_db)"
    USER ||--o{ AI_INTERACTION : "tương tác AI (ai_db)"

    CANDIDATE_PROFILE ||--o{ CV : "có nhiều CV"
    CANDIDATE_PROFILE ||--o{ PORTFOLIO_PROJECT : "dự án"
    CANDIDATE_PROFILE ||--o{ CERTIFICATE : "chứng chỉ"
    CANDIDATE_PROFILE ||--o{ EDUCATION : "học vấn"
    CANDIDATE_PROFILE ||--o{ SKILL_SCORE : "chỉ số năng lực (assessment_db)"
    CANDIDATE_PROFILE ||--o{ PROFILE_BADGE : "được cấp huy hiệu"
    CANDIDATE_PROFILE ||--o{ EVALUATION : "được Mentor đánh giá"
    CANDIDATE_PROFILE ||--o{ LEARNING_PATH : "lộ trình học bù (learning_db)"

    SKILL ||--o{ SKILL_EVIDENCE : "bằng chứng xác thực"
    SKILL ||--o{ SKILL_SCORE : "tổng hợp điểm"
    SKILL ||--o{ BADGE_RULE : "quy tắc huy hiệu"
    SKILL ||--o{ SKILL_COURSE_MAPPING : "ánh xạ khóa LMS"
    SKILL_EVIDENCE ||--o{ EVIDENCE_REPORT : "báo sai (evidence_db)"

    COMPANY ||--o{ JOB : "đăng JD PUBLIC/PRIVATE (job_db)"
    JOB ||--o{ JOB_SKILL : "yêu cầu kỹ năng"
    JOB ||--o{ MATCH_SCORE : "điểm khớp ứng viên"
    JOB ||--o{ JOB_ENROLLED_CANDIDATE : "ghi danh IOC"
    JOB ||--o{ RECRUITMENT : "nhận đơn (recruitment_db)"

    RECRUITMENT ||--o{ RECRUITMENT_STATUS_HISTORY : "lịch sử trạng thái"
    RECRUITMENT ||--o{ INTERVIEW_ROUND : "các vòng phỏng vấn"
    RECRUITMENT ||--o{ INTERVIEW_SCHEDULE : "lịch phỏng vấn WebRTC/Meet"
    INTERVIEW_SCHEDULE ||--o{ INTERVIEW_RECORDING : "bản ghi hình"
    RECRUITMENT ||--o{ OFFER : "thư mời nhận việc"
    INTERNSHIP_BATCH ||--o{ INTERNSHIP_PLACEMENT : "phân công thực tập IOC"
```

---

## 3. Sơ đồ DBD mức vật lý theo từng Database (10 DB)

> Mỗi sơ đồ dưới đây được trích xuất trực tiếp từ Flyway migrations của từng service, thể hiện chính xác tên bảng, cột, kiểu dữ liệu PostgreSQL và khóa (`PK`, `FK`, `UK`).

### 3.1. `auth_db` (`auth-service` `:8081`)

- **Phạm vi**: Tài khoản, SSO ticket chống dùng lại, đặt lại mật khẩu, lịch sử đăng nhập, cấu hình hệ thống.
- **Thống kê**: `5` bảng · `1` khóa ngoại vật lý · `11` Flyway migrations.

```mermaid
erDiagram
    users ||--o{ password_reset_tokens : "user_id"

    users {
        uuid id PK
        varchar lms_user_id UK
        varchar email UK
        varchar full_name
        varchar role
        timestamptz created_at
        timestamptz updated_at
        varchar password
        int failed_login_attempts
        timestamptz locked_until
        uuid company_id
        boolean must_change_password
        varchar status
        varchar locked_reason
        timestamptz locked_at
    }
    used_sso_tickets {
        bigserial id PK
        varchar ticket UK
        timestamptz used_at
    }
    password_reset_tokens {
        bigserial id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at
        timestamptz used_at
        timestamptz created_at
    }
    login_histories {
        uuid id PK
        uuid user_id
        varchar email
        varchar ip_address
        varchar user_agent
        varchar status
        varchar failure_reason
        timestamptz created_at
    }
    system_settings {
        varchar setting_key PK
        text setting_value
        varchar category
        varchar description
        uuid updated_by
        timestamptz updated_at
    }
```

### 3.2. `profile_db` (`profile-service` `:8082`)

- **Phạm vi**: Hồ sơ ứng viên, CV & các mục CV, portfolio & media, học vấn, chứng chỉ, tệp, consent, mở khóa liên hệ, đồng bộ nguồn ngoài.
- **Thống kê**: `21` bảng · `6` khóa ngoại vật lý · `25` Flyway migrations *(gồm `V26__hs04_cv_badges_section.sql` bổ sung `BADGES` vào `cv_sections_section_type_check` và `V27__gdpr_erasure_jobs.sql` bổ sung bảng outbox `gdpr_erasure_jobs`)* .

```mermaid
erDiagram
    internships ||--o{ internship_tasks : "internship_id"
    sync_runs ||--o{ sync_run_sources : "run_id"
    portfolio_projects ||--o{ portfolio_media : "project_id"
    internships ||--o{ portfolio_projects : "internship_id"
    external_records ||--o{ manual_overrides : "record_id"
    cvs ||--o{ cv_sections : "cv_id"

    internships {
        uuid id PK
        uuid user_id
        varchar batch_id
        varchar batch_name
        varchar group_name
        varchar topic_name
        varchar mentor_email
        date start_date
        date end_date
        numeric final_score
        timestamptz synced_at
        uuid job_id
        varchar job_title
        varchar company_name
        uuid mentor_id
        varchar source
        varchar status
        timestamptz removed_at
        text removal_reason
    }
    internship_tasks {
        uuid id PK
        uuid internship_id FK
        varchar title
        numeric accepted_score
        timestamptz accepted_at
    }
    portfolio_projects {
        uuid id PK
        uuid user_id
        varchar source
        varchar source_ref
        varchar name
        varchar role
        timestamptz created_at
        uuid internship_id FK
        text description
        text tech_stack
        varchar repo_url
        varchar demo_url
        date start_date
        date end_date
        boolean visible
        int sort_order
        timestamptz updated_at
    }
    candidate_profiles {
        uuid user_id PK
        varchar full_name
        date dob
        varchar gender
        varchar phone
        varchar email
        varchar address
        varchar avatar_url
        varchar headline
        text summary
        varchar program
        varchar class_code
        varchar course_name
        varchar visibility
        timestamptz consent_at
        timestamptz consent_withdrawn_at
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }
    educations {
        uuid id PK
        uuid user_id
        varchar school
        varchar major
        date from_date
        date to_date
        numeric gpa
        text note
    }
    certificates {
        uuid id PK
        uuid user_id
        varchar name
        varchar issuer
        date issued_at
        date expires_at
        varchar file_url
        varchar file_type
    }
    profile_reviews {
        uuid id PK
        uuid user_id
        varchar action
        text reason
        uuid actor_id
        timestamptz created_at
    }
    profile_edits {
        uuid id PK
        uuid user_id
        varchar field
        text old_value
        text new_value
        text reason
        uuid staff_id
        timestamptz created_at
    }
    files {
        uuid id PK
        uuid user_id
        varchar filename
        varchar content_type
        bigint size_bytes
        varchar storage_path
        varchar purpose
        timestamptz created_at
    }
    score_source_weights {
        varchar source PK
        numeric weight
    }
    sync_runs {
        uuid id PK
        timestamptz started_at
        timestamptz completed_at
        varchar status
        text error
        varchar trigger
        uuid user_id
        timestamptz finished_at
        jsonb counts
    }
    sync_run_sources {
        uuid id PK
        uuid run_id FK
        varchar source
        varchar status
        timestamptz started_at
        timestamptz completed_at
        int records_processed
        text error
    }
    mentor_candidate_assignments {
        uuid id PK
        uuid mentor_id
        varchar mentor_email
        uuid candidate_user_id
        varchar batch_id
        uuid job_id
        varchar source
        varchar status
        uuid assigned_by
        timestamptz assigned_at
        timestamptz updated_at
    }
    portfolio_media {
        uuid id PK
        uuid project_id FK
        varchar url
        varchar media_type
        int sort_order
        timestamptz created_at
    }
    contact_requests {
        uuid id PK
        uuid company_id
        uuid hr_id
        uuid user_id
        uuid job_id
        text reason
        text reject_reason
        varchar status
        uuid reviewed_by
        timestamptz reviewed_at
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }
    contact_access_logs {
        uuid id PK
        uuid company_id
        uuid hr_id
        uuid user_id
        varchar via
        timestamptz created_at
    }
    external_records {
        uuid id PK
        uuid user_id
        varchar source
        varchar source_key
        jsonb payload
        timestamptz synced_at
    }
    manual_overrides {
        uuid id PK
        uuid record_id FK
        varchar field
        text value
        text reason
        uuid staff_id
        timestamptz created_at
    }
    cvs {
        uuid id PK
        uuid user_id
        varchar title
        varchar public_token UK
        boolean is_public
        varchar pdf_url
        timestamptz created_at
        timestamptz updated_at
        varchar target_position
        varchar template
    }
    cv_sections {
        uuid id PK
        uuid cv_id FK
        varchar section_type
        int sort_order
        jsonb item_ids
        boolean included
    }
    gdpr_erasure_jobs {
        uuid user_id PK
        varchar status
        text pending_services
        text last_error
        int attempts
        timestamptz next_retry_at
        timestamptz created_at
        timestamptz updated_at
    }
```

### 3.3. `evidence_db` (`evidence-service` `:8083`)

- **Phạm vi**: Báo sai bằng chứng, báo cáo vi phạm, khiếu nại thực tập sinh & lịch sử xử lý.
- **Thống kê**: `4` bảng · `1` khóa ngoại vật lý · `8` Flyway migrations *(gồm `V6__fix_evidence_reports_status_check.sql`, `V7__add_version_and_unique_open_reports.sql` bổ sung `@Version` + partial unique index và `V8__saga_execution_and_compensation.sql` bổ sung `EXECUTING` / `COMPENSATION_PENDING`)* .

```mermaid
erDiagram
    intern_complaints ||--o{ intern_complaint_histories : "complaint_id"

    evidence_reports {
        uuid id PK
        bigint version
        uuid evidence_id
        uuid user_id
        uuid reporter_id
        text reason
        varchar status
        uuid handled_by
        timestamptz created_at
        timestamptz resolved_at
        text resolution_note
        varchar target_type
        varchar target_label
        uuid assigned_mentor_id
        varchar assigned_mentor_email
        uuid forwarded_by
        timestamptz forwarded_at
        text admin_note
    }
    violation_reports {
        uuid id PK
        bigint version
        varchar target_type
        uuid target_id
        varchar target_label
        uuid reporter_id
        varchar category
        text reason
        varchar status
        text resolution_note
        uuid handled_by
        timestamptz created_at
        timestamptz resolved_at
    }
    intern_complaints {
        uuid id PK
        bigint version
        uuid job_id
        varchar job_title
        uuid company_id
        varchar company_name
        varchar ioc_batch_id
        varchar ioc_batch_name
        uuid hr_user_id
        varchar hr_name
        uuid violating_user_id
        varchar violating_user_name
        varchar violating_user_email
        uuid mentor_id
        varchar mentor_name
        varchar mentor_email
        varchar violation_type
        varchar confirmed_violation_type
        varchar title
        text description
        text evidence_note
        varchar status
        int revision_round
        uuid staff_reviewer_id
        text staff_review_note
        timestamptz staff_reviewed_at
        varchar proposed_action
        text mentor_resolution_note
        uuid replacement_user_id
        varchar replacement_user_name
        varchar replacement_user_email
        timestamptz mentor_responded_at
        uuid staff_approver_id
        text staff_rejection_reason
        text staff_suggestion
        text staff_approval_note
        timestamptz executed_at
        text execution_error
        timestamptz created_at
        timestamptz updated_at
    }
    intern_complaint_histories {
        uuid id PK
        uuid complaint_id FK
        int round_no
        varchar event_type
        uuid actor_id
        varchar actor_role
        varchar actor_name
        varchar from_status
        varchar to_status
        varchar proposed_action
        uuid replacement_user_id
        varchar replacement_user_name
        text reason
        text suggestion
        timestamptz created_at
    }
```

### 3.4. `assessment_db` (`assessment-service` `:8084`)

- **Phạm vi**: Danh mục kỹ năng & đề đánh giá, bằng chứng & điểm kỹ năng có trọng số, phiếu đánh giá Mentor (kèm kỹ năng JD), tự đánh giá, huy hiệu.
- **Thống kê**: `21` bảng · `19` khóa ngoại vật lý · `11` Flyway migrations *(gồm `V10__canonicalize_java_core_skill.sql` chuẩn hóa mã kỹ năng `JAVA` → `JAVA_CORE` và `V11__batch2_hardening.sql` bổ sung `evaluations.version` + constraint trigger `DEFERRABLE`)* .

```mermaid
erDiagram
    assessment_types ||--o{ assessments : "type_id"
    assessments ||--o{ assessment_questions : "assessment_id"
    assessments ||--o{ assessment_attempts : "assessment_id"
    skills ||--o{ skill_mappings : "skill_id"
    skills ||--o{ skill_evidences : "skill_id"
    skills ||--o{ skill_scores : "skill_id"
    skills ||--o{ score_adjustments : "skill_id"
    skills ||--o{ badge_rules : "skill_id"
    badge_rules ||--o{ profile_badges : "badge_rule_id"
    evaluation_templates ||--o{ evaluation_criteria : "template_id"
    skills ||--o{ evaluation_criteria : "skill_id"
    evaluation_templates ||--o{ evaluations : "template_id"
    evaluations ||--o{ evaluation_scores : "evaluation_id"
    evaluation_criteria ||--o{ evaluation_scores : "criterion_id"
    evaluation_templates ||--o{ self_assessments : "template_id"
    self_assessments ||--o{ self_assessment_scores : "assessment_id"
    skills ||--o{ self_assessment_scores : "skill_id"
    evaluations ||--o{ evaluation_jd_skill_scores : "evaluation_id"
    skills ||--o{ evaluation_jd_skill_scores : "skill_id"

    assessment_types {
        uuid id PK
        varchar code UK
        varchar name
        text description
        int duration_minutes
        smallint max_score
        timestamptz created_at
    }
    assessments {
        uuid id PK
        uuid type_id FK
        varchar title
        text description
        text instructions
        smallint passing_score
        int time_limit_minutes
        boolean is_active
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
    assessment_questions {
        uuid id PK
        uuid assessment_id FK
        text question_text
        varchar question_type
        jsonb options
        jsonb correct_answer
        text explanation
        smallint points
        int order_index
        timestamptz created_at
    }
    assessment_attempts {
        uuid id PK
        uuid assessment_id FK
        uuid user_id
        timestamptz started_at
        timestamptz completed_at
        smallint score
        smallint max_score
        decimal percentage
        varchar status
        jsonb answers
        timestamptz created_at
        timestamptz updated_at
    }
    skills {
        uuid id PK
        varchar code UK
        varchar name
        varchar group
        boolean active
    }
    skill_mappings {
        uuid id PK
        varchar source
        varchar source_code
        uuid skill_id FK
        numeric weight
    }
    skill_evidences {
        uuid id PK
        uuid user_id
        uuid skill_id FK
        varchar source
        varchar source_ref
        varchar title
        smallint score
        timestamptz recorded_at
        boolean verified
    }
    skill_scores {
        uuid user_id PK
        uuid skill_id FK,PK
        smallint verified_score
        smallint self_score
        varchar level
        timestamptz updated_at
    }
    score_weights {
        uuid id PK
        varchar source UK
        numeric weight
        timestamptz updated_at
        uuid updated_by
    }
    score_adjustments {
        uuid id PK
        uuid user_id
        uuid skill_id FK
        smallint old_score
        smallint new_score
        text reason
        uuid admin_id
        timestamptz created_at
        timestamptz removed_at
    }
    candidate_composite_scores {
        uuid user_id PK
        smallint overall_score
        varchar level
        int verified_skill_count
        timestamptz updated_at
    }
    badge_rules {
        uuid id PK
        varchar code UK
        varchar name
        varchar icon
        text description
        uuid skill_id FK
        numeric min_score
        boolean need_internship_task
        text rule_json
    }
    profile_badges {
        uuid id PK
        uuid user_id
        uuid badge_rule_id FK
        varchar granted_type
        timestamptz granted_at
        timestamptz revoked_at
        text grant_reason
        uuid grant_admin_id
        text revoke_reason
        uuid revoke_admin_id
    }
    evaluation_templates {
        uuid id PK
        varchar name
        text description
        varchar position
        varchar context
        boolean active
        timestamptz created_at
        timestamptz updated_at
        uuid created_by
        varchar batch_id
        varchar batch_name
    }
    evaluation_criteria {
        uuid id PK
        uuid template_id FK
        uuid skill_id FK
        varchar category
        text description
        numeric weight
        smallint min_score
        boolean required
        timestamptz created_at
    }
    evaluations {
        uuid id PK
        bigint version
        uuid template_id FK
        uuid user_id
        uuid mentor_id
        varchar context
        varchar batch_id
        uuid interview_round_id
        varchar period_label
        varchar status
        text overall_comment
        timestamptz submitted_at
        timestamptz created_at
        timestamptz updated_at
        varchar evaluation_mode
        uuid job_id
        varchar job_title_snapshot
        varchar company_name_snapshot
        varchar job_visibility_snapshot
    }
    evaluation_scores {
        uuid evaluation_id FK,PK
        uuid criterion_id FK,PK
        smallint score
        text comment
    }
    change_logs {
        uuid id PK
        varchar entity
        uuid entity_id
        varchar field
        text old_value
        text new_value
        text reason
        uuid admin_id
        timestamptz created_at
    }
    self_assessments {
        uuid id PK
        uuid user_id
        uuid template_id FK
        timestamptz submitted_at
    }
    self_assessment_scores {
        uuid assessment_id FK,PK
        uuid skill_id FK,PK
        smallint score
        text note
    }
    evaluation_jd_skill_scores {
        uuid id PK
        uuid evaluation_id FK
        uuid skill_id FK
        varchar job_skill_ref
        varchar skill_code
        varchar skill_name
        boolean required
        smallint min_score
        numeric weight
        smallint score
        text comment
        timestamptz created_at
    }
```

### 3.5. `job_db` (`job-service` `:8085`)

- **Phạm vi**: Doanh nghiệp, JD (PUBLIC & PRIVATE IOC), kỹ năng JD, điểm khớp, ứng viên ghi danh thực tập, đề xuất IOC, kỷ luật thực tập, lưu việc & lời mời.
- **Thống kê**: `15` bảng · `11` khóa ngoại vật lý · `27` Flyway migrations *(gồm `V26__expand_job_enrolled_status.sql` mở rộng `chk_job_enrolled_status` thành `ACTIVE`, `COMPLETED`, `CLOSED`, `REMOVED`, `V27__add_optimistic_lock_version_columns.sql` bổ sung `@Version` cho `jobs`, `internal_internship_proposals`, `complaint_execution_logs`, `V28__bilateral_proposal_handshake.sql` hỗ trợ luồng thương thảo 2 chiều `HR <-> Staff` trên `internal_internship_proposals`, và `V29__add_job_owner_hr_id.sql` bổ sung `owner_hr_id` phân quyền sở hữu JD nội bộ theo từng tài khoản HR)*.

```mermaid
erDiagram
    jobs ||--o{ saved_jobs : "job_id"
    jobs ||--o{ job_enrolled_candidates : "job_id"
    companies ||--o{ internal_internship_proposals : "company_id"
    jobs ||--o{ internal_internship_proposals : "created_job_id"
    internal_internship_proposals ||--o{ internal_internship_proposal_candidates : "proposal_id"
    internal_internship_proposals ||--o{ internal_internship_proposal_messages : "proposal_id"
    jobs ||--o{ complaint_execution_logs : "job_id"
    companies ||--o{ jobs : "company_id"
    jobs ||--o{ job_skills : "job_id"
    jobs ||--o{ match_scores : "job_id"
    companies ||--o{ company_actions : "company_id"

    job_shortlists {
        uuid job_id PK
        uuid user_id PK
        timestamptz created_at
    }
    job_invitations {
        uuid id PK
        uuid job_id
        uuid company_id
        uuid candidate_user_id
        varchar status
        text message
        timestamptz created_at
        timestamptz updated_at
    }
    job_views {
        uuid id PK
        uuid job_id
        uuid user_id
        timestamptz viewed_at
    }
    saved_jobs {
        uuid id PK
        uuid user_id
        uuid job_id FK
        timestamptz saved_at
    }
    companies {
        uuid id PK
        varchar name
        varchar tax_code UK
        varchar industry
        varchar size
        varchar address
        varchar city
        varchar website
        varchar logo_url
        text description
        varchar status
        varchar created_by
        timestamptz created_at
        timestamptz updated_at
    }
    job_enrolled_candidates {
        uuid id PK
        uuid job_id FK
        uuid user_id
        varchar candidate_email
        varchar candidate_name
        varchar batch_id
        varchar status
        uuid enrolled_by
        timestamptz enrolled_at
        timestamptz removed_at
        text removal_reason
        uuid source_complaint_id
    }
    internal_internship_proposals {
        uuid id PK
        uuid mentor_id
        varchar mentor_email
        varchar mentor_name
        uuid company_id FK
        uuid target_hr_id
        varchar title
        varchar position
        varchar ioc_batch_id
        varchar ioc_batch_name
        varchar group_name
        varchar topic_name
        int duration_weeks
        date start_date
        date end_date
        text message
        text hr_note
        varchar status
        uuid created_job_id FK
        uuid reviewed_by
        timestamptz reviewed_at
        timestamptz created_at
        timestamptz updated_at
        varchar created_by_role
        uuid created_by_user_id
        varchar created_by_name
        varchar target_hr_email
        varchar target_hr_name
        boolean hr_modified
        varchar awaiting_party
        varchar last_updated_by_role
        int revision_count
        text jd_draft_json
        uuid evaluation_template_id
        varchar evaluation_template_name
    }
    internal_internship_proposal_candidates {
        uuid id PK
        uuid proposal_id FK
        uuid user_id
        varchar candidate_email
        varchar candidate_name
        varchar note
    }
    internal_internship_proposal_messages {
        uuid id PK
        uuid proposal_id FK
        uuid sender_id
        varchar sender_role
        varchar sender_name
        text content
        timestamptz created_at
    }
    complaint_execution_logs {
        uuid complaint_id PK
        uuid job_id FK
        varchar action_type
        varchar violation_type
        uuid violating_user_id
        uuid replacement_user_id
        varchar sync_status
        text sync_warnings
        uuid executed_by
        timestamptz executed_at
    }
    intern_disciplinary_restrictions {
        uuid id PK
        uuid user_id
        uuid source_complaint_id UK
        varchar restriction_type
        varchar scope_batch_id
        text reason
        boolean active
        uuid created_by
        timestamptz created_at
        uuid lifted_by
        timestamptz lifted_at
    }
    jobs {
        uuid id PK
        uuid company_id FK
        varchar title
        varchar position
        varchar level
        varchar type
        int quantity
        varchar city
        varchar address
        varchar work_mode
        numeric salary_min
        numeric salary_max
        text description
        text requirements
        text benefits
        date deadline
        varchar status
        varchar rejected_reason
        varchar created_by
        uuid owner_hr_id
        timestamptz created_at
        timestamptz updated_at
        varchar reviewed_by
        timestamptz reviewed_at
    }
    job_skills {
        uuid job_id FK,PK
        varchar skill_id PK
        varchar skill_code
        varchar skill_name
        boolean required
        int min_score
    }
    match_scores {
        uuid job_id FK,PK
        uuid user_id PK
        numeric score
        boolean below_minimum
        text detail
        boolean stale
        timestamptz computed_at
    }
    company_actions {
        uuid id PK
        uuid company_id FK
        varchar action
        uuid target_id
        varchar reason
        varchar staff_id
        timestamptz created_at
    }
```

### 3.6. `recruitment_db` (`recruitment-service` `:8086`)

- **Phạm vi**: Đơn ứng tuyển (@Version), lịch sử trạng thái, vòng/khung giờ/lịch/ghi hình phỏng vấn, Offer, đợt & phân công thực tập IOC, link đánh giá.
- **Thống kê**: `17` bảng · `8` khóa ngoại vật lý · `22` Flyway migrations.

```mermaid
erDiagram
    interview_requests ||--o{ interview_request_history : "request_id"
    interview_requests ||--o{ contact_grants : "request_id"
    interview_schedules ||--o{ interview_recordings : "schedule_id"
    recruitments ||--o{ interview_rounds : "recruitment_id"
    interview_rounds ||--o{ interview_slots : "round_id"
    interview_rounds ||--o{ interview_schedules : "round_id"
    interview_slots ||--o{ interview_schedules : "slot_id"
    recruitments ||--o{ offers : "application_id"

    partner_accounts {
        uuid id PK
        uuid company_id
        varchar email UK
        varchar password_hash
        varchar full_name
        boolean must_change_password
        int failed_attempts
        timestamptz locked_until
        timestamptz created_at
    }
    shortlists {
        uuid company_id PK
        uuid user_id PK
        text note
        timestamptz created_at
    }
    interview_requests {
        uuid id PK
        uuid company_id
        uuid account_id
        uuid user_id
        varchar position
        timestamptz proposed_time
        varchar status
        varchar result
        uuid handled_by
        timestamptz created_at
        timestamptz updated_at
    }
    interview_request_history {
        uuid id PK
        uuid request_id FK
        varchar status_from
        varchar status_to
        uuid actor_id
        text note
        timestamptz created_at
    }
    contact_grants {
        uuid id PK
        uuid request_id FK,UK
        uuid company_id
        uuid user_id
        uuid granted_by
        timestamptz granted_at
    }
    profile_access_logs {
        bigserial id PK
        uuid account_id
        uuid user_id
        varchar access_type
        timestamptz created_at
    }
    evaluation_links {
        uuid id PK
        varchar token_hash UK
        varchar mentor_email
        uuid user_id
        uuid batch_id
        uuid evaluation_id
        timestamptz expires_at
        timestamptz used_at
        timestamptz created_at
        varchar lms_user_id
    }
    interview_recordings {
        uuid id PK
        uuid schedule_id FK
        int version_no
        varchar file_path
        int duration_seconds
        bigint size_bytes
        timestamptz recorded_at
        timestamptz created_at
        timestamptz downloaded_at
    }
    internship_placements {
        uuid id PK
        uuid job_id
        uuid user_id
        uuid application_id
        varchar batch_id
        varchar status
        uuid placed_by
        timestamptz placed_at
        uuid cancelled_by
        timestamptz cancelled_at
        varchar source
        uuid mentor_id
        varchar mentor_email
        uuid completed_by
        timestamptz completed_at
    }
    internship_batches {
        uuid id PK
        varchar batch_code UK
        varchar name
        date start_date
        date end_date
        varchar status
        text description
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
    recruitments {
        uuid id PK
        uuid job_id
        uuid company_id
        uuid user_id
        uuid cv_id
        varchar cv_snapshot_url
        text cover_letter
        varchar candidate_email
        smallint status
        timestamp created_at
        timestamp updated_at
    }
    recruitment_status_history {
        uuid id PK
        uuid recruitment_id
        smallint from_status
        smallint to_status
        uuid actor_id
        text note
        timestamp created_at
    }
    interview_rounds {
        uuid id PK
        uuid recruitment_id FK
        int round_no
        varchar name
        varchar interviewer_email
        timestamp scheduled_at
        varchar result
        int score
        text note
        timestamp created_at
    }
    interview_slots {
        uuid id PK
        uuid round_id FK
        timestamptz start_at
        timestamptz end_at
        varchar status
        timestamptz created_at
    }
    interview_schedules {
        uuid id PK
        uuid round_id FK
        uuid slot_id FK
        varchar meet_url
        timestamptz reminded_24h_at
        timestamptz reminded_1h_at
        varchar status
        timestamptz created_at
        timestamptz updated_at
    }
    offers {
        uuid id PK
        uuid application_id FK,UK
        varchar company_name
        varchar position
        numeric salary
        date start_date
        varchar work_location
        text note
        timestamptz response_deadline
        varchar status
        timestamptz responded_at
        text decline_reason
        timestamptz created_at
        timestamptz updated_at
    }
    employment_records {
        uuid id PK
        uuid user_id
        uuid company_id
        varchar company_name
        uuid job_id
        uuid application_id UK
        varchar position
        date start_date
        timestamptz confirmed_at
        timestamptz created_at
    }
```

### 3.7. `notification_db` (`notification-service` `:8087`)

- **Phạm vi**: Thông báo in-app (idempotency key), thông báo toàn hệ thống, mẫu email.
- **Thống kê**: `3` bảng · `0` khóa ngoại vật lý · `7` Flyway migrations *(gồm `V6__cleanup_duplicate_index_and_announcement_recovery.sql` và `V7__system_announcement_version.sql` bổ sung `@Version`)*.

```mermaid
erDiagram
    notifications {
        uuid id PK
        uuid user_id
        varchar type
        varchar title
        text body
        timestamptz read_at
        timestamptz created_at
        varchar recipient_role
        varchar action_url
        text metadata
        varchar idempotency_key
    }
    system_announcements {
        uuid id PK
        varchar title
        text content
        text target_roles
        uuid created_by
        timestamptz created_at
        int recipient_count
        varchar status
        timestamptz sent_at
        timestamptz completed_at
        text error_message
        bigint version
    }
    email_templates {
        varchar code PK
        varchar subject
        text body
        jsonb variables
        varchar default_subject
        text default_body
        uuid updated_by
        timestamptz updated_at
    }
```

### 3.8. `audit_db` (`audit-service` `:8088`)

- **Phạm vi**: Nhật ký thao tác bất biến (audit_logs) và lịch sử chỉnh sửa (edit_history).
- **Thống kê**: `2` bảng · `0` khóa ngoại vật lý · `3` Flyway migrations.

```mermaid
erDiagram
    edit_history {
        uuid id PK
        varchar entity_type
        uuid entity_id
        varchar action
        jsonb value_before
        jsonb value_after
        varchar reason
        uuid actor_id
        timestamptz created_at
    }
    audit_logs {
        uuid id PK
        varchar actor_type
        uuid actor_id
        varchar action
        varchar target_type
        uuid target_id
        jsonb detail
        timestamptz created_at
        uuid event_id
    }
```

### 3.9. `learning_db` (`learning-service` `:8089`)

- **Phạm vi**: Vị trí mục tiêu, phân tích Skill Gap, ánh xạ kỹ năng–khóa học LMS, ghi danh (skill_synced), lộ trình & bước học bổ sung.
- **Thống kê**: `11` bảng · `4` khóa ngoại vật lý · `7` Flyway migrations *(gồm `V7__learning_hardening.sql` bổ sung partial unique index `uq_learning_paths_user_active` và index `idx_gap_results_user_target`)*.

```mermaid
erDiagram
    target_positions ||--o{ position_skills : "position_id"
    target_positions ||--o{ candidate_targets : "position_id"
    courses ||--o{ course_skill_map : "course_id"
    learning_paths ||--o{ learning_path_steps : "path_id"

    target_positions {
        uuid id PK
        varchar code UK
        varchar name
        text description
        timestamptz created_at
    }
    position_skills {
        uuid position_id FK,PK
        varchar skill_id PK
        varchar skill_name
        int min_score
        boolean is_mandatory
    }
    candidate_targets {
        uuid user_id PK
        varchar target_type
        uuid position_id FK
        varchar job_id
        timestamptz chosen_at
    }
    gap_results {
        uuid id PK
        uuid user_id
        varchar target_type
        varchar target_id
        varchar skill_id
        varchar skill_name
        int required
        int current
        int gap
        varchar priority
        timestamptz computed_at
    }
    courses {
        uuid id PK
        varchar code UK
        varchar name
        text description
        varchar level
        timestamptz created_at
    }
    course_skill_map {
        uuid course_id FK,PK
        varchar skill_id PK
        numeric weight
    }
    skill_course_mappings {
        uuid id PK
        varchar skill_id
        varchar lms_course_id
        varchar course_name
        text lesson_hint
        int level_from
        int level_to
        timestamptz created_at
    }
    enrollments {
        uuid id PK
        uuid user_id
        varchar lms_course_id
        varchar skill_id
        varchar status
        numeric progress
        numeric score
        timestamptz enrolled_at
        timestamptz completed_at
        boolean skill_synced
    }
    learning_paths {
        uuid id PK
        uuid user_id
        varchar target_type
        varchar target_id
        numeric readiness_at_start
        varchar status
        timestamptz created_at
    }
    learning_path_steps {
        uuid id PK
        uuid path_id FK
        int step_order
        varchar skill_id
        varchar lms_course_id
        varchar status
        timestamptz done_at
    }
    candidate_profiles {
        uuid user_id PK
        varchar full_name
        varchar email
        varchar phone
        varchar class_code
        varchar course_name
        timestamptz created_at
    }
```

### 3.10. `ai_db` (`ai_career_service` `:8090`)

- **Phạm vi**: Gợi ý việc làm AI, luyện phỏng vấn giả định, hội thoại chat, nháp CV, giới hạn quota theo ngày, cấu hình & log AI.
- **Thống kê**: `11` bảng · `3` khóa ngoại vật lý · `10` Flyway migrations.

```mermaid
erDiagram
    interview_practices ||--o{ practice_questions : "practice_id"
    interview_practices ||--o{ chat_conversations : "practice_id"
    chat_conversations ||--o{ chat_messages : "conversation_id"

    job_recommendations {
        uuid id PK
        uuid user_id
        uuid job_id
        double score
        varchar explanation
        timestamptz created_at
        varchar input_hash
    }
    interview_practices {
        uuid id PK
        uuid user_id
        uuid job_id
        varchar job_title
        varchar status
        double overall_score
        text summary
        timestamptz created_at
    }
    practice_questions {
        uuid id PK
        uuid practice_id FK
        int q_order
        text question
        varchar type
        text answer
        int score
        text feedback
        text suggestion
        timestamptz started_at
        timestamptz deadline_at
        boolean timed_out
    }
    chat_conversations {
        uuid id PK
        uuid user_id
        varchar title
        varchar mode
        uuid job_id
        uuid practice_id FK
        timestamptz created_at
    }
    chat_messages {
        uuid id PK
        uuid conversation_id FK
        varchar role
        text content
        int tokens
        timestamptz created_at
    }
    ai_usage {
        uuid user_id PK
        date date PK
        int count
    }
    ai_drafts {
        uuid id PK
        uuid user_id
        uuid cv_id
        varchar section
        uuid project_id
        uuid target_job_id
        jsonb input_snapshot
        text output
        jsonb warnings
        varchar status
        timestamptz created_at
    }
    ai_draft_usage {
        uuid user_id PK
        date date PK
        int count
    }
    ai_practice_usage {
        uuid user_id PK
        date date PK
        int count
    }
    ai_config {
        uuid id PK
        varchar provider
        varchar model
        double temperature
        int max_tokens
        int daily_limit_per_user
        int practice_question_seconds
        int practice_daily_limit
        int draft_daily_limit
        int draft_max_per_cv
        int log_retention_days
        boolean enabled
        uuid updated_by
        timestamptz updated_at
    }
    ai_logs {
        uuid id PK
        uuid user_id
        varchar feature
        varchar provider
        varchar model
        text prompt_masked
        text response
        int tokens_in
        int tokens_out
        bigint latency_ms
        varchar status
        timestamptz created_at
    }
```

---

## 4. Quy tắc quản lý Schema, Migration & Concurrency

1. **Khóa chính (`UUID`)**: Thống nhất dùng `UUID` cho thực thể chính để tham chiếu an toàn xuyên service mà không lộ số thứ tự tuần tự.
2. **Flyway Migration**:
   - Đặt trong `src/main/resources/db/migration/` của từng service.
   - Không bao giờ để trùng version prefix (`V<x>__` hoặc `V<YYYYMMDD_NN>__`) trong cùng một service.
   - Môi trường production dùng `ddl-auto: validate` (mọi thay đổi cấu trúc bảng bắt buộc đi qua file migration).
3. **Kiểm soát đồng thời (Optimistic Locking)**: `recruitments`, `offers`, `interview_schedules` trong `recruitment_db` sử dụng cột `version` (`@Version`) để chặn race condition khi chuyển trạng thái đồng thời.
4. **Tính bất biến (Append-only)**: `audit_logs`, `edit_history` (`audit_db`) và `recruitment_status_history` (`recruitment_db`) chỉ cho phép thêm mới bản ghi, không sửa hoặc xóa.
5. **Chống gửi trùng & retry an toàn**:
   - `notification_db.notifications` dùng unique constraint `(user_id, idempotency_key)`.
   - `learning_db.enrollments` dùng cờ `skill_synced` để `DailyEnrollmentSyncJob` tự động retry đồng bộ bằng chứng kỹ năng sang `assessment-service` nếu lần đồng bộ trước gặp sự cố.
