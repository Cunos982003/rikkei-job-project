# Tóm Tắt Khung Chức Năng & Hạng Mục Cần Phát Triển: Đánh Giá Mentor Theo JD/IOC & JD Nội Bộ (Private JD)

> **Tài liệu chi tiết:** Xem kế hoạch kiến trúc, schema DB, API contract và luồng dữ liệu đầy đủ tại [mentor-jd-evaluation-and-private-ioc-jd-plan.md](./mentor-jd-evaluation-and-private-ioc-jd-plan.md).

---

## 1. Khung chức năng tổng thể (2 trụ cột khép kín)

1. **Phối hợp Mentor ↔ HR tạo JD Nội bộ (`PRIVATE`) gắn Đợt thực tập IOC**:
   - `Mentor tạo đề xuất + gửi danh sách ứng viên` → `HR trao đổi & chấp nhận` → `HR tạo Private JD (gán Mentor + Đợt IOC + Ứng viên + Kỹ năng JD)` → `Hệ thống tự động ghi danh vào Recruitment & Hồ sơ IOC`.
2. **Form đánh giá kỹ năng Mentor theo quy trình 3 bước bắt buộc (Tham chiếu IOC)**:
   - `Bước 1: Chọn Ứng viên được assign` → `Bước 2: Chọn JD ứng viên đang tham gia (kèm Đợt IOC)` → `Bước 3: Chấm điểm trực tiếp các kỹ năng của JD + đối chiếu task IOC` → `Cập nhật bằng chứng năng lực xác thực (MENTOR) & thông báo ứng viên`.

---

## 2. Danh mục chức năng cần xây dựng & phát triển

### 2.1. Phía Mentor

| Chức năng | Loại | Mô tả phạm vi |
| :--- | :--- | :--- |
| **Đề xuất thực tập nội bộ tới HR (`/mentor/internal-proposals`)** | Làm mới | Tạo đề xuất gửi doanh nghiệp/HR gồm: đợt thực tập IOC, đề tài/vị trí/thời lượng, danh sách ứng viên tham gia và ghi chú trao đổi. Theo dõi trạng thái (`PENDING`, `IN_DISCUSSION`, `ACCEPTED`, `REJECTED`) và trao đổi tin nhắn 2 chiều với HR ngay trên phiếu đề xuất. |
| **Form đánh giá kỹ năng 3 bước bắt buộc (`/mentor/evaluations/create`)** | Nâng cấp lớn | **Bước 1 (Bắt buộc):** Chọn ứng viên trong đúng tập được assign cho Mentor (khóa Bước 2 & 3 khi chưa chọn).<br>**Bước 2 (Bắt buộc):** Tải và chọn JD (Private nội bộ & Public IOC) mà ứng viên đang tham gia, hiển thị kèm đợt IOC, số task đã nghiệm thu, trạng thái chấm.<br>**Bước 3:** Hiển thị đúng danh sách `job_skills` của JD (cờ bắt buộc, `minScore`), điểm hiện tại của ứng viên và danh sách task IOC tham chiếu; hỗ trợ chấm thang 0–100 (quy đổi 5 mức), auto-save nháp (`DRAFT`), cảnh báo khi rời trang/đổi đối tượng, và nộp phiếu khóa sửa (`SUBMITTED`). |

### 2.2. Phía HR

| Chức năng | Loại | Mô tả phạm vi |
| :--- | :--- | :--- |
| **Tiếp nhận đề xuất thực tập nội bộ từ Mentor (`/hr/internal-proposals`)** | Làm mới | Xem danh sách đề xuất gửi tới công ty mình, xem nhanh hồ sơ danh sách ứng viên đính kèm, trao đổi 2 chiều với Mentor; thao tác **Từ chối** (kèm lý do) hoặc **Chấp nhận & Tạo JD Nội bộ** (tự động điền sẵn dữ liệu sang form tạo JD). |
| **Mở rộng Form tạo & quản lý JD (`HrJobFormPage` & `HrJobsPage`)** | Nâng cấp | Bổ sung chế độ hiển thị **`Công khai (PUBLIC)`** vs **`Nội bộ (PRIVATE — IOC)`**. Khi chọn `PRIVATE`: bắt buộc **Assign Mentor phụ trách**, chọn **Đợt thực tập IOC**, chọn **Danh sách ứng viên tham gia** (có thể thêm/bớt), và chọn **Kỹ năng yêu cầu (`job_skills`)**. Hỗ trợ cập nhật thêm/gỡ ứng viên sau khi tạo và nút **"Đồng bộ lại IOC"** khi cần resync. |

### 2.3. Phía Ứng viên

| Chức năng | Loại | Mô tả phạm vi |
| :--- | :--- | :--- |
| **Hiển thị Thực tập IOC gắn với JD** | Nâng cấp | Khối **Thực tập IOC** trên hồ sơ hiển thị thêm tên JD nội bộ/công khai tương ứng và Mentor phụ trách. |
| **Hiển thị Phiếu đánh giá theo kỹ năng JD (`MentorEvaluations`)** | Nâng cấp | Hỗ trợ hiển thị song song phiếu `TEMPLATE` cũ và phiếu `JD_SKILL` mới (kèm tên JD, công ty, đợt IOC, bảng so sánh điểm Mentor chấm với mức `minScore` của JD). Nhận thông báo real-time khi được ghi danh đợt nội bộ hoặc khi Mentor gửi kết quả đánh giá. |

