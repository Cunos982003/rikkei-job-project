# Kế Hoạch Phát Triển Chi Tiết: Đánh Giá Kỹ Năng Mentor Theo JD/IOC & Luồng JD Nội Bộ (Private JD)

> **Dự án:** Rikkei Jobs (Microservices Architecture)  
> **Phạm vi:** `job-service`, `recruitment-service`, `profile-service`, `assessment-service`, `auth-service`, `notification-service`, `audit-service`, `api-gateway`, `mock/`, `frontend/`  
> **Mục tiêu:** Thiết kế kiến trúc tối ưu, luồng dữ liệu (Data Flow), luồng vận hành (Operational Flow), thiết kế DB/API/Mock/FE và lộ trình triển khai khép kín cho 2 nhóm yêu cầu liên thông:
> 1. **Form đánh giá kỹ năng của Mentor theo quy trình 3 bước bắt buộc (`Ứng viên -> JD tham gia -> Kỹ năng của JD`) tham chiếu đợt thực tập IOC** + chuẩn hóa mockdata phân công `Mentor -> Assign [candidateIds]`.
> 2. **Quy trình phối hợp Mentor ↔ HR tạo JD nội bộ (`PRIVATE`)**, gán Mentor phụ trách, chọn đợt thực tập IOC và ghi danh danh sách ứng viên tham gia đồng bộ toàn hệ thống.

---

## Mục Lục

