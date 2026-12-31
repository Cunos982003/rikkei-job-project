# API Documentation — `recruitment-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `recruitment-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8086` (`http://recruitment-service:8086` trong Docker network) |
| **Cơ sở dữ liệu** | `recruitment_db` |
| **Số Controller / Endpoint** | `14` controller · `70` endpoint |
| **Trách nhiệm chính** | Đơn ứng tuyển (@Version), phỏng vấn nhiều vòng, WebRTC signaling + recording, Offer, đợt IOC, link đánh giá, Admin Dashboard |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `BoardController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/{id}/board` | JWT: ADMIN, HR, STAFF | — | Lấy bảng Kanban tuyển dụng |

### 2. `EvaluationLinkController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/integrations/pm/evaluation-links` | `X-Service-Key` (`PM_SERVICE_KEY`) | JSON body | Tạo mới phiếu đánh giá liên kết |
| `POST` | `/evaluate/exchange` | Public (token dùng một lần trong body) | JSON body (`{"token": "..."}`) | Đổi token liên kết đánh giá lấy phiên Mentor và biểu mẫu đánh giá |

### 3. `HrApplicationSummaryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/hr/applications/summary` | JWT: HR | — | Lấy thông tin has vai trò |

### 4. `HrJobApplicantsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/hr/jobs/{jobId}/applicants` | JWT: ADMIN, HR, STAFF | query: `keyword`, `workPhase`, `status`, `page`, `size` | Lấy thông tin has any vai trò |

### 5. `InternalIocEnrollmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/recruitments/internal/ioc-enroll` | `X-Internal-Service-Token` (Internal) | JSON body | Xử lý hàng loạt enroll IOC theo từng ứng viên (`acceptedUserIds`, `rejected`) (nội bộ) |
| `POST` | `/api/v1/recruitments/internal/ioc-unenroll` | `X-Internal-Service-Token` (Internal) | JSON body | Hủy ghi danh IOC (nội bộ) |
| `POST` | `/api/v1/recruitments/internal/ioc-placements/release` | `X-Internal-Service-Token` (Internal) | JSON body | Giải phóng phân công thực tập IOC theo vòng đời (`COMPLETED`/`CLOSED`/`REMOVED`) (nội bộ, idempotent) |
| `GET` | `/api/v1/recruitments/internal/candidates/{userId}/placements` | `X-Internal-Service-Token` (Internal) | — | Lấy ứng viên phân công thực tập IOC (nội bộ) |
| `GET` | `/api/v1/recruitments/internal/candidates/{userId}/placement-statuses` | `X-Internal-Service-Token` (Internal) | — | Lấy toàn bộ trạng thái phân công thực tập IOC của ứng viên để đồng bộ vòng đời (`PLACED`/`COMPLETED`/`CANCELLED`) (nội bộ) |
| `GET` | `/api/v1/recruitments/internal/ioc-batches` | `X-Internal-Service-Token` (Internal) | query: `includeClosed` | Lấy IOC đợt thực tập IOC (nội bộ) |
| `GET` | `/api/v1/recruitments/internal/candidates/{userId}/active-internship` | `X-Internal-Service-Token` (Internal) | — | Lấy ứng viên đang hoạt động thực tập IOC (nội bộ) |
| `POST` | `/api/v1/recruitments/internal/candidates/active-internships/check` | `X-Internal-Service-Token` (Internal) | JSON body | Kiểm tra ứng viên đang hoạt động thực tập IOC (nội bộ) |
| `POST` | `/api/v1/recruitments/internal/jobs/{jobId}/notify-closed` | `X-Internal-Service-Token` (Internal) | JSON body (`jobTitle`, `reason`) | Thông báo in-app tới toàn bộ ứng viên đang có đơn chưa kết thúc khi JD đóng (`CLOSED`) |

### 6. `InternalMentorRoundController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitment/internal/mentor-rounds` | `X-Internal-Service-Token` (Internal) | query: `email` | Lấy Mentor phỏng vấn vòng phỏng vấn (nội bộ) |

### 7. `InternalRecruitmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitment/applications/check` | `X-Internal-Service-Token` (Internal) | query: `companyId`, `userId` | Lấy thông tin has đang hoạt động đơn ứng tuyển |
| `POST` | `/api/v1/recruitment/applications/check-batch` | `X-Internal-Service-Token` (Internal) | JSON body | Kiểm tra hàng loạt ứng viên có đơn ứng tuyển đang hoạt động (loại trừ `WITHDRAWN`/`REJECTED`, tối đa 500 IDs) (nội bộ) |
| `POST` | `/api/v1/recruitment/applications/statuses-by-job` | `X-Internal-Service-Token` (Internal) | JSON body (`jobId`, `userIds`) | Lấy map trạng thái ứng tuyển mới nhất theo tin tuyển dụng cho danh sách ứng viên (tối đa 500 IDs, phục vụ `job-service` gắn badge trạng thái) |