---

## 3. Hạng mục Backend, Bảo mật & Đồng bộ dữ liệu

| Service / Thành phần | Migration | Hạng mục cần triển khai |
| :--- | :--- | :--- |
| **`job-service` (8085)** | `V21` | - Bảng `internal_internship_proposals`, `internal_internship_proposal_candidates`, `internal_internship_proposal_messages`.<br>- Mở rộng `jobs` (`visibility`, `assigned_mentor_id/email/name`, `ioc_batch_id/name`, `proposal_id`) và bảng `job_enrolled_candidates`.<br>- Chặn tuyệt đối JD `PRIVATE` khỏi tìm kiếm công khai (`JobSearchService`), AI gợi ý việc, lưu việc; trả `404` với người ngoài.<br>- Điều phối đồng bộ tự động sang `recruitment-service` và `profile-service` + API `resync-ioc` idempotent. |
| **`recruitment-service` (8086)** | `V20261216_02` | - Bổ sung cột `source`, `ioc_batch_id` trên `recruitments` và `source`, `mentor_id`, `mentor_email` trên `internship_placements`.<br>- API nội bộ `POST /internal/ioc-enroll` bulk-upsert `recruitments (HIRED, INTERNAL_IOC)` + `internship_placements (PLACED)` + sync PM batch.<br>- API nội bộ tra cứu `placements` theo ứng viên. |
| **`profile-service` (8082)** | `V23` | - Mở rộng `internships` thêm `job_id`, `job_title`, `company_name`, `mentor_id`, `source`.<br>- Tạo bảng `mentor_candidate_assignments` hợp nhất phân công từ cả PM/IOC và Private JD.<br>- API nội bộ `POST /internal/internships/enroll` (upsert `internships`, `mentor_candidate_assignments`, `portfolio_projects`) và `GET /internal/mentor/assigned-candidates`. |
| **`assessment-service` (8084)** | `V7` | - Hỗ trợ **Dual-mode Evaluation (`TEMPLATE` \| `JD_SKILL`)** (bảo toàn 100% phiếu cũ DG-01/DG-04) + bảng `evaluation_jd_skill_scores` lưu snapshot kỹ năng JD.<br>- 3 API tuần tự cho form Mentor (`/mentor/assigned-candidates`, `/mentor/assigned-candidates/{userId}/jds`, `/mentor/jds/{jobId}/evaluation-context`), có kiểm tra chống IDOR.<br>- **Canonical Skill Resolver** ánh xạ `job_skills` sang `skills` chuẩn để ghi `skill_evidences (MENTOR, verified = true)` và chạy `recomputeSkills` (HS-01) + đánh dấu `match_scores` stale. |
| **`auth-service` & `api-gateway`** | — | - Endpoint trả danh sách Mentor `ACTIVE` (`id`, `fullName`, `email`) cho HR chọn khi tạo Private JD.<br>- Bổ sung route `/api/v1/mentor/internal-proposals/**`, `/api/v1/hr/internal-proposals/**`, `/api/v1/hr/mentors/**` trỏ về `job-service` với `order: -1` để không xung đột `/api/v1/mentor/**` của `assessment-service`. |

---

## 4. Hạng mục chuẩn hóa Mock Data (`mock/`)

- Tạo mới `mock/data/mentor_assignments.json` theo cấu trúc chuẩn `{ mentor, mentorEmail, mentorName, assign: [...] }` dùng UUID đồng nhất với `users.json` (hỗ trợ chuẩn hóa alias `1, 2, 3, 4` và `std-001..006`).
- Cập nhật `mock/data/jobs.json` (bổ sung `visibility` và ít nhất 2 Private JD mẫu), `mock/data/pm.json` (gắn `jobId`, thêm ứng viên `std-004..006`), `mock/data/placements.json` (đồng bộ UUID thật), tạo `mock/data/internal_proposals.json`.
- Bổ sung các route tương ứng trong `mock/server.js` và lọc bỏ Private JD khỏi `GET /api/v1/jobs`.

---

## 5. Thứ tự triển khai đề xuất

1. **Phase 1:** Chuẩn hóa Mock Data (`mock/data/*`, `mock/server.js`).
2. **Phase 2:** DB & Core `job-service` (Private JD + Proposal + Bảo mật ẩn Private JD) + `auth-service` + `api-gateway`.
3. **Phase 3:** Đồng bộ ghi danh IOC sang `recruitment-service` và `profile-service` + Notification & Audit.
4. **Phase 4:** `assessment-service` (Dual-mode `JD_SKILL` + 3 API đánh giá Mentor + Skill Resolver + HS-01 recompute).
5. **Phase 5:** Frontend (Mentor Proposals, HR Proposals, nâng cấp `HrJobFormPage`, Stepper 3 bước `MentorEvaluationFormPage`, hiển thị phía Ứng viên).
6. **Phase 6:** Kiểm thử E2E khép kín (TC-01 → TC-10), cập nhật OpenAPI và chạy toàn bộ kiểm tra CI (Backend Gradle + Frontend oxlint/tsc).
