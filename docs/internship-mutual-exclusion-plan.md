# Kế Hoạch Triển Khai: Khóa Chéo Vị Trí Thực Tập (2 Hướng Thực Tập Song Song)

> **Mục tiêu:** Hệ thống vận hành song song 2 hướng thực tập (**Tự ứng tuyển JD `INTERNSHIP` công khai** và **Thực tập theo đợt do Mentor/HR sắp xếp qua Private JD**), đảm bảo **mỗi ứng viên tại một thời điểm chỉ giữ tối đa 1 vị trí thực tập đang hoạt động** (`PLACED` hoặc `HIRED` trên JD `INTERNSHIP`).

---

## 1. Quy tắc nghiệp vụ đã chốt

1. **Phạm vi chặn ứng tuyển:** Chỉ chặn ứng tuyển thêm các tin có `type = INTERNSHIP` (ứng viên vẫn có thể ứng tuyển các tin `FULLTIME` / `PARTTIME` bình thường).
2. **Thời điểm bắt đầu khóa:**
   - Khi Mentor mới gửi đề xuất thực tập nội bộ (`PENDING` / `IN_DISCUSSION`), ứng viên **chưa bị khóa**.
   - Ứng viên chỉ bị khóa khi đã chính thức có vị trí thực tập:
     - Có `internship_placements` ở trạng thái `PLACED`, **hoặc**
     - Có đơn `recruitments` thuộc JD `type = INTERNSHIP` ở trạng thái `HIRED`.
3. **Thời điểm mở khóa:**
   - Khi vị trí thực tập bị hủy (`CANCELLED`), **hoặc**
   - Khi vị trí thực tập được đánh dấu hoàn thành (`COMPLETED` — bổ sung trạng thái mới trên `internship_placements`).

---

## 2. Thiết kế kỹ thuật trọng tâm

- **Single Source of Truth (`recruitment-service`):**
  - Bổ sung trạng thái `COMPLETED` vào `InternshipPlacement.Status` (`PLACED`, `COMPLETED`, `CANCELLED`), kèm cột `completed_at`, `completed_by`.
  - Tạo **Partial Unique Index** ở PostgreSQL: `CREATE UNIQUE INDEX uq_internship_placements_active_user ON internship_placements (user_id) WHERE status = 'PLACED';` để chống race condition khi 2 luồng cùng xếp 1 ứng viên.
  - Tạo `CandidateInternshipEligibilityService` kiểm tra:
    - `internship_placements` có bản ghi `status = 'PLACED'`, hoặc
    - `recruitments` có đơn `status = 'HIRED'` mà `job.type = 'INTERNSHIP'` (chưa có placement `COMPLETED` / `CANCELLED` khép lại).
- **Internal & Management APIs (`recruitment-service`):**
  - `GET /api/v1/recruitments/internal/candidates/{userId}/active-internship` → kiểm tra 1 ứng viên (dùng cho UI ứng viên & kiểm tra đơn lẻ).
  - `POST /api/v1/recruitments/internal/candidates/active-internships/check` → nhận `List<UUID> userIds`, trả về danh sách `ActiveInternshipSummary` (dùng cho Mentor/HR khi chọn nhiều ứng viên).
  - `POST /api/v1/staff/internship-placements/{id}/complete` (và `POST /api/v1/hr/internships/{placementId}/complete` nếu cho HR/Staff đánh dấu hoàn thành) → chuyển `PLACED` → `COMPLETED` để mở khóa ứng viên.
- **Điểm chặn Backend (`409 Conflict` — `ACTIVE_INTERNSHIP_EXISTS`):**
  1. `recruitment-service`: `apply` (`POST /jobs/{id}/apply`) khi `job.type == INTERNSHIP`.
  2. `recruitment-service`: `placeIntern` (`POST /staff/internship-placements`).
  3. `recruitment-service`: `enrollFromPrivateJd` (`POST /internal/ioc-enroll`, bỏ qua nếu trùng chính `jobId` đang resync để giữ idempotent).
  4. `job-service`: `JobService` (`createJob` / `updateJob` khi `visibility = PRIVATE` & `activateImmediately`, `updateEnrolledCandidates`) và cảnh báo/chặn hợp lệ ở `InternalProposalService` nếu ứng viên đã chính thức có vị trí thực tập.

---

## 3. Tiến độ triển khai theo giai đoạn