### 7b. `InternalRecruitmentErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/recruitments/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa/ẩn danh dữ liệu tuyển dụng, hủy lịch phỏng vấn mở và đóng phòng WebSocket theo GDPR (nội bộ, idempotent) |

### 8. `InternshipPlacementController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/staff/internship-batches` | JWT: ADMIN, STAFF | — | Lấy thông tin has any vai trò |
| `POST` | `/api/v1/staff/internship-batches` | JWT: ADMIN, STAFF | JSON body | Tạo mới / gửi has any vai trò |
| `PUT` | `/api/v1/staff/internship-batches/{id}` | JWT: ADMIN, STAFF | JSON body | Cập nhật has any vai trò |
| `PATCH` | `/api/v1/staff/internship-batches/{id}/status` | JWT: ADMIN, STAFF | JSON body | Cập nhật has any vai trò |
| `GET` | `/api/v1/staff/internship-demands` | JWT: ADMIN, STAFF | — | Lấy thông tin has any vai trò |
| `GET` | `/api/v1/staff/internship-placements/history` | JWT: ADMIN, STAFF | Query `page`, `size` | Lấy lịch sử ghép thực tập IOC (phân trang) |
| `POST` | `/api/v1/staff/internship-placements` | JWT: ADMIN, STAFF | JSON body | Lấy thông tin has any vai trò |
| `POST` | `/api/v1/staff/internship-placements/{id}/cancel` | JWT: ADMIN, STAFF | — | Tạo mới / gửi has any vai trò |
| `POST` | `/api/v1/staff/internship-placements/{id}/complete` | JWT: ADMIN, STAFF | — | Tạo mới / gửi has any vai trò |
| `GET` | `/api/v1/companies/me/interns` | JWT: HR | — | Lấy thông tin has vai trò |
| `GET` | `/api/v1/companies/me/interns/{userId}` | JWT: HR | — | Lấy thông tin has vai trò |
| `GET` | `/api/v1/me/active-internship` | JWT: CANDIDATE | — | Lấy thông tin has vai trò |
| `POST` | `/api/v1/recruitments/candidates/active-internships/check` | JWT: ADMIN, HR, MENTOR, STAFF | JSON body | Tạo mới / gửi has any vai trò |