1. [Phân tích hiện trạng & các khoảng trống kiến trúc](#1-phân-tích-hiện-trạng--các-khoảng-trống-kiến-trúc)
2. [Kiến trúc mục tiêu & phân định trách nhiệm Microservices](#2-kiến-trúc-mục-tiêu--phân-định-trách-nhiệm-microservices)
3. [Luồng vận hành nghiệp vụ (Operational Workflows)](#3-luồng-vận-hành-nghiệp-vụ-operational-workflows)
4. [Luồng dữ liệu liên dịch vụ (End-to-End Data Flows)](#4-luồng-dữ-liệu-liên-dịch-vụ-end-to-end-data-flows)
5. [Thiết kế Cơ sở dữ liệu & Flyway Migrations](#5-thiết-kế-cơ-sở-dữ-liệu--flyway-migrations)
6. [Chuẩn hóa Mock Data (`mock/`)](#6-chuẩn-hóa-mock-data-mock)
7. [Thiết kế API Contracts & API Gateway Routing](#7-thiết-kế-api-contracts--api-gateway-routing)
8. [Thiết kế Giao diện Frontend (UX Wireflow & State Management)](#8-thiết-kế-giao-diện-frontend-ux-wireflow--state-management)
9. [Bảo mật, Phân quyền (RBAC), Chống rò rỉ dữ liệu & Xử lý lỗi](#9-bảo-mật-phân-quyền-rbac-chống-rò-rỉ-dữ-liệu--xử-lý-lỗi)
10. [Lộ trình triển khai theo Phase & Ma trận kiểm thử](#10-lộ-trình-triển-khai-theo-phase--ma-trận-kiểm-thử)

---

## 1. Phân tích hiện trạng & các khoảng trống kiến trúc

Qua khảo sát mã nguồn hiện tại của hệ thống, các mảnh ghép nền tảng (DG-01, DG-04, TT-01, TT-02, JD & `job_skills`) đã tồn tại nhưng **đang đứt gãy liên kết** giữa 4 service (`job-service`, `recruitment-service`, `profile-service`, `assessment-service`):

| Thành phần hiện tại | Vị trí trong mã nguồn | Hiện trạng đã có | Khoảng trống cần giải quyết |
| :--- | :--- | :--- | :--- |
| **Bảng `jobs` & `job_skills`** | `backend/job-service/.../Job.java`, `JobSkill.java`, `V4`, `V20` | Đã có `type = INTERNSHIP`, `preferred_batch`, `duration_weeks`, và danh sách `job_skills(job_id, skill_id, skill_code, skill_name, required, min_score)`. | **Chưa có** `visibility (PUBLIC/PRIVATE)`, `assigned_mentor_id`, `assigned_mentor_email`, `ioc_batch_id`, `proposal_id`; chưa có danh sách ứng viên nội bộ được ghi danh vào JD; `JobSearchService` hiện chỉ lọc `status = 'APPROVED'` nên có nguy cơ lộ JD Private nếu không chặn. |
| **Form tạo JD của HR** | `frontend/src/pages/hr/HrJobFormPage.tsx` | Đã có chọn `type = INTERNSHIP`, `preferredBatch`, `durationWeeks` và Bước 2 chọn `JobSkillPicker`. | **Chưa có** chế độ `JD Nội bộ (Private)`, ô chọn **Mentor phụ trách**, chọn **Đợt thực tập IOC** chuẩn hóa, chọn/nhập **danh sách ứng viên tham gia**, và luồng nhận đề xuất từ Mentor để pre-fill form. |
| **Ghép đợt thực tập (TT-02)** | `backend/recruitment-service/.../InternshipPlacementService.java` | Đã có `internship_placements(job_id, user_id, application_id, batch_id, status)`. | Chỉ cho phép ghép thủ công từng ứng viên đã có đơn `HIRED` từ luồng ứng tuyển công khai (`placeIntern`). **Chưa hỗ trợ** bulk-enroll ứng viên nội bộ từ Private JD của HR kèm tạo `recruitments` nội bộ và đồng bộ sang `profile-service`. |
| **Thực tập IOC (TT-01)** | `backend/profile-service/.../V1__init_profile_schema.sql`, `InternshipSyncService.java`, `InternalAssessmentBridgeController.java` | Bảng `internships(id, user_id, batch_id, batch_name, group_name, topic_name, mentor_email, start_date, end_date, final_score)` & `internship_tasks`. | **Chưa có cột `job_id` và `mentor_id`** trên `internships`; chỉ đồng bộ 1 chiều từ PM mock nên không biết đợt thực tập gắn với JD nào và không nhận bản ghi khởi tạo từ Private JD nội bộ. |
| **Form đánh giá Mentor (DG-01/DG-04)** | `backend/assessment-service/.../Evaluation.java`, `MentorEvaluationService.java`, `MentorTaskService.java`, `MentorEvaluationFormPage.tsx` | Chấm điểm theo `EvaluationTemplate` cố định (`template_id NOT NULL`), `evaluation_scores` tham chiếu `evaluation_criteria(id)`. | **Chưa có quy trình 3 bước bắt buộc** `Chọn Ứng viên -> Chọn JD của ứng viên -> Chấm trực tiếp kỹ năng của JD (job_skills)`. Mentor đang phải chọn từ 1 dropdown phẳng "ứng viên + đợt" và 1 mẫu khung chung không bám sát kỹ năng thực tế của JD. |
| **Đồng bộ kỹ năng `job_skills` ↔ `skills`** | `JobSkill.skillId` (`VARCHAR(64)`) vs `assessment-service.skills.id` (`UUID`) | `job-service` lưu `skill_id` dạng chuỗi (UUID string hoặc code như `JAVA_CORE`) + `skill_code`. | Cần bộ chuyển đổi chuẩn (Skill Resolver theo `UUID -> skill_code -> skill_name`) khi `assessment-service` kéo `job_skills` từ `job-service` để chấm và ghi `skill_evidences (source='MENTOR', verified=true)`. |
| **Mock Data (`mock/`)** | `mock/data/pm.json`, `placements.json`, `internships.json`, `jobs.json`, `users.json`, `mock/server.js` | `pm.json` chỉ có 3 sinh viên `std-001..003` cho `mentor1`; `placements.json` dùng ID giả `job-1`, `u-2..u-10` không khớp UUID trong `users.json` và `jobs.json`. | **Thiếu cấu trúc chuẩn phân công `Mentor -> Assign: [candidateIds]`**, thiếu JD Private mẫu, và ID giữa `users.json`, `jobs.json`, `pm.json`, `placements.json` chưa đồng nhất. |

---

## 2. Kiến trúc mục tiêu & phân định trách nhiệm Microservices

### 2.1. Nguyên tắc thiết kế cốt lõi

1. **Single Source of Truth (SSOT) rõ ràng theo bounded context**: Không truy vấn chéo database giữa các service; mọi giao tiếp liên service đi qua Internal REST API có xác thực `X-Internal-Service-Token` (tái sử dụng chuẩn hiện có của dự án).
2. **Bảo toàn 100% tương thích ngược (Backward Compatibility)**:
   - Không phá vỡ phiếu đánh giá theo mẫu (`TEMPLATE`) cũ của DG-01/DG-04 và ngữ cảnh phỏng vấn (`INTERVIEW`).
   - Hỗ trợ **Dual-mode Evaluation** trong `assessment-service`: `TEMPLATE` (mẫu chuẩn có sẵn) và `JD_SKILL` (chấm trực tiếp theo kỹ năng yêu cầu của JD tham chiếu đợt IOC).
3. **Cách ly tuyệt đối JD Nội bộ (`PRIVATE`)**: Mọi truy vấn công khai (tìm việc, gợi ý việc AI, lưu việc, xem chi tiết cho ứng viên ngoài danh sách) bắt buộc lọc `visibility = 'PUBLIC'` (trừ khi người gọi là HR sở hữu công ty, Staff/Admin, Mentor được assign, hoặc Ứng viên đã được ghi danh vào chính JD đó).
4. **Tính bất biến của bằng chứng đã nộp (Snapshot Integrity)**: Khi Mentor nộp phiếu đánh giá `JD_SKILL`, danh sách kỹ năng của JD (`skill_id`, `skill_code`, `skill_name`, `required`, `min_score`) được lưu snapshot vào bảng điểm. Nếu sau đó HR sửa đổi kỹ năng trên JD, phiếu đã `SUBMITTED` vẫn bảo toàn lịch sử chính xác.
5. **Idempotency & Chống lệch dữ liệu**: Các thao tác đồng bộ đa dịch vụ (HR tạo Private JD -> ghi danh `recruitment-service` -> đồng bộ `profile-service`) thiết kế idempotent theo khóa `(job_id, user_id)` và `(user_id, batch_id)`, kèm cơ chế retry/sync lại khi có lỗi tạm thời.

### 2.2. Sơ đồ kiến trúc liên dịch vụ

```mermaid
flowchart LR
    FE["Frontend React (Mentor / HR / Staff / Candidate)"] --> GW["API Gateway (8080)"]

    GW --> JOB["job-service (8085) - Private/Public JD, job_skills, proposals, enrolled_candidates"]
    GW --> REC["recruitment-service (8086) - recruitments INTERNAL_IOC, internship_placements"]
    GW --> PROF["profile-service (8082) - internships (job_id, mentor_id), tasks, assignments"]
    GW --> ASSESS["assessment-service (8084) - evaluations (TEMPLATE/JD_SKILL), skill_evidences, HS-01"]
    GW --> AUTH["auth-service (8081) - Danh sach Mentor / HR / Candidate"]
    GW --> NOTI["notification-service (8087) - Thong bao thoi gian thuc"]
    GW --> AUDIT["audit-service (8088) - Nhat ky nghiep vu"]

    JOB -- "1. Bulk enroll va placement" --> REC
    JOB -- "2. Upsert IOC internship va assign" --> PROF
    JOB -- "3. Lookup Mentor va Candidate" --> AUTH
    JOB -- "4. Thong bao va Audit" --> NOTI
    JOB -- "4. Thong bao va Audit" --> AUDIT

    ASSESS -- "5. DS ung vien duoc assign va IOC tasks" --> PROF
    ASSESS -- "6. DS JD tham gia va job_skills" --> JOB
    ASSESS -- "7. Placements bo sung" --> REC
    ASSESS -- "8. Recompute va mark match stale" --> JOB
    ASSESS -- "9. Thong bao ket qua cham" --> NOTI
    REC -- "Dong bo dot IOC (mock/pm)" --> MOCK["mock-server (9000) - pm.json, mentor_assignments.json"]
```

### 2.3. Phân định trách nhiệm từng service

| Service | Vai trò mới trong kiến trúc mục tiêu |
| :--- | :--- |
| **`job-service` (8085)** | Chủ sở hữu **Đề xuất thực tập nội bộ** (`Mentor -> HR`), **JD `PUBLIC`/`PRIVATE`**, gán `assigned_mentor_id/email`, gắn `ioc_batch_id/name`, danh sách ứng viên ghi danh (`job_enrolled_candidates`), và cung cấp Internal API trả danh sách JD + `job_skills` cho `assessment-service`. Là điều phối viên (Orchestrator) khi HR kích hoạt Private JD. |
| **`recruitment-service` (8086)** | Tiếp nhận yêu cầu Bulk Enroll từ `job-service` để tạo/cập nhật bản ghi `recruitments` (nguồn `INTERNAL_IOC`, trạng thái `HIRED`) và `internship_placements` (`PLACED`) theo `batch_id`, đồng thời đồng bộ thành viên vào đợt `lms-pm`. Cung cấp Internal API tra cứu các JD/đợt thực tập của 1 ứng viên. |
| **`profile-service` (8082)** | Lưu liên kết `internships.job_id`, `internships.mentor_id`, `internships.mentor_email` và bảng phân công `mentor_candidate_assignments` (hợp nhất dữ liệu từ PM mock + Private JD). Tự động tạo dự án Portfolio `source = IOC` và cung cấp dữ liệu `assigned candidates` + `internship_tasks` cho `assessment-service`. |
| **`assessment-service` (8084)** | Cung cấp 3 API tuần tự cho form đánh giá Mentor (`Assigned Candidates -> Candidate JDs -> JD Skills & IOC Context`), lưu phiếu `evaluation_mode = 'JD_SKILL'`, map `job_skills` sang `skills` chuẩn, sinh `skill_evidences (source='MENTOR', verified=true)`, chạy `recomputeSkills`, và đánh dấu `match_scores` stale. |
| **`auth-service` (8081)** | Bổ sung endpoint tra cứu danh sách Mentor đang hoạt động (`ROLE = MENTOR`, `status = ACTIVE`) cho HR chọn khi tạo Private JD (chỉ trả thông tin tối thiểu: `id`, `fullName`, `email`). |
| **`notification-service` & `audit-service`** | Gửi thông báo tức thời cho chuỗi sự kiện Đề xuất -> Chấp nhận/Từ chối -> Tạo Private JD -> Ghi danh ứng viên -> Mentor gửi đánh giá; lưu đầy đủ Audit Log. |

---

## 3. Luồng vận hành nghiệp vụ (Operational Workflows)

### 3.1. Luồng 1: Mentor ↔ HR đề xuất & tạo JD Nội bộ (Private JD) gắn IOC

```mermaid
flowchart TD
    S1["1. Mentor tao De xuat thuc tap noi bo (Cong ty, Dot IOC, De tai, DS Ung vien, Ghi chu)"] --> S2["2. Gui Notification cho HR - Trang thai: PENDING"]
    S2 --> S3{"3. HR xem de xuat va trao doi voi Mentor"}
    S3 -- "Can bo sung thong tin" --> S4["Trao doi trong thread de xuat - Trang thai: IN_DISCUSSION"]
    S4 --> S3
    S3 -- "Tu choi (kem ly do)" --> S5["Trang thai: REJECTED - Thong bao lai cho Mentor"]
    S3 -- "Chap nhan va Tao JD Private" --> S6["4. Mo Form Tao JD HR (Pre-fill: PRIVATE, INTERNSHIP, Mentor, Dot IOC, DS Ung vien) + Chon job_skills"]
    S6 --> S7["5. HR Xac nhan Tao va Kich hoat JD Private"]
    S7 --> S8["6. Dong bo 3 tang: job-service (Private JD + skills + enrolled) -> recruitment-service (HIRED + PLACED) -> profile-service (internships + Portfolio IOC + assign)"]
    S8 --> S9["7. Thong bao Mentor va Ung vien - Xuat hien ngay trong Ho so IOC va Form danh gia 3 buoc"]
```

**Chính sách trạng thái cho JD `PRIVATE` (tối ưu vận hành):**
- **JD `PUBLIC`**: Giữ nguyên luồng `DRAFT -> PENDING -> Staff duyệt -> APPROVED` (bắt buộc kiểm duyệt trước khi hiển thị công khai).
- **JD `PRIVATE` (Nội bộ IOC)**:
  - **Khuyến nghị (Mặc định):** Nếu công ty ở trạng thái `ACTIVE`, có `assignedMentorId`, `iocBatchId`, `>= 1` kỹ năng (`job_skills`) và `>= 1` ứng viên tham gia -> khi HR nhấn **"Kích hoạt JD nội bộ"** sẽ chuyển thẳng sang `APPROVED` (nhưng `visibility = 'PRIVATE'`, hoàn toàn ẩn khỏi tìm kiếm công khai) và ghi Audit Log để Staff/Admin giám sát trên trang quản trị.
  - **Lưu ý linh hoạt:** HR vẫn có thể lưu `DRAFT` trước khi kích hoạt, hoặc thêm/gỡ ứng viên nội bộ sau khi JD đang mở (có cơ chế đồng bộ bổ sung).
  - **Tùy chọn thay thế:** Nếu nghiệp vụ công ty yêu cầu Staff kiểm duyệt cả JD nội bộ, chỉ cần bật cờ cấu hình `app.jobs.private-require-staff-approval=true` (mặc định `false`).

### 3.2. Luồng 2: Mentor đánh giá kỹ năng ứng viên theo quy trình 3 bước bắt buộc

```mermaid
flowchart TD
    M0["Mentor mo man Danh gia ky nang (/mentor/evaluations/create)"] --> M1["BUOC 1 (BAT BUOC): Chon Ung vien trong DS duoc Assign cho Mentor"]
    M1 --> Check1{"Da chon Ung vien?"}
    Check1 -- "Chua chon" --> Lock2["Khoa Buoc 2 va Buoc 3 - Huong dan chon ung vien truoc"]
    Check1 -- "Da chon Ung vien U" --> M2["BUOC 2 (BAT BUOC): Tai va chon JD cua Ung vien U (Private & Public IOC, kem Dot IOC va so task)"]
    M2 --> Check2{"Co JD va da chon JD?"}
    Check2 -- "Chua co JD / Chua chon" --> Lock3["Khoa Buoc 3 - Goi y tao De xuat JD noi bo voi HR neu chua co JD"]
    Check2 -- "Da chon JD J (Dot IOC B)" --> M3["BUOC 3: Hien thi job_skills cua JD J + Panel tham chieu Task IOC B + Thanh truot 0-100 va nhan xet"]
    M3 --> SaveDraft["Auto-save ban nhap moi 30s va onBlur (status = DRAFT, mode = JD_SKILL)"]
    SaveDraft --> Submit["Mentor bam Gui phieu danh gia (Modal xac nhan khong the sua sau khi gui)"]
    Submit --> Valid{"Du diem 0-100 cho moi skill JD?"}
    Valid -- "Thieu ky nang" --> Err400["Bao loi 400 va highlight ky nang con thieu"]
    Valid -- "Hop le" --> Persist["Luu SUBMITTED + Snapshot JD skills -> Upsert skill_evidences (MENTOR, verified=true) -> recomputeSkills (HS-01) -> Mark match stale -> Gui Notification"]
```

**Hành vi khi người dùng thay đổi lựa chọn giữa chừng (UX Guardrails):**
- Nếu Mentor đang ở Bước 3 và đã nhập điểm (`isDirty = true`) mà đổi **Ứng viên (Bước 1)** hoặc đổi **JD (Bước 2)**: hiển thị hộp thoại xác nhận *"Bạn có thay đổi chưa lưu cho phiếu hiện tại. Lưu nháp trước khi chuyển hay bỏ qua?"*.
- Nếu cặp `(mentorId, userId, jobId, batchId)` đã có bản `DRAFT`: tự động nạp lại bản nháp đó (không mất dữ liệu khi F5).
- Nếu đã có phiếu `SUBMITTED` cho cặp đó: hiển thị badge **"Đã có 1 phiếu đã gửi"** kèm nút **"Xem lại phiếu đã gửi"** hoặc **"Tạo kỳ đánh giá bổ sung"** (ví dụ: Giữa kỳ / Cuối kỳ cho cùng JD & đợt IOC đó thông qua `periodLabel`).

---

## 4. Luồng dữ liệu liên dịch vụ (End-to-End Data Flows)

### 4.1. Sequence Diagram — Luồng HR chấp nhận đề xuất & tạo Private JD + Ghi danh ứng viên IOC

```mermaid
sequenceDiagram
    autonumber
    actor Mentor
    actor HR
    participant FE as Frontend
    participant JOB as job-service
    participant AUTH as auth-service
    participant REC as recruitment-service
    participant PROF as profile-service
    participant NOTI as notification-service
    participant AUDIT as audit-service

    Mentor->>FE: Tao de xuat thuc tap noi bo (companyId, iocBatchId, candidateIds[], topic, note)
    FE->>JOB: POST /api/v1/mentor/internal-proposals
    JOB->>AUTH: Verify HR/Company & resolve candidate emails/names
    JOB->>JOB: Luu internal_internship_proposals (PENDING) + proposal_candidates
    JOB-->>NOTI: Gui thong bao den HR cua cong ty
    JOB-->>FE: 201 Created (proposalId)

    HR->>FE: Xem danh sach de xuat & bam "Chap nhan va Tao JD Private"
    FE->>JOB: GET /api/v1/hr/internal-proposals/{id}
    FE->>FE: Pre-fill HrJobFormPage (visibility=PRIVATE, mentor, batch, candidates[])
    HR->>FE: Bo sung job_skills va bam "Kich hoat JD noi bo"

    FE->>JOB: POST /api/v1/jobs (visibility=PRIVATE, assignedMentorId, iocBatchId, candidateIds[], proposalId, skills[])
    JOB->>AUTH: Xac thuc assignedMentorId co role MENTOR & ACTIVE
    JOB->>JOB: Luu jobs (PRIVATE, APPROVED) + job_skills + job_enrolled_candidates
    JOB->>JOB: Cap nhat proposal.status = ACCEPTED, created_job_id = job.id

    JOB->>REC: POST /api/v1/recruitments/internal/ioc-enroll (jobId, companyId, batchId, candidateIds[], hrActorId)
    REC->>REC: Upsert recruitments (HIRED, source=INTERNAL_IOC) + internship_placements (PLACED)
    REC->>REC: Dong bo thanh vien vao PM batch (lms-pm / mock)
    REC-->>JOB: 200 OK (enrolledCount, placementIds[])

    JOB->>PROF: POST /api/v1/profiles/internal/internships/enroll (jobId, batchId, mentorId, candidateIds[])
    PROF->>PROF: Upsert internships (user_id, batch_id, job_id, mentor_id, mentor_email)
    PROF->>PROF: Upsert mentor_candidate_assignments + portfolio_projects (IOC)
    PROF-->>JOB: 200 OK (syncedCount)

    JOB-->>NOTI: Thong bao Mentor (duoc assign JD Private) & tung Ung vien (duoc them vao dot IOC)
    JOB-->>AUDIT: Ghi log PRIVATE_JD_CREATED & INTERN_BULK_ENROLLED
    JOB-->>FE: 201 Created (JobResponse + syncSummary)
```

### 4.2. Sequence Diagram — Luồng Mentor đánh giá 3 bước (`Ứng viên -> JD -> Kỹ năng JD`)

```mermaid
sequenceDiagram
    autonumber
    actor Mentor
    participant FE as Frontend
    participant ASSESS as assessment-service
    participant PROF as profile-service
    participant JOB as job-service
    participant REC as recruitment-service
    participant NOTI as notification-service

    Note over Mentor,FE: BUOC 1: Tai danh sach ung vien duoc assign cho Mentor
    Mentor->>FE: Mo trang Danh gia ky nang
    FE->>ASSESS: GET /api/v1/mentor/assigned-candidates
    ASSESS->>PROF: GET /api/v1/profiles/internal/mentor/assigned-candidates?mentorId=&mentorEmail=
    ASSESS->>JOB: GET /api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates
    ASSESS->>ASSESS: Hop nhat & deduplicate theo candidateUserId + dem so JD/phieu da cham
    ASSESS-->>FE: Danh sach AssignedCandidateDto[]

    Note over Mentor,FE: BUOC 2: Mentor chon 1 Ung vien -> Tai danh sach JD tham gia
    Mentor->>FE: Chon Ung vien (userId)
    FE->>ASSESS: GET /api/v1/mentor/assigned-candidates/{userId}/jds
    ASSESS->>ASSESS: Kiem tra quyen: userId co nam trong tap assigned cua Mentor khong (403/404 neu khong)
    ASSESS->>JOB: GET /api/v1/jobs/internal/candidates/{userId}/jds?mentorId=
    ASSESS->>REC: GET /api/v1/recruitments/internal/candidates/{userId}/placements
    ASSESS->>PROF: GET /api/v1/profiles/internal/internships/user/{userId}
    ASSESS->>ASSESS: Ket hop JD + Batch IOC + trang thai phieu danh gia (NONE/DRAFT/SUBMITTED)
    ASSESS-->>FE: Danh sach CandidateJobEvaluationOptionDto[]

    Note over Mentor,FE: BUOC 3: Mentor chon 1 JD -> Tai ky nang JD & tham chieu IOC
    Mentor->>FE: Chon JD (jobId, batchId)
    FE->>ASSESS: GET /api/v1/mentor/jds/{jobId}/evaluation-context?userId=&batchId=
    ASSESS->>JOB: GET /api/v1/jobs/internal/{jobId}/skills-detail
    ASSESS->>PROF: GET /api/v1/profiles/internal/internships/user/{userId}/tasks?batchId=
    ASSESS->>ASSESS: Map job_skills -> catalog skills + lay verified_score hien tai + phieu DRAFT (neu co)
    ASSESS-->>FE: JdEvaluationContextResponse (jdInfo, iocInternshipSummary, jdSkills[], existingDraft)

    Note over Mentor,FE: LUU NHAP & GUI PHIEU
    Mentor->>FE: Cham diem tung ky nang JD + Nhan xet -> Bam Gui phieu
    FE->>ASSESS: POST /api/v1/evaluations (mode=JD_SKILL, userId, jobId, batchId, jdSkillScores[])
    FE->>ASSESS: POST /api/v1/evaluations/{id}/submit
    ASSESS->>ASSESS: Validate du diem 0-100 cho moi skill cua JD
    ASSESS->>ASSESS: Luu SUBMITTED + upsert skill_evidences (MENTOR, verified=true)
    ASSESS->>ASSESS: Chay SkillRecomputeService.recomputeSkills(userId)
    ASSESS-->>JOB: Mark match_scores stale cho userId
    ASSESS-->>NOTI: Gui thong bao cho ung vien (kem ten JD, dot IOC, diem TB)
    ASSESS-->>FE: 200 OK (EvaluationDetailResponse)
```

---

## 5. Thiết kế Cơ sở dữ liệu & Flyway Migrations

> Toàn bộ tên phiên bản Flyway dưới đây đã được đối chiếu trực tiếp với thư mục `db/migration/` trên ổ đĩa và tuân thủ quy tắc an toàn khi chạy lại (`IF NOT EXISTS`, `ON CONFLICT DO NOTHING`).

### 5.1. Sơ đồ quan hệ dữ liệu tổng thể (Logical ER across Services)

```mermaid
erDiagram
    INTERNAL_INTERNSHIP_PROPOSALS ||--o{ INTERNAL_INTERNSHIP_PROPOSAL_CANDIDATES : "has candidates"
    INTERNAL_INTERNSHIP_PROPOSALS ||--o{ INTERNAL_INTERNSHIP_PROPOSAL_MESSAGES : "has discussion"
    INTERNAL_INTERNSHIP_PROPOSALS ||--o| JOBS : "creates private JD"
    JOBS ||--o{ JOB_SKILLS : "requires skills"
    JOBS ||--o{ JOB_ENROLLED_CANDIDATES : "enrolls internally"
    JOBS ||--o{ INTERNSHIP_PLACEMENTS : "linked by job_id"
    JOBS ||--o{ INTERNSHIPS : "referenced by job_id"
    INTERNSHIPS ||--o{ INTERNSHIP_TASKS : "has accepted tasks"
    EVALUATIONS ||--o{ EVALUATION_JD_SKILL_SCORES : "scores JD skills"
    EVALUATIONS ||--o{ EVALUATION_SCORES : "scores template criteria"
```

### 5.2. `job-service` — Migration `V21__private_jd_mentor_and_internal_proposals.sql`

*(Hiện tại mới nhất: `V20__tt02_job_internship_fields.sql` -> kế tiếp: `V21`)*

```sql
-- 1. Mo rong bang jobs cho Private JD, Assign Mentor & IOC Batch
ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ADD COLUMN IF NOT EXISTS assigned_mentor_id UUID,
    ADD COLUMN IF NOT EXISTS assigned_mentor_email VARCHAR(200),
    ADD COLUMN IF NOT EXISTS assigned_mentor_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS ioc_batch_id VARCHAR(100),
    ADD COLUMN IF NOT EXISTS ioc_batch_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS proposal_id UUID;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_jobs_visibility') THEN
        ALTER TABLE jobs ADD CONSTRAINT chk_jobs_visibility
            CHECK (visibility IN ('PUBLIC', 'PRIVATE'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_jobs_visibility_status
    ON jobs (visibility, status, deadline);
CREATE INDEX IF NOT EXISTS idx_jobs_assigned_mentor_id
    ON jobs (assigned_mentor_id) WHERE assigned_mentor_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_jobs_ioc_batch_id
    ON jobs (ioc_batch_id) WHERE ioc_batch_id IS NOT NULL;

-- 2. Bang ung vien duoc HR ghi danh truc tiep vao JD Private (kiem soat truy cap & tham chieu nhanh)
CREATE TABLE IF NOT EXISTS job_enrolled_candidates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    candidate_email VARCHAR(200),
    candidate_name VARCHAR(200),
    batch_id VARCHAR(100),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    enrolled_by UUID,
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    removed_at TIMESTAMPTZ,
    CONSTRAINT uq_job_enrolled_candidates UNIQUE (job_id, user_id),
    CONSTRAINT chk_job_enrolled_status CHECK (status IN ('ACTIVE', 'REMOVED'))
);

CREATE INDEX IF NOT EXISTS idx_job_enrolled_user_active
    ON job_enrolled_candidates (user_id, status);

-- 3. Bang De xuat thuc tap noi bo (Mentor -> HR)
CREATE TABLE IF NOT EXISTS internal_internship_proposals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id UUID NOT NULL,
    mentor_email VARCHAR(200) NOT NULL,
    mentor_name VARCHAR(200),
    company_id UUID NOT NULL REFERENCES companies(id),
    target_hr_id UUID,
    title VARCHAR(255) NOT NULL,
    position VARCHAR(255) NOT NULL,
    ioc_batch_id VARCHAR(100) NOT NULL,
    ioc_batch_name VARCHAR(200),
    group_name VARCHAR(200),
    topic_name VARCHAR(300),
    duration_weeks INTEGER,
    start_date DATE,
    end_date DATE,
    message TEXT,
    hr_note TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_job_id UUID REFERENCES jobs(id) ON DELETE SET NULL,
    reviewed_by UUID,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_proposal_status CHECK (status IN ('PENDING', 'IN_DISCUSSION', 'ACCEPTED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_proposals_mentor_status
    ON internal_internship_proposals (mentor_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_proposals_company_status
    ON internal_internship_proposals (company_id, status, created_at DESC);

-- 4. Danh sach ung vien Mentor de xuat trong phieu
CREATE TABLE IF NOT EXISTS internal_internship_proposal_candidates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposal_id UUID NOT NULL REFERENCES internal_internship_proposals(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    candidate_email VARCHAR(200),
    candidate_name VARCHAR(200),
    note VARCHAR(500),
    CONSTRAINT uq_proposal_candidate UNIQUE (proposal_id, user_id)
);

-- 5. Luong trao doi tin nhan ngan giua Mentor & HR tren tung de xuat
CREATE TABLE IF NOT EXISTS internal_internship_proposal_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposal_id UUID NOT NULL REFERENCES internal_internship_proposals(id) ON DELETE CASCADE,
    sender_id UUID NOT NULL,
    sender_role VARCHAR(20) NOT NULL,
    sender_name VARCHAR(200),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_proposal_messages_proposal
    ON internal_internship_proposal_messages (proposal_id, created_at ASC);
```

### 5.3. `recruitment-service` — Migration `V20261216_02__internal_ioc_enrollment_support.sql`

*(Hiện tại mới nhất: `V20261216_01__tt04_evaluation_links_string_ids.sql` -> kế tiếp: `V20261216_02`)*

```sql
-- Danh dau nguon ung tuyen de phan biet don ung tuyen cong khai vs ghi danh thuc tap noi bo (Private JD)
ALTER TABLE recruitments
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'DIRECT_APPLY',
    ADD COLUMN IF NOT EXISTS ioc_batch_id VARCHAR(100);

CREATE INDEX IF NOT EXISTS idx_recruitments_user_job_status
    ON recruitments (user_id, job_id, status);

-- Bo sung nguon & mentor_id tren internship_placements de truy van nhanh theo ung vien / mentor
ALTER TABLE internship_placements
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'STAFF_PLACED',
    ADD COLUMN IF NOT EXISTS mentor_id UUID,
    ADD COLUMN IF NOT EXISTS mentor_email VARCHAR(200);

CREATE INDEX IF NOT EXISTS idx_internship_placements_user_status
    ON internship_placements (user_id, status);
CREATE INDEX IF NOT EXISTS idx_internship_placements_mentor
    ON internship_placements (mentor_id, status) WHERE mentor_id IS NOT NULL;
```

### 5.4. `profile-service` — Migration `V23__internship_job_and_mentor_assignment.sql`

*(Hiện tại mới nhất: `V22__drop_migrated_assessment_tables.sql` -> kế tiếp: `V23`)*

```sql
-- 1. Bo sung job_id, mentor_id, source vao bang internships (tham chieu nguoc tu IOC -> JD)
ALTER TABLE internships
    ADD COLUMN IF NOT EXISTS job_id UUID,
    ADD COLUMN IF NOT EXISTS job_title VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS mentor_id UUID,
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'PM';

CREATE INDEX IF NOT EXISTS idx_internships_mentor_id
    ON internships (mentor_id) WHERE mentor_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_internships_job_id
    ON internships (job_id) WHERE job_id IS NOT NULL;

-- 2. Bang phan cong Mentor -> Ung vien (SSOT phia profile/IOC cho mapping { mentor, assign: [...] })
CREATE TABLE IF NOT EXISTS mentor_candidate_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id UUID NOT NULL,
    mentor_email VARCHAR(200) NOT NULL,
    candidate_user_id UUID NOT NULL,
    batch_id VARCHAR(100),
    job_id UUID,
    source VARCHAR(30) NOT NULL DEFAULT 'IOC_PM', -- IOC_PM | PRIVATE_JD | MANUAL
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE | INACTIVE
    assigned_by UUID,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_mca_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_mca_mentor_candidate_scope
    ON mentor_candidate_assignments (mentor_id, candidate_user_id, COALESCE(batch_id, ''), COALESCE(job_id, '00000000-0000-0000-0000-000000000000'::uuid));

CREATE INDEX IF NOT EXISTS idx_mca_mentor_active
    ON mentor_candidate_assignments (mentor_id, status);
CREATE INDEX IF NOT EXISTS idx_mca_mentor_email_active
    ON mentor_candidate_assignments (LOWER(TRIM(mentor_email)), status);
```

### 5.5. `assessment-service` — Migration `V7__jd_skill_evaluation_mode.sql`

*(Hiện tại mới nhất: `V6__seed_assessment_data.sql` -> kế tiếp: `V7`)*

**Phân tích lựa chọn thiết kế cho `assessment-service`:**
- **Tại sao không tạo `evaluation_template` ảo cho từng JD?** Vì sẽ làm phình bảng `evaluation_templates` của Admin/Staff, gây nhầm lẫn khi quản trị mẫu khung chuẩn, và khó quản lý đồng bộ khi HR cập nhật `job_skills`.
- **Thiết kế tối ưu — Dual-mode Evaluation (`TEMPLATE` | `JD_SKILL`) + Snapshot Table `evaluation_jd_skill_scores`:**
  - Giữ nguyên 100% bảng `evaluation_templates`, `evaluation_criteria`, `evaluation_scores` cho các phiếu cũ (`TEMPLATE`) -> **0 regression** cho DG-01/DG-04.
  - Mở rộng `evaluations` cho phép `template_id` nullable khi `evaluation_mode = 'JD_SKILL'`, bổ sung `job_id`, `job_title_snapshot`, `company_name_snapshot`, `job_visibility_snapshot`.
  - Tạo bảng `evaluation_jd_skill_scores` lưu điểm chấm từng kỹ năng của JD kèm metadata snapshot (`skill_id`, `skill_code`, `skill_name`, `required`, `min_score`, `weight`, `score`, `comment`).

```sql
-- 1. Mo rong bang evaluations ho tro Dual-Mode (TEMPLATE | JD_SKILL)
ALTER TABLE evaluations
    ALTER COLUMN template_id DROP NOT NULL;

ALTER TABLE evaluations
    ADD COLUMN IF NOT EXISTS evaluation_mode VARCHAR(20) NOT NULL DEFAULT 'TEMPLATE',
    ADD COLUMN IF NOT EXISTS job_id UUID,
    ADD COLUMN IF NOT EXISTS job_title_snapshot VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_name_snapshot VARCHAR(255),
    ADD COLUMN IF NOT EXISTS job_visibility_snapshot VARCHAR(20);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_evaluations_mode') THEN
        ALTER TABLE evaluations ADD CONSTRAINT chk_evaluations_mode
            CHECK (evaluation_mode IN ('TEMPLATE', 'JD_SKILL'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_evaluations_mode_target') THEN
        ALTER TABLE evaluations ADD CONSTRAINT chk_evaluations_mode_target
            CHECK (
                (evaluation_mode = 'TEMPLATE' AND template_id IS NOT NULL)
                OR (evaluation_mode = 'JD_SKILL' AND job_id IS NOT NULL)
            );
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_evaluations_mentor_user_job
    ON evaluations (mentor_id, user_id, job_id, batch_id) WHERE job_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_evaluations_user_submitted_mode
    ON evaluations (user_id, status, evaluation_mode);

-- 2. Bang diem ky nang theo JD (luu snapshot skill cua JD tai thoi diem cham)
CREATE TABLE IF NOT EXISTS evaluation_jd_skill_scores (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
    skill_id UUID REFERENCES skills(id),
    job_skill_ref VARCHAR(64) NOT NULL,
    skill_code VARCHAR(64),
    skill_name VARCHAR(150) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    min_score SMALLINT NOT NULL DEFAULT 0,
    weight NUMERIC(5,2) NOT NULL DEFAULT 1.00,
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_eval_jd_skill UNIQUE (evaluation_id, job_skill_ref)
);

CREATE INDEX IF NOT EXISTS idx_eval_jd_skill_scores_eval
    ON evaluation_jd_skill_scores (evaluation_id);
```

---

## 6. Chuẩn hóa Mock Data (`mock/`)

Để đồng bộ hoàn toàn giữa môi trường Mock (`mock/server.js`) và dữ liệu thật trên DB, thiết kế cấu trúc chuẩn sau trong thư mục `mock/data/`:

### 6.1. File mới `mock/data/mentor_assignments.json` (đúng cấu trúc `{ mentor, assign: [...] }`)

Dùng **UUID thật khớp với `mock/data/users.json`** (kèm alias `lmsUserId` và `numericAlias` nếu cần tra cứu ngắn gọn), tránh tình trạng ID lệch như `u-2..u-10` hiện nay:

```json
[
  {
    "mentor": "6d92183c-1eff-4ce5-9896-de3d1b9b364c",
    "mentorEmail": "mentor1@rikkeijobs.test",
    "mentorName": "Phạm Minh Đức",
    "assign": [
      "ed854c07-f3eb-48f1-a186-4e7135f54645",
      "797c5663-386b-4e96-9112-6d3e414b4449",
      "4a09b051-d7ab-40a5-8322-963ec9ebdbd7",
      "f848319f-9e6e-4815-a697-2fe2400fd32f"
    ],
    "assignLmsIds": ["std-001", "std-002", "std-003", "std-004"]
  },
  {
    "mentor": "3670bafc-9fef-40b2-a8b2-9cbab0804253",
    "mentorEmail": "mentor2@rikkeijobs.test",
    "mentorName": "Vũ Hoàng Nam",
    "assign": [
      "6257a31f-e618-4ec1-ad25-67574b41a04e",
      "c633fa6f-51e7-4257-a13b-9bc051acab55"
    ],
    "assignLmsIds": ["std-005", "std-006"]
  }
]
```

> **Ghi chú tương thích:** Khi `mock/server.js` đọc `assign`, hàm chuẩn hóa `normalizeCandidateId(rawId)` sẽ hỗ trợ cả 3 định dạng: UUID (`ed854c07-...`), LMS ID (`std-001`), và số thứ tự (`1 -> candidate1`, `2 -> candidate2`...) để tương thích với mọi script test cũ và mới.

### 6.2. Cập nhật đồng bộ các file mock liên quan

1. **`mock/data/jobs.json`**:
   - Thêm trường `visibility: "PUBLIC"` cho các JD hiện có.
   - Thêm ít nhất 2 **JD Thực tập Nội bộ (`visibility: "PRIVATE"`, `jobType: "INTERNSHIP"`)** gắn sẵn `assignedMentorId`, `assignedMentorEmail`, `iocBatchId`, `iocBatchName`, `enrolledCandidateIds`, và đầy đủ `jobSkills[]` (ví dụ: *"Thực tập sinh Java Banking Gateway — Nội bộ IOC B1"* cho `mentor1` + `candidate1, candidate3, candidate4`; *"Thực tập sinh Frontend E-Commerce — Nội bộ IOC B1"* cho `mentor1` + `candidate2`).
   - Đảm bảo ứng viên `candidate1` (`std-001`) tham gia **ít nhất 2 JD** (1 Private JD + 1 Public Internship JD) để test rõ bước chọn JD (Bước 2) trên giao diện!
2. **`mock/data/pm.json`**:
   - Bổ sung dữ liệu thực tập IOC cho `std-004`, `std-005`, `std-006` (khớp `mentor_assignments.json`) và gắn thêm trường `jobId` tương ứng vào từng bản ghi trong `internships`.
   - Thêm khóa `mentorAssignments` (hoặc expose qua endpoint `/pm/mentors/{mentorId}/assignments`) để `profile-service` có thể đồng bộ trực tiếp từ mock PM khi chạy TT-01/NT-05.
3. **`mock/data/placements.json`**:
   - Thay `job-1..job-4` và `u-2..u-10` bằng UUID thật khớp `jobs.json` và `users.json`, bổ sung `mentorId`, `mentorEmail`, `batchId: "IOC-2026-B1"`.
4. **`mock/data/internal_proposals.json` (file mới)**:
   - Seed 2 đề xuất thực tập nội bộ mẫu (1 `PENDING` cho HR test duyệt & tạo Private JD, 1 `ACCEPTED` đã liên kết tới Private JD mẫu).
5. **`mock/server.js`**:
   - Cập nhật `GET /api/v1/jobs`: lọc bỏ `visibility === "PRIVATE"` khỏi danh sách công khai.
   - Bổ sung các mock endpoint khớp 100% hợp đồng API ở Mục 7: `/pm/mentors/:id/assignments`, `/api/v1/mentor/assigned-candidates`, `/api/v1/mentor/assigned-candidates/:userId/jds`, `/api/v1/mentor/jds/:jobId/evaluation-context`, `/api/v1/mentor/internal-proposals`, `/api/v1/hr/internal-proposals`.

---

## 7. Thiết kế API Contracts & API Gateway Routing

### 7.1. Nhóm API Đề xuất thực tập nội bộ & Private JD (`job-service`)

| Method & Endpoint | Quyền (RBAC) | Mô tả & Logic nghiệp vụ |
| :--- | :--- | :--- |
| `POST /api/v1/mentor/internal-proposals` | `MENTOR` | Mentor tạo đề xuất thực tập nội bộ gửi HR công ty (`companyId`, `iocBatchId`, `iocBatchName`, `title`, `position`, `topicName`, `groupName`, `durationWeeks`, `startDate`, `endDate`, `candidateIds[]`, `message`). Validate `candidateIds` không rỗng & hợp lệ. Gửi notification cho toàn bộ HR thuộc `companyId`. |
| `GET /api/v1/mentor/internal-proposals` | `MENTOR` | Danh sách đề xuất do Mentor hiện tại tạo (lọc theo `status`, `iocBatchId`, phân trang). |
| `GET /api/v1/hr/internal-proposals` | `HR` | Danh sách đề xuất gửi đến công ty của HR hiện tại (`principal.companyId`), kèm số lượng ứng viên và trạng thái. |
| `GET /api/v1/internal-proposals/{id}` | `MENTOR` (chủ đề xuất), `HR` (cùng công ty), `STAFF`, `ADMIN` | Xem chi tiết đề xuất, danh sách ứng viên đính kèm (tên, email, điểm kỹ năng tóm tắt), và luồng trao đổi tin nhắn. |
| `POST /api/v1/internal-proposals/{id}/messages` | `MENTOR` (chủ), `HR` (cùng công ty) | Gửi tin nhắn trao đổi qua lại ngay trên đề xuất; tự động chuyển `PENDING -> IN_DISCUSSION` nếu cần và gửi notification cho phía đối diện. |
| `POST /api/v1/hr/internal-proposals/{id}/reject` | `HR` (cùng công ty) | Từ chối đề xuất kèm lý do bắt buộc (`hrNote`); gửi notification cho Mentor. |
| `POST /api/v1/jobs` (Mở rộng) | `HR` | Bổ sung các trường tùy chọn vào `CreateJobRequest`: `visibility` (`PUBLIC` \| `PRIVATE`, mặc định `PUBLIC`), `assignedMentorId`, `iocBatchId`, `iocBatchName`, `proposalId`, `enrolledCandidateIds[]`, `skills[]`, `activateImmediately` (chỉ áp dụng cho `PRIVATE`). Khi `visibility = PRIVATE`: bắt buộc `type = INTERNSHIP`, `assignedMentorId != null`, `iocBatchId != null`. |
| `PUT /api/v1/jobs/{id}/enrolled-candidates` | `HR` (chủ công ty) | Thêm/gỡ ứng viên nội bộ cho JD `PRIVATE` sau khi đã tạo -> đồng bộ lại `recruitment-service` và `profile-service` (idempotent). |
| `GET /api/v1/hr/mentors` | `HR`, `STAFF`, `ADMIN` | Proxy/tra cứu danh sách Mentor đang `ACTIVE` từ `auth-service` (`id`, `fullName`, `email`, tìm theo `keyword`) để HR chọn trên dropdown Assign Mentor. |
| `GET /api/v1/jobs/internal/candidates/{userId}/jds` | `INTERNAL_SERVICE` | Trả danh sách JD (`PRIVATE` mà user nằm trong `job_enrolled_candidates` + các JD được truyền kèm từ `placements`), kèm `jobSkills[]`, `iocBatchId`, `assignedMentorId`. |
| `GET /api/v1/jobs/internal/{jobId}/skills-detail` | `INTERNAL_SERVICE` | Trả chi tiết JD (`title`, `companyName`, `visibility`, `iocBatchId`, `assignedMentorId`) và toàn bộ danh sách `job_skills` để `assessment-service` dựng Bước 3. |

**Ví dụ Payload `POST /api/v1/jobs` (Tạo & Kích hoạt Private JD từ Đề xuất):**

```json
{
  "title": "Thực tập sinh Java Backend — Nhóm Banking Gateway",
  "position": "Java Backend Intern",
  "level": "INTERN",
  "type": "INTERNSHIP",
  "visibility": "PRIVATE",
  "quantity": 4,
  "city": "Hà Nội",
  "workMode": "HYBRID",
  "deadline": "2026-12-31",
  "preferredBatch": "IOC-2026-B1",
  "iocBatchId": "IOC-2026-B1",
  "iocBatchName": "Đợt thực tập IOC Mùa Thu 2026",
  "durationWeeks": 12,
  "assignedMentorId": "6d92183c-1eff-4ce5-9896-de3d1b9b364c",
  "proposalId": "a1b2c3d4-0000-4000-8000-000000000001",
  "enrolledCandidateIds": [
    "ed854c07-f3eb-48f1-a186-4e7135f54645",
    "4a09b051-d7ab-40a5-8322-963ec9ebdbd7"
  ],
  "skills": [
    { "skillId": "JAVA_CORE", "required": true, "minScore": 75 },
    { "skillId": "SPRING_BOOT", "required": true, "minScore": 70 },
    { "skillId": "SQL", "required": true, "minScore": 70 },
    { "skillId": "GIT", "required": false, "minScore": 60 }
  ],
  "activateImmediately": true
}
```

### 7.2. Nhóm API Đồng bộ Ghi danh Nội bộ (`recruitment-service` & `profile-service`)

| Service & Endpoint | Quyền | Chức năng |
| :--- | :--- | :--- |
| `recruitment-service`: `POST /api/v1/recruitments/internal/ioc-enroll` | `INTERNAL_SERVICE` | Nhận `{ jobId, companyId, batchId, mentorId, mentorEmail, candidateIds[], actorId }`. Với từng ứng viên: upsert `recruitments(status=HIRED, source=INTERNAL_IOC, ioc_batch_id=batchId)`, upsert `internship_placements(status=PLACED, source=PRIVATE_JD_ENROLL)`, gọi `pmBatchClient.addBatchMember(batchId, lmsUserId)` (lỗi PM không rollback toàn bộ nhưng trả `warnings[]` để đồng bộ lại). |
| `recruitment-service`: `GET /api/v1/recruitments/internal/candidates/{userId}/placements` | `INTERNAL_SERVICE` | Trả danh sách `internship_placements` trạng thái `PLACED` của 1 ứng viên (`jobId`, `batchId`, `mentorId`, `mentorEmail`, `placedAt`). |
| `profile-service`: `POST /api/v1/profiles/internal/internships/enroll` | `INTERNAL_SERVICE` | Nhận `{ jobId, jobTitle, companyName, batchId, batchName, groupName, topicName, mentorId, mentorEmail, startDate, endDate, candidateIds[], actorId }`. Upsert bảng `internships` (bổ sung `job_id`, `mentor_id`), upsert `mentor_candidate_assignments`, và đảm bảo có `portfolio_projects(source='IOC')`. |
| `profile-service`: `GET /api/v1/profiles/internal/mentor/assigned-candidates` | `INTERNAL_SERVICE` | Hợp nhất danh sách ứng viên được assign cho Mentor (từ `mentor_candidate_assignments` + `internships WHERE mentor_id = ? OR LOWER(mentor_email) = ?`), trả kèm `fullName`, `email`, `classCode`, danh sách `batchIds`, `internshipCount`, `acceptedTaskCount`. |

### 7.3. Nhóm API Form Đánh giá 3 bước cho Mentor (`assessment-service`)

| Method & Endpoint | Quyền | Chức năng & Dữ liệu trả về |
| :--- | :--- | :--- |
| `GET /api/v1/mentor/assigned-candidates` | `MENTOR` | **Bước 1:** Trả danh sách ứng viên được assign cho Mentor hiện tại (`userId`, `fullName`, `email`, `classCode`, `jdCount`, `iocBatchCount`, `pendingEvalCount`, `submittedEvalCount`). Có filter `?keyword=&batchId=`. |
| `GET /api/v1/mentor/assigned-candidates/{userId}/jds` | `MENTOR` | **Bước 2:** Kiểm tra `userId` thuộc quyền assign của Mentor (nếu không -> `403 Forbidden`). Trả danh sách các JD ứng viên tham gia: `{ jobId, jobTitle, companyName, visibility, assignedMentorId, isAssignedToMe, iocBatchId, iocBatchName, topicName, groupName, acceptedTasksCount, totalTasksCount, jdSkillCount, latestEvaluationId, latestEvaluationStatus, submittedCount }`. |
| `GET /api/v1/mentor/jds/{jobId}/evaluation-context?userId={userId}&batchId={batchId}` | `MENTOR` | **Bước 3:** Kiểm tra Mentor có quyền chấm `(userId, jobId)`. Trả toàn bộ ngữ cảnh chấm: (1) thông tin JD, (2) tóm tắt đợt thực tập IOC & danh sách task đã nghiệm thu (`internship_tasks`), (3) danh sách `jdSkills[]` (đã resolve `catalogSkillId`, `skillCode`, `skillName`, `required`, `minScore`, `candidateCurrentVerifiedScore`, `candidateCurrentLevel`), (4) bản `DRAFT` hiện tại nếu có để hydrate lại form, (5) danh sách phiếu đã `SUBMITTED` trước đó cho cặp `(userId, jobId)`. |
| `POST /api/v1/evaluations` (Mở rộng) | `MENTOR` | Hỗ trợ `evaluationMode: "JD_SKILL" | "TEMPLATE"`. Khi `JD_SKILL`: yêu cầu `userId`, `jobId`, `batchId` (từ IOC), `periodLabel`, `overallComment`, `jdSkillScores: [{ jobSkillRef, skillId, score, comment }]`. Xác thực Mentor được assign cho ứng viên và JD thuộc ứng viên đó. |
| `PUT /api/v1/evaluations/{id}` (Mở rộng) | `MENTOR` | Lưu nháp tự động/thủ công cho cả phiếu `TEMPLATE` lẫn `JD_SKILL` (chặn `409 Conflict` nếu đã `SUBMITTED`, trả `404` nếu không phải chủ phiếu). |
| `POST /api/v1/evaluations/{id}/submit` (Mở rộng) | `MENTOR` | Khi `evaluationMode = JD_SKILL`: kiểm tra toàn bộ kỹ năng hiện hành của JD đều có điểm `0..100` (thiếu -> `400 Bad Request` kèm danh sách tên kỹ năng còn thiếu); cập nhật `SUBMITTED`; với mỗi dòng `evaluation_jd_skill_scores` có `skill_id != null` -> upsert `skill_evidences(source='MENTOR', verified=true, score=score, title="Đánh giá Mentor - {jobTitle}")`; gọi `skillRecomputeService.recomputeSkills(userId)`; gọi `JobMatchStaleClient` mark stale; gửi notification cho ứng viên. |

### 7.4. Bổ sung Route trên `api-gateway` (`backend/api-gateway/src/main/resources/application.yaml`)

> **Lưu ý tránh xung đột route:** Hiện route `assessment` bắt `/api/v1/mentor/**` (độ ưu tiên mặc định). Do đó các route `/api/v1/mentor/internal-proposals/**` thuộc `job-service` **BẮT BUỘC** phải đặt `order: -1` (giống `recruitment-board` và `assessment-profile-subresources`) để không bị đẩy nhầm sang `assessment-service`!

```yaml
- id: job-internal-proposals
  uri: ${GATEWAY_JOB_URL:http://localhost:8085}
  order: -1
  predicates:
    - Path=/api/v1/mentor/internal-proposals,/api/v1/mentor/internal-proposals/**,/api/v1/hr/internal-proposals,/api/v1/hr/internal-proposals/**,/api/v1/internal-proposals/**,/api/v1/hr/mentors,/api/v1/hr/mentors/**
  filters: *cors-response-filters
```

Còn các route `/api/v1/mentor/assigned-candidates/**`, `/api/v1/mentor/jds/**` tự động khớp với route `assessment` (`/api/v1/mentor/**`) hiện có mà không cần sửa thêm.

---

## 8. Thiết kế Giao diện Frontend (UX Wireflow & State Management)

### 8.1. Phía Mentor — Trang Đánh giá Kỹ năng 3 Bước (`MentorEvaluationFormPage.tsx`)

Cấu trúc lại giao diện `frontend/src/features/profile/MentorEvaluationFormPage.tsx` thành **Stepper 3 bước trực quan** (Light Theme đồng bộ toàn hệ thống, hỗ trợ Deep-link từ trang Thực tập sinh IOC `/mentor/students` để tự động chọn sẵn Bước 1 & Bước 2 nếu có query params `userId`, `jobId`, `batchId`):

1. **Thanh tiến trình 3 bước (Sticky Step Indicator)**:
   - **Bước 1: Chọn Ứng viên** *(Bắt buộc)* -> **Bước 2: Chọn JD tham gia (IOC)** *(Mở khóa sau Bước 1)* -> **Bước 3: Chấm kỹ năng theo JD** *(Mở khóa sau Bước 2)*.
2. **Khối Bước 1 — Chọn Ứng viên được phân công**:
   - Searchable Select / Card Picker hiển thị danh sách từ `GET /api/v1/mentor/assigned-candidates`.
   - Mỗi ứng viên hiển thị: Avatar chữ cái, Họ tên, Email, Lớp, số lượng JD đang tham gia (`2 JD`), số phiếu chờ chấm.
   - Trạng thái rỗng: Nếu chưa chọn ứng viên, Bước 2 và Bước 3 hiển thị khung khóa mờ với thông điệp rõ ràng *"Hãy chọn Ứng viên ở Bước 1 để xem các JD và đợt thực tập IOC liên quan"*.
3. **Khối Bước 2 — Chọn JD ứng viên đang tham gia (Tham chiếu IOC)**:
   - Tự động gọi `GET /api/v1/mentor/assigned-candidates/{userId}/jds` ngay khi chọn ứng viên ở Bước 1.
   - Hiển thị danh sách thẻ JD (Radio Cards):
     - Tên JD + tên Công ty.
     - Badge phân loại: `JD Nội bộ (Private)` (màu tím/xanh dương) hoặc `JD Công khai`.
     - Badge **Đợt thực tập IOC**: `IOC-2026-B1 • Đợt thực tập IOC Mùa Thu 2026`.
     - Tóm tắt nhanh: `3/3 task IOC đã nghiệm thu` • `5 kỹ năng yêu cầu`.
     - Badge trạng thái đánh giá: `Chưa chấm` / `Đang có bản nháp` / `Đã gửi (1 phiếu)`.
   - Nếu ứng viên đã được assign nhưng **chưa gắn với JD nào**: hiển thị Empty State + nút CTA **"Đề xuất tạo JD nội bộ với HR"** điều hướng sang `/mentor/internal-proposals?candidateId={userId}`.
4. **Khối Bước 3 — Chấm điểm kỹ năng của JD + Panel Tham chiếu Thực tập IOC**:
   - Tự động gọi `GET /api/v1/mentor/jds/{jobId}/evaluation-context?userId={userId}&batchId={batchId}`.
   - **Card Tham chiếu IOC (Bên trên hoặc Cột phải trên Desktop)**:
     - Tên đợt thực tập IOC, nhóm, đề tài, thời gian, điểm tổng kết IOC hiện tại.
     - Danh sách **Task thực tập đã nghiệm thu** (`title`, `acceptedScore`, `acceptedAt`) để Mentor đối chiếu thực tế trước khi chấm từng kỹ năng.
   - **Kỳ / Giai đoạn đánh giá**: Chọn nhanh `Đánh giá giữa kỳ` / `Đánh giá cuối kỳ` / `Đánh giá định kỳ` / `Đánh giá bổ sung`.
   - **Danh sách Kỹ năng yêu cầu của JD (`jdSkills[]`)**:
     - Mỗi kỹ năng là 1 card rõ ràng:
       - Tên kỹ năng + Badge `Bắt buộc` (đỏ nhạt) / `Ưu tiên` (xám).
       - Mốc yêu cầu của JD: `Mục tiêu JD: >= 75/100`.
       - Điểm năng lực hiện tại của ứng viên: `Hiện tại: 68/100 (Khá)` (giúp Mentor thấy khoảng cách so với yêu cầu JD!).
       - Bộ chấm điểm: **Thanh trượt 0–100 + ô nhập số + chọn nhanh 5 mức (1–5 sao quy đổi)** đồng bộ như chuẩn hiện tại.
       - Ô nhận xét riêng cho kỹ năng đó.
   - **Nhận xét tổng quan** + **Thanh hành động cố định dưới đáy**:
     - Hiển thị trạng thái auto-save: `"Đã lưu nháp lúc 14:32"` (tự lưu mỗi 30 giây và khi blur).
     - Cảnh báo `beforeunload` + `useBlocker` khi rời trang hoặc đổi Ứng viên/JD lúc còn thay đổi chưa lưu.
     - Nút **Lưu nháp** & Nút **Gửi phiếu đánh giá** (mở Modal xác nhận *"Sau khi gửi sẽ không thể chỉnh sửa và điểm kỹ năng sẽ được cập nhật trực tiếp vào hồ sơ năng lực của ứng viên"*).
   - **Lưu ý cho ngữ cảnh Phỏng vấn (`INTERVIEW`)**: Giữ tab/mode chuyển đổi `Đánh giá thực tập theo JD (IOC)` (mặc định) và `Đánh giá vòng phỏng vấn (Theo mẫu)` để không ảnh hưởng luồng chấm phỏng vấn DG-04.

### 8.2. Phía Mentor — Trang Đề xuất Thực tập Nội bộ tới HR (`/mentor/internal-proposals`)

- Thêm mục điều hướng trong Header Mentor (`Thực tập sinh IOC` -> dropdown gồm `Danh sách thực tập sinh`, `Đề xuất JD nội bộ với HR`).
- Gồm 2 khu vực:
  1. **Danh sách đề xuất đã gửi** (lọc theo trạng thái `Chờ HR duyệt`, `Đang trao đổi`, `Đã tạo JD Private`, `Bị từ chối`), bấm vào mở Drawer/Modal xem chi tiết + khung chat trao đổi với HR + link nhảy thẳng vào JD nội bộ đã được tạo.
  2. **Modal/Trang Tạo Đề xuất mới**:
     - Chọn Doanh nghiệp đối tác (`GET /api/v1/companies` danh sách công ty ACTIVE).
     - Chọn Đợt thực tập IOC (`IOC-2026-B1`, `IOC-2026-B2`... lấy từ danh sách batches hoặc nhập mã đợt mới).
     - Nhập Tiêu đề vị trí, Nhóm/Đề tài thực tập, Thời lượng (tuần), Ngày bắt đầu – kết thúc.
     - **Multi-select Danh sách Ứng viên tham gia**: mặc định gợi ý các ứng viên trong đợt IOC của Mentor + ô tìm kiếm ứng viên hệ thống.
     - Ô nội dung trao đổi gửi HR.

### 8.3. Phía HR — Tiếp nhận Đề xuất & Mở rộng Form Tạo JD Nội bộ (`HrJobFormPage.tsx`)

1. **Trang mới `/hr/internal-proposals` (hoặc Tab "Đề xuất từ Mentor" trên trang Quản lý JD / Thực tập IOC của HR)**:
   - Hiển thị danh sách các đề xuất Mentor gửi tới công ty mình.
   - Xem chi tiết danh sách ứng viên Mentor đề xuất (có link xem nhanh hồ sơ năng lực từng ứng viên), khung trao đổi tin nhắn 2 chiều với Mentor.
   - 2 nút hành động chính: **Từ chối (nhập lý do)** hoặc **Chấp nhận & Tạo JD Nội bộ (Private)** -> chuyển sang `/hr/jobs/new?proposalId={id}` với toàn bộ dữ liệu đã pre-fill!
2. **Mở rộng `frontend/src/pages/hr/HrJobFormPage.tsx`**:
   - **Khối chọn Phạm vi hiển thị JD (Visibility Switcher)** ở đầu Bước 1:
     - `Công khai (Public)`: Hiển thị cho toàn bộ ứng viên trên sàn việc làm, cần Staff kiểm duyệt.
     - `Nội bộ (Private — Thực tập IOC)`: Ẩn khỏi sàn công khai, chỉ hiển thị cho HR công ty, Mentor phụ trách và các ứng viên được ghi danh.
   - **Khi chọn `Nội bộ (Private)`** (tự động khóa `type = INTERNSHIP`, gợi ý `level = INTERN`):
     - **Mục Assign Mentor phụ trách (Bắt buộc)**: Searchable dropdown gọi `GET /api/v1/hr/mentors`.
     - **Mục Đợt thực tập IOC (Bắt buộc)**: Dropdown chọn đợt IOC hiện có (`GET /api/v1/staff/internship-batches` mở thêm quyền đọc cho HR/Mentor hoặc `GET /api/v1/internship-batches`) + hiển thị tên đợt.
     - **Mục Danh sách Ứng viên tham gia (Bắt buộc >= 1 ứng viên khi kích hoạt)**: Multi-select với chip hiển thị tên/email (tự điền sẵn nếu đi từ đề xuất của Mentor; HR có thể tìm thêm hoặc gỡ bớt ứng viên).
   - **Bước 2 (`JobSkillPicker`)**:
     - Nhắc rõ: *"Các kỹ năng bạn chọn ở đây sẽ hiển thị trực tiếp trên phiếu đánh giá kỹ năng của Mentor cho các ứng viên trong đợt thực tập IOC này."* (bắt buộc tối thiểu 1 kỹ năng).
   - **Danh sách JD của HR (`HrJobsPage.tsx`)**:
     - Thêm bộ lọc `Tất cả / Công khai / Nội bộ (Private)` và badge `Nội bộ • Mentor: Phạm Minh Đức • IOC-2026-B1` kèm số ứng viên đã ghi danh (`4 ứng viên`).

### 8.4. Phía Ứng viên — Đồng bộ hiển thị Hồ sơ năng lực & Thực tập IOC

- **Khối "Thực tập IOC" trong Hồ sơ**: Hiển thị thêm tên JD nội bộ/công khai tương ứng và tên Mentor phụ trách.
- **Khối "Đánh giá từ Mentor" (`MentorEvaluations.tsx`)**:
  - Hỗ trợ render cả phiếu `TEMPLATE` cũ và phiếu `JD_SKILL` mới.
  - Với phiếu `JD_SKILL`: hiển thị rõ **Tên JD**, **Công ty**, **Đợt thực tập IOC**, và bảng so sánh từng kỹ năng (`Điểm Mentor chấm` vs `Mức yêu cầu tối thiểu của JD`, ví dụ: `Java Core: 85/100 — Đạt mục tiêu JD >= 75`).
- **Cache Invalidation (React Query)**:
  - Sau khi HR kích hoạt Private JD: invalidate `["hr-jobs"]`, `["hr-internal-proposals"]`, `["mentor-assigned-candidates"]`.
  - Sau khi Mentor submit phiếu đánh giá: invalidate `["mentor-assigned-candidates"]`, `["mentor-candidate-jds"]`, `["mentor-jd-eval-context"]`, `["mentor-students"]`, `candidateKeys.skills(...)`, `candidateKeys.evaluations(...)`.

---

## 9. Bảo mật, Phân quyền (RBAC), Chống rò rỉ dữ liệu & Xử lý lỗi

### 9.1. Ma trận kiểm soát truy cập JD Nội bộ (`PRIVATE`)

| Điểm truy cập / API | `PUBLIC` JD | `PRIVATE` JD |
| :--- | :--- | :--- |
| `GET /api/v1/jobs` (`JobSearchService`) | Trả nếu `APPROVED` & còn hạn | **LUÔN LOẠI TRỪ (`AND j.visibility = 'PUBLIC'`)** |
| AI Job Recommendations (`ai-service`) | Gợi ý bình thường | **LUÔN LOẠI TRỪ** (khi `ai-service` đọc danh sách job mở từ `job-service`) |
| `POST /api/v1/candidate/saved-jobs` | Ứng viên lưu tự do | **Chặn `404`** nếu ứng viên không nằm trong `job_enrolled_candidates` |
| `POST /api/v1/jobs/{id}/apply` (`recruitment-service`) | Ứng viên ứng tuyển tự do | **Chặn `403/404`** đối với ứng viên ngoài danh sách (chỉ ghi danh qua HR) |
| `GET /api/v1/jobs/{id}` (`JobService.getJob`) | Guest/Candidate xem khi `APPROVED` | Chỉ cho phép: **HR cùng `companyId`**, **STAFF/ADMIN**, **Mentor có `id == assigned_mentor_id`**, hoặc **Candidate có trong `job_enrolled_candidates (ACTIVE)`**. Tất cả người khác trả **`404 Not Found`** (không trả `403` để tránh lộ sự tồn tại của JD nội bộ). |
| `GET /api/v1/mentor/assigned-candidates/{userId}/jds` | Chỉ trả nếu ứng viên thuộc quyền assign | Bắt buộc xác thực `userId` nằm trong tập `assign` của Mentor gọi API (IDOR protection). |

### 9.2. Chuẩn hóa ánh xạ kỹ năng (`job_skills` -> `assessment-service.skills`)

Do `job_skills.skill_id` đang lưu `VARCHAR(64)` (có thể là UUID hoặc mã code như `JAVA_CORE`), `assessment-service` triển khai bộ **Canonical Skill Resolver** theo thứ tự ưu tiên:
1. Nếu `jobSkill.skillId` parse được thành `UUID` và tồn tại trong `skills.id` -> dùng trực tiếp.
2. Tra theo `UPPER(TRIM(jobSkill.skillCode))` khớp `UPPER(skills.code)`.
3. Tra theo `UPPER(TRIM(jobSkill.skillId))` khớp `UPPER(skills.code)`.
4. Fallback tra theo `LOWER(TRIM(jobSkill.skillName))` khớp `LOWER(skills.name)` (kèm alias chuẩn ví dụ `Java` <-> `JAVA_CORE` nếu cần).
5. Nếu kỹ năng trong JD là kỹ năng tùy chỉnh chưa có trong `skills` catalog: vẫn cho phép hiển thị & chấm điểm trong `evaluation_jd_skill_scores` (`skill_id = NULL`), nhưng gắn cảnh báo nhẹ trên UI (`Kỹ năng ngoài danh mục chuẩn — sẽ lưu nhận xét nhưng không cộng điểm năng lực chuẩn`) để không bao giờ gây `NullPointerException` hoặc `500`.

### 9.3. Xử lý lỗi đồng bộ đa dịch vụ (Partial Failure & Resync)

Khi HR tạo Private JD cần gọi sang `recruitment-service` và `profile-service`:
- **Bước 1 (Local Transaction trong `job-service`)**: Lưu `jobs`, `job_skills`, `job_enrolled_candidates`, cập nhật `proposal.status = ACCEPTED` trong 1 transaction ACID.
- **Bước 2 (Orchestrated Sync với Retry nhẹ 2 lần, backoff ngắn)**:
  - Gọi `recruitment-service /internal/ioc-enroll` (idempotent theo `(job_id, user_id)`).
  - Gọi `profile-service /internal/internships/enroll` (idempotent theo `(user_id, batch_id)`).
- **Nếu 1 trong 2 service đích tạm thời lỗi mạng**:
  - Không làm mất JD Private HR vừa nhập; lưu trạng thái đồng bộ `sync_status = 'PARTIAL_FAILED'` + `sync_error` (hoặc trả `syncWarnings[]` rõ ràng về FE) và cung cấp nút **"Đồng bộ lại ứng viên IOC"** (`POST /api/v1/jobs/{id}/resync-ioc`) cho HR/Admin bấm chạy lại an toàn nhờ thiết kế idempotent!
  - Ghi log lỗi có `jobId`, `proposalId`, `traceId` để theo dõi trên Grafana/Loki.

---

## 10. Lộ trình triển khai theo Phase & Ma trận kiểm thử

### 10.1. Lộ trình triển khai đề xuất (6 Phase tuần tự, kiểm thử dứt điểm từng Phase)

| Phase | Phạm vi công việc chính | Files / Services trọng tâm | Tiêu chí xong (Definition of Done) |
| :--- | :--- | :--- | :--- |
| **Phase 1: Mock Data & Hợp đồng chung** | Tạo `mock/data/mentor_assignments.json` (`{ mentor, assign: [...] }`), cập nhật `jobs.json` (thêm Private JD), `pm.json`, `placements.json`, `internal_proposals.json` và các route trong `mock/server.js`. | `mock/data/*`, `mock/server.js` | Mock server chạy sạch, `GET /api/v1/jobs` ẩn Private JD, API mock cho 3 bước Mentor và Đề xuất HR hoạt động đúng dữ liệu UUID đồng nhất. |
| **Phase 2: DB & Core `job-service` (Private JD + Proposal)** | Tạo Flyway `V21`, Entity/Repo/Service/Controller cho `internal_internship_proposals`, mở rộng `Job` (`visibility`, `assignedMentorId`, `iocBatchId`, `proposalId`), `job_enrolled_candidates`, chặn tuyệt đối Private JD trên `JobSearchService` & `JobService.getJob`, bổ sung `GET /api/v1/hr/mentors` (`auth-service` + `job-service`), cập nhật `api-gateway`. | `backend/job-service`, `backend/auth-service`, `backend/api-gateway` | Unit & Integration tests `job-service`, `auth-service` PASS; JD Private không xuất hiện ở public search; HR ngoài công ty / ứng viên ngoài danh sách nhận `404`. |
| **Phase 3: Đồng bộ `recruitment-service` & `profile-service`** | Tạo Flyway `V20261216_02` (`recruitment-service`) và `V23` (`profile-service`); cài đặt `/internal/ioc-enroll`, `/internal/internships/enroll`, `/internal/mentor/assigned-candidates`; nối Orchestrator từ `job-service` (kèm `resync-ioc` idempotent) + Notification & Audit. | `backend/recruitment-service`, `backend/profile-service`, `backend/job-service` | Tạo Private JD với 3 ứng viên -> tự động có 3 `recruitments (HIRED)`, 3 `internship_placements (PLACED)`, 3 `internships` (gắn `job_id`, `mentor_id`), 3 `mentor_candidate_assignments`; gọi lại lần 2 không nhân đôi dữ liệu. |
| **Phase 4: `assessment-service` — Đánh giá 3 bước theo kỹ năng JD** | Tạo Flyway `V7`; thêm `JobInternalClient`; triển khai 3 endpoint `/mentor/assigned-candidates`, `/mentor/assigned-candidates/{userId}/jds`, `/mentor/jds/{jobId}/evaluation-context`; mở rộng `MentorEvaluationService` hỗ trợ `evaluation_mode = JD_SKILL` + Skill Resolver + `skill_evidences (MENTOR)` + `recomputeSkills`. | `backend/assessment-service` | Toàn bộ test DG-01/DG-04 cũ giữ nguyên PASS; test mới xác nhận: Mentor khác truy cập ứng viên không được assign -> `403`; thiếu điểm 1 kỹ năng JD -> `400`; submit thành công -> `skill_scores` của ứng viên tăng/cập nhật ngay và khóa sửa (`409`). |
| **Phase 5: Frontend (Mentor + HR + Candidate)** | Dựng trang `/mentor/internal-proposals`, `/hr/internal-proposals`; nâng cấp `HrJobFormPage.tsx` & `HrJobsPage.tsx` (Private JD, Assign Mentor, Đợt IOC, Multi-select Ứng viên); tái cấu trúc `MentorEvaluationFormPage.tsx` thành Stepper 3 bước bắt buộc + tham chiếu IOC; cập nhật `MentorEvaluations.tsx` cho ứng viên. | `frontend/src/api/endpoints/*`, `frontend/src/pages/hr/*`, `frontend/src/pages/mentor/*`, `frontend/src/features/profile/*`, `frontend/src/routes/AppRoutes.tsx` | `npx oxlint --quiet` và `npx tsc --noEmit -p tsconfig.app.json` đạt 0 lỗi; luồng UX mượt, cảnh báo rời trang hoạt động, auto-save không mất dữ liệu khi F5. |
| **Phase 6: Kiểm thử E2E, OpenAPI & Sẵn sàng Deploy** | Cập nhật OpenAPI docs, chạy toàn bộ Gradle tests cho mọi service đã sửa, chạy kiểm thử kịch bản E2E khép kín Mentor -> HR -> Private JD -> IOC -> Mentor chấm 3 bước -> Candidate xem kết quả; rà soát Flyway & `docker-compose`. | Toàn dự án | 100% CI checks (BE + FE) PASS, không phát sinh lỗi hồi quy trên luồng Public JD / Interview / IOC cũ. |

### 10.2. Ma trận kịch bản kiểm thử nghiệm thu (Acceptance Test Cases)

| ID | Kịch bản kiểm thử | Kết quả mong đợi |
| :--- | :--- | :--- |
| **TC-01** | Mentor mở Form đánh giá khi chưa chọn ứng viên | Bước 2 (Chọn JD) và Bước 3 (Kỹ năng JD) bị khóa; chỉ danh sách ứng viên trong tập `assign` của Mentor hiện tại được hiển thị ở Bước 1. |
| **TC-02** | Mentor chọn Ứng viên A (tham gia 2 JD: 1 Private IOC & 1 Public IOC) | Bước 2 hiển thị đúng 2 JD kèm thông tin đợt IOC và trạng thái phiếu; khi chọn JD 1 -> Bước 3 hiển thị đúng danh sách `job_skills` của JD 1 + danh sách task IOC tương ứng. |
| **TC-03** | Mentor nhập dở điểm cho JD 1 rồi đổi sang Ứng viên B hoặc nhấn F5 | Khi đổi ứng viên khi còn thay đổi chưa lưu -> hiện hộp thoại cảnh báo; khi đã auto-save và nhấn F5 -> bản `DRAFT` của `(mentor, user, jobId, batchId)` vẫn được phục hồi nguyên vẹn. |
| **TC-04** | Mentor gửi phiếu `JD_SKILL` khi thiếu 1 kỹ năng của JD | Backend trả `400 Bad Request` liệt kê đúng kỹ năng còn thiếu; giao diện highlight kỹ năng đó. |
| **TC-05** | Mentor chấm đủ tất cả kỹ năng của JD và bấm Gửi | Phiếu chuyển `SUBMITTED` (không sửa được nữa -> sửa trả `409`); bảng `skill_evidences` có bản ghi `source = MENTOR, verified = true` cho từng kỹ năng JD; điểm `skill_scores` của ứng viên cập nhật; ứng viên nhận thông báo và thấy phiếu (kèm tên JD & đợt IOC) trong Hồ sơ năng lực. |
| **TC-06** | Mentor gửi đề xuất thực tập nội bộ gồm 3 ứng viên tới Công ty X | HR Công ty X thấy đề xuất ở trạng thái `PENDING`, nhận thông báo; HR Công ty Y không thấy (`404`); Mentor và HR Công ty X trao đổi được trong thread tin nhắn của đề xuất. |
| **TC-07** | HR Công ty X chấp nhận đề xuất -> tạo Private JD (gán Mentor + Đợt IOC + 3 ứng viên + 4 kỹ năng) | Private JD được tạo (`visibility = PRIVATE`), ẩn hoàn toàn khỏi `GET /api/v1/jobs` và tìm kiếm ứng viên ngoài; 3 ứng viên tự động có bản ghi trong `internship_placements` & `internships` (gắn `job_id`, `mentor_id`); Mentor đăng nhập vào Form đánh giá thấy ngay cả 3 ứng viên & Private JD đó với đúng 4 kỹ năng vừa chọn. |
| **TC-08** | Ứng viên D (không nằm trong danh sách ghi danh) thử gọi trực tiếp `GET /api/v1/jobs/{privateJobId}` hoặc `POST /api/v1/jobs/{privateJobId}/apply` | Hệ thống trả `404 Not Found` (không lộ tồn tại của Private JD). |
| **TC-09** | Mentor 2 thử gọi `GET /api/v1/mentor/assigned-candidates/{candidateOfMentor1}/jds` | Hệ thống trả `403 Forbidden` (chặn truy cập chéo ứng viên không được phân công). |
| **TC-10** | HR bấm "Đồng bộ lại IOC" hoặc gọi `ioc-enroll` 2 lần cho cùng Private JD | Dữ liệu `recruitments`, `internship_placements`, `internships`, `portfolio_projects` không bị nhân đôi (đảm bảo idempotent). |

tức là HR sẽ có 1 chức năng khiếu nại về thực tập sinh trong JD nội bộ. mentor nắm quyền quản lý chúng nó, đơn khiếu lại sẽ được hr gửi tới mentor và mentor sẽ là người quyểt định loại bỏ và bổ sung thêm ứng viên thay thế.