### Giai đoạn 1 — Chuẩn hóa trạng thái `COMPLETED` & Eligibility Service (`recruitment-service`) *(Đã hoàn thành)*
- [x] Tạo Flyway migration `V20261217_01__internship_placement_completed_and_unique_active.sql`:
  - [x] Cập nhật check constraint `status IN ('PLACED', 'COMPLETED', 'CANCELLED')`.
  - [x] Thêm `completed_at TIMESTAMPTZ`, `completed_by UUID`.
  - [x] Tạo partial unique index `uq_internship_placements_active_user` trên `(user_id) WHERE status = 'PLACED'`.
- [x] Cập nhật entity `InternshipPlacement` & repository `InternshipPlacementRepository`.
- [x] Xây dựng `CandidateInternshipEligibilityService` + DTO `ActiveInternshipInfo`.
- [x] Bổ sung endpoint đánh dấu `COMPLETED` (`POST /api/v1/staff/internship-placements/{id}/complete`) và 2 Internal API kiểm tra đơn lẻ / hàng loạt.

### Giai đoạn 2 — Gắn chặn chéo tại Backend (`recruitment-service` & `job-service`) *(Đã hoàn thành)*
- [x] Chặn trong luồng tự ứng tuyển (`RecruitmentController` / `RecruitmentService.apply`) khi `job.type == INTERNSHIP` (trả `409 ACTIVE_INTERNSHIP_EXISTS`).
- [x] Chặn trong `InternshipPlacementService.placeIntern` và `InternalIocEnrollmentController` (`/internal/ioc-enroll`).
- [x] Mở rộng `InternalIocSyncClient` (hoặc client trong `job-service`) gọi `/internal/candidates/active-internships/check` khi HR tạo/kích hoạt Private JD và cập nhật `job_enrolled_candidates` (giữ idempotent cho cùng `jobId`).
- [x] Bổ sung endpoint công khai cho Candidate đang đăng nhập tra cứu trạng thái thực tập hiện tại (`GET /api/v1/me/active-internship`) và cho Mentor/HR tra cứu cờ `hasActiveInternship` khi chọn ứng viên.

### Giai đoạn 3 — Cập nhật Frontend (UX cho Ứng viên, Mentor, HR, Staff) *(Đã hoàn thành)*
- [x] **Ứng viên (`JobDetailPage` / `CandidateJobsPage`):**
  - [x] Gọi `GET /api/v1/me/active-internship`; nếu có vị trí thực tập đang hoạt động, hiển thị banner thông tin vị trí/đợt hiện tại và disable nút **Ứng tuyển** trên các JD `INTERNSHIP` (giữ nguyên ứng tuyển với `FULLTIME`/`PARTTIME`).
- [x] **Mentor (`MentorInternalProposalsPage`):**
  - [x] Hiển thị badge **"Đang thực tập"** trên danh sách chọn ứng viên (vẫn tham khảo được trạng thái; không khóa nếu ứng viên chỉ mới nằm trong đề xuất chưa kích hoạt).
- [x] **HR (`HrJobFormPage` / `HrJobsPage`) & Staff (`StaffInternshipDemandsPage` / `HrInternDetailPage`):**
  - [x] Hiển thị badge **"Đang thực tập"** và chặn chọn trùng ứng viên đã có chỗ khi tạo/cập nhật Private JD hoặc ghép đợt IOC.
  - [x] Thêm nút **"Hoàn thành thực tập"** (chuyển `COMPLETED`) để mở khóa ứng viên sau khi kết thúc đợt.

### Giai đoạn 4 — Kiểm thử & Rà soát
- [ ] **TC-01:** Ứng viên đã được ghép Private JD (`PLACED`) → tự ứng tuyển Public JD `INTERNSHIP` bị chặn `409`, nhưng vẫn ứng tuyển được `FULLTIME`.
- [ ] **TC-02:** Ứng viên đã `HIRED` Public JD `INTERNSHIP` → HR thêm vào Private JD hoặc Staff ghép đợt khác bị chặn `409`.
- [ ] **TC-03:** Mentor gửi đề xuất có ứng viên A (`PENDING`) → ứng viên A **chưa** bị khóa cho tới khi HR kích hoạt Private JD.
- [ ] **TC-04:** Hai request ghép cùng 1 ứng viên chạy song song → chỉ 1 bên thành công nhờ Partial Unique Index.
- [ ] **TC-05:** Đánh dấu `COMPLETED` hoặc `CANCELLED` → ứng viên đăng ký/được xếp vị trí thực tập mới bình thường.
- [ ] Chạy đầy đủ Gradle tests (`recruitment-service`, `job-service`), `oxlint`, `tsc`, đồng bộ `origin/dev` và xóa file kế hoạch này sau khi toàn bộ các giai đoạn hoàn tất.