### 9. `InterviewScheduleController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/interviews/quick-schedule` | JWT: HR | JSON body (`applicationId`, `roundId?`, `roundName?`, `interviewerEmail?`, `slots`, `responseDeadline?`) | Đặt lịch phỏng vấn nhanh trong 1 yêu cầu (tự chuyển trạng thái `SUBMITTED`/`SCREENING` → `INTERVIEW`, tạo/dùng vòng và đề xuất khung giờ) |
| `POST` | `/api/v1/rounds/{roundId}/slots` | JWT Bearer | JSON body | Tạo mới / gửi propose khung giờ phỏng vấn |
| `GET` | `/api/v1/rounds/{roundId}/slots` | JWT Bearer | — | Lấy danh sách vòng phỏng vấn khung giờ phỏng vấn |
| `POST` | `/api/v1/rounds/{roundId}/reschedule` | JWT Bearer | JSON body | Đổi lịch phỏng vấn lịch phỏng vấn |
| `GET` | `/api/v1/me/interviews` | JWT Bearer | — | Lấy danh sách phỏng vấn của tôi |
| `POST` | `/api/v1/me/interviews/{roundId}/pick` | JWT Bearer | JSON body | Chọn khung giờ phỏng vấn |
| `GET` | `/api/v1/companies/me/interviews` | JWT Bearer | — | Lấy danh sách doanh nghiệp phỏng vấn (kèm `jobStatus`) |
| `GET` | `/api/v1/companies/me/interview-invitations` | JWT Bearer | query: `status`, `q` | Lấy danh sách doanh nghiệp phỏng vấn lời mời ứng tuyển (kèm `jobStatus`) |
| `GET` | `/api/v1/interviews/{scheduleId}/room-access` | JWT Bearer | — | Lấy phòng phỏng vấn truy cập (chặn `409 JOB_CLOSED` nếu JD đã đóng) |
| `POST` | `/api/v1/interviews/{scheduleId}/complete` | JWT Bearer | — | Hoàn tất phỏng vấn (chặn `409 JOB_CLOSED` nếu JD đã đóng) |
| `GET` | `/api/v1/companies/me/interview-history` | JWT Bearer | query: `result`, `q` | Lấy danh sách doanh nghiệp phỏng vấn lịch sử (kèm `jobStatus`) |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings` | JWT Bearer | — | Lấy danh sách bản ghi hình (cho phép chỉ đọc kể cả khi JD `CLOSED`) |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings/stream-token` | JWT Bearer | — | Cấp bản ghi hình stream token |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings/status` | JWT Bearer | — | Lấy bản ghi hình trạng thái |
| `POST` | `/api/v1/interviews/{scheduleId}/recordings/segments` | JWT Bearer | multipart/form-data; query: `segmentIndex`, `file` | Tải lên bản ghi hình đoạn ghi hình (chặn `409 JOB_CLOSED` nếu JD đã đóng) |
| `POST` | `/api/v1/interviews/{scheduleId}/recordings/finalize` | JWT Bearer | query: `durationSeconds` | Hoàn tất bản ghi hình (chặn `409 JOB_CLOSED` nếu JD đã đóng) |
| `GET` | `/api/v1/interviews/{scheduleId}/recording` | JWT Bearer | query: `download`, `streamToken`, `recordingId` | Phát trực tiếp / tải xuống bản ghi hình (vẫn mở khi JD `CLOSED`) |
| `POST` | `/api/v1/interviews/confirmation` | Công khai (token email) | JSON body | Xác nhận / từ chối tham dự phỏng vấn (chặn `409 JOB_CLOSED` nếu JD đã đóng) |

### 10. `OfferController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1` | JWT Bearer | JSON body | Gửi thư mời nhận việc (Offer) |
| `POST` | `/api/v1` | JWT Bearer | — | Xác nhận onboard |
| `GET` | `/api/v1/hr/applications` / `/api/v1/applications` | JWT: HR (hoặc STAFF/ADMIN) | query: `jobId`, `status`, `statuses` (danh sách nhiều trạng thái cách nhau bởi dấu phẩy), `page`, `size` (mặc định `20`, tối đa `100`) | Lấy danh sách cho HR |
| `GET` | `/api/v1/me/offers` | JWT Bearer | — | Lấy danh sách thư mời nhận việc (Offer) của tôi |
| `GET` | `/api/v1/me/offers/{id}` | JWT Bearer | — | Lấy thư mời nhận việc (Offer) của tôi |
| `POST` | `/api/v1/me/offers/{id}/accept` | JWT Bearer | — | Chấp nhận thư mời nhận việc (Offer) |
| `POST` | `/api/v1/me/offers/{id}/decline` | JWT Bearer | JSON body | Từ chối thư mời nhận việc (Offer) |
| `GET` | `/api/v1/me/employment-records` | JWT Bearer | — | Lấy danh sách nhận việc bản ghi của tôi |

### 11. `RecruitmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1` | JWT Bearer | JSON body | Ứng tuyển đơn ứng tuyển |
| `GET` | `/api/v1/me/recruitments` | JWT Bearer | query: `status` | Lấy danh sách đơn ứng tuyển |
| `GET` | `/api/v1/me/recruitments/{id}` | JWT Bearer | — | Lấy đơn ứng tuyển |
| `GET` | `/api/v1` | JWT Bearer | — | Lấy cho duyệt |
| `POST` | `/api/v1` | JWT Bearer | JSON body | Chuyển trạng thái đơn ứng tuyển |
| `GET` | `/api/v1/applications/{id}/rounds` / `/api/v1/recruitments/{id}/rounds` | JWT: HR, STAFF, ADMIN | — | Lấy danh sách vòng phỏng vấn nhẹ của đơn ứng tuyển (không gọi AI match score) |
| `POST` | `/api/v1` | JWT Bearer | JSON body | Tạo mới vòng phỏng vấn |
| `PUT` | `/api/v1` | JWT Bearer | JSON body | Cập nhật vòng phỏng vấn |
| `DELETE` | `/api/v1` | JWT Bearer | — | Xóa vòng phỏng vấn |
| `GET` | `/api/v1/staff/recruitments` / `/api/v1/staff/applications` | JWT: STAFF, ADMIN | query: `companyId` (UUID hoặc tiền tố mã), `jobId` (UUID hoặc tiền tố mã), `status` | Lấy danh sách cho Cán bộ |
| `POST` | `/api/v1/me/recruitments/{id}/withdraw` | JWT Bearer | JSON body | Rút đơn ứng tuyển |
| `GET` | `/api/v1/recruitments/{id}/cv-snapshot` | JWT Bearer | — | Lấy CV bản chụp CV |

### 12. Recruitment Reports (`RecruitmentReportController`)
*Báo cáo hiệu quả tuyển dụng & xuất Excel (UT-05)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/reports/recruitment` | JWT: ADMIN, HR, STAFF | query: `from`, `to`, `companyId`, `jobId`, `courseName` | Lấy báo cáo phễu tuyển dụng theo thời gian, công ty, JD và khoá học |
| `GET` | `/api/v1/reports/recruitment/export` | JWT: ADMIN, HR, STAFF | query: `from`, `to`, `companyId`, `jobId`, `courseName` | Xuất báo cáo tuyển dụng ra file Excel (.xlsx) |

### 13. `AdminDashboardController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/dashboard/summary` / `/admin/dashboard/summary` | JWT: ADMIN | — | Lấy tổng hợp |
| `GET` | `/api/v1/admin/dashboard/trends` / `/admin/dashboard/trends` | JWT: ADMIN | query: `range` | Lấy tổng hợp |
| `GET` | `/api/v1/admin/dashboard/alerts` / `/admin/dashboard/alerts` | JWT: ADMIN | — | Lấy trends |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8086/swagger-ui/index.html` *(tắt ở production)*.
