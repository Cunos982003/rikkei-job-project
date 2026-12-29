# API Documentation — `job-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `job-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8085` (`http://job-service:8085` trong Docker network) |
| **Cơ sở dữ liệu** | `job_db` |
| **Số Controller / Endpoint** | `19` controller · `79` endpoint |
| **Trách nhiệm chính** | Doanh nghiệp, JD (PUBLIC & PRIVATE IOC), duyệt JD, điểm khớp, ứng viên ghi danh thực tập, đề xuất IOC, kỷ luật thực tập |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `CandidateSearchController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/{jobId}/candidates` | JWT: HR | query: `minScore`, `skills`, `keyword`, `page`, `size` | Tìm kiếm & xếp hạng ứng viên công khai khớp theo JD, trả kèm `applicationStatus` (`SUBMITTED`/`SCREENING`/`INTERVIEW`/`OFFER`/`HIRED`; che `null` nếu `REJECTED`/`WITHDRAWN`) |

### 2. Companies (`CompanyController`)
*API quản lý hồ sơ doanh nghiệp dành cho HR*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/companies/me` / `/companies/me` | JWT: HR | — | Xem hồ sơ công ty của tôi |
| `PUT` | `/api/v1/companies/me` / `/companies/me` | JWT: HR | JSON body | Xem hồ sơ công ty của tôi |
| `PUT` | `/api/v1/companies/{id}` / `/companies/{id}` | JWT: ADMIN, HR, STAFF | JSON body | Chỉnh sửa hồ sơ công ty theo ID |
| `POST` | `/api/v1/companies/me/logo` / `/companies/me/logo` | JWT: HR | multipart/form-data; query: `file` | Tải lên logo công ty |

### 3. Staff Companies (`StaffCompanyController`)
*API quản lý doanh nghiệp và cấp tài khoản HR dành cho cán bộ*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/staff/companies` / `/staff/companies` | JWT: ADMIN, STAFF | JSON body | Tạo doanh nghiệp mới |
| `POST` | `/api/v1/staff/companies/{id}/hr-accounts` / `/staff/companies/{id}/hr-accounts` | JWT: ADMIN, STAFF | JSON body | Cấp tài khoản HR cho doanh nghiệp |
| `POST` | `/api/v1/staff/companies/{id}/logo` / `/staff/companies/{id}/logo` | JWT: ADMIN, STAFF | multipart/form-data; query: `file` | Tải lên logo doanh nghiệp |
| `GET` | `/api/v1/staff/companies` / `/staff/companies` | JWT: ADMIN, STAFF | query: `q`, `status`, `page`, `size` | Danh sách doanh nghiệp |
| `GET` | `/api/v1/staff/companies/{id}` / `/staff/companies/{id}` | JWT: ADMIN, STAFF | — | Xem chi tiết doanh nghiệp theo ID |
| `POST` | `/api/v1/staff/companies/{id}/lock` / `/staff/companies/{id}/lock` | JWT: ADMIN, STAFF | JSON body | Khoá doanh nghiệp |
| `POST` | `/api/v1/staff/companies/{id}/unlock` / `/staff/companies/{id}/unlock` | JWT: ADMIN, STAFF | — | Mở khoá doanh nghiệp |
| `GET` | `/api/v1/staff/companies/{id}/history` / `/staff/companies/{id}/history` | JWT: ADMIN, STAFF | query: `page`, `size` | Lịch sử thao tác doanh nghiệp |

### 4. Staff HR Accounts (`StaffHrAccountController`)
*API quản lý trạng thái khóa/mở khóa tài khoản HR*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/staff/hr-accounts/{id}/lock` / `/staff/hr-accounts/{id}/lock` | JWT: ADMIN, STAFF | JSON body | Khóa tài khoản HR |
| `POST` | `/api/v1/staff/hr-accounts/{id}/unlock` / `/staff/hr-accounts/{id}/unlock` | JWT: ADMIN, STAFF | — | Mở khóa tài khoản HR |
| `DELETE` | `/api/v1/staff/hr-accounts/{id}` / `/staff/hr-accounts/{id}` | JWT: ADMIN, STAFF | — | Mở khóa tài khoản HR |

### 5. Internal Internship Proposals (`InternalProposalController`)
*API phối hợp Mentor - HR cho đề xuất thực tập nội bộ và JD Private*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/mentor/internal-proposals` | `X-Internal-Service-Token` (Internal) | JSON body | Mentor tạo đề xuất thực tập nội bộ gửi HR |
| `GET` | `/api/v1/mentor/internal-proposals` | `X-Internal-Service-Token` (Internal) | query: `status`, `page`, `size` | Danh sách đề xuất thực tập nội bộ của Mentor |
| `GET` | `/api/v1/hr/internal-proposals` | `X-Internal-Service-Token` (Internal) | query: `status`, `page`, `size` | Danh sách đề xuất thực tập nội bộ gửi đến công ty của HR |
| `GET` | `/api/v1/internal-proposals/{id}` | `X-Internal-Service-Token` (Internal) | — | Chi tiết đề xuất thực tập nội bộ kèm danh sách ứng viên và trao đổi |
| `POST` | `/api/v1/internal-proposals/{id}/messages` | `X-Internal-Service-Token` (Internal) | JSON body | Gửi tin nhắn trao đổi giữa Mentor, HR và Staff trên đề xuất / JD nội bộ |
| `GET` | `/api/v1/internal-proposals/by-job/{jobId}` | `X-Internal-Service-Token` (Internal) | — | Lấy (hoặc khởi tạo) luồng trao đổi gắn với JD nội bộ theo jobId |
| `POST` | `/api/v1/internal-proposals/by-job/{jobId}/messages` | `X-Internal-Service-Token` (Internal) | JSON body | Gửi tin nhắn trao đổi trực tiếp theo jobId của JD nội bộ (Staff ↔ HR ↔ Mentor) |
| `POST` | `/api/v1/hr/internal-proposals/{id}/accept` | `JWT: HR` | — | HR chấp nhận & kích hoạt đề xuất JD Nội bộ do Staff gửi tới |
| `POST` | `/api/v1/hr/internal-proposals/{id}/reject` | `JWT: HR` | JSON body | HR từ chối đề xuất thực tập nội bộ |
| `POST` | `/api/v1/hr/internal-proposals/private-jd` | `JWT: HR` | JSON body | HR khởi tạo đề xuất JD Nội bộ gửi Staff chọn Đợt IOC, Giảng viên và Danh sách ứng viên |
| `POST` | `/api/v1/staff/internal-proposals/private-jd` | `JWT: ADMIN, STAFF` | JSON body | Staff tạo & gửi đề xuất Đợt IOC, Giảng viên, Ứng viên (tùy chọn kèm JD) tới Công ty và tài khoản HR chỉ định |
| `PUT` | `/api/v1/internal-proposals/{id}/staff-review` | `JWT: ADMIN, STAFF` | JSON body | Staff cập nhật Đợt IOC, Giảng viên, Ứng viên (hoặc JD) và gửi lại HR xác nhận |
| `PUT` | `/api/v1/internal-proposals/{id}/hr-review` | `JWT: HR` | JSON body | HR tạo hoặc chỉnh sửa thông tin JD trên đề xuất và gửi lại Staff xác nhận |
| `POST` | `/api/v1/internal-proposals/{id}/confirm` | `JWT: HR, STAFF, ADMIN` | — | Bên đang giữ lượt xác nhận chốt cuối (không thay đổi thêm) để tạo và kích hoạt JD Nội bộ |
| `POST` | `/api/v1/staff/internal-proposals/{id}/reject` | `JWT: ADMIN, STAFF` | JSON body | Staff từ chối đề xuất JD Nội bộ kèm lý do |
| `GET` | `/api/v1/internal-proposals/discussions` | `JWT: MENTOR, HR, STAFF, ADMIN` | query: `status` | Danh sách luồng trao đổi JD Nội bộ theo tài khoản hiện tại (Zalo-style hub) |
| `GET` | `/api/v1/staff/internal-proposals` | `JWT: ADMIN, STAFF` | query: `status`, `source` | Danh sách toàn bộ JD / đề xuất thực tập nội bộ để Staff quản lý và phê duyệt |
| `GET` | `/api/v1/internal-proposals/companies/{companyId}/hr-accounts` | `JWT: ADMIN, STAFF` | — | Danh sách tài khoản HR thuộc công ty để Staff chọn gửi đề xuất JD Nội bộ |
| `GET` | `/api/v1/hr/mentors` | JWT: HR, STAFF, ADMIN | query: `q` | Danh sách Mentor hoạt động để HR gán vào JD nội bộ |
| `GET` | `/api/v1/internal-proposals/candidates/lookup` | JWT: MENTOR, HR, STAFF, ADMIN | query: `keyword` | Tra cứu ứng viên để thêm vào đề xuất / JD nội bộ (`ROLE_HR` bị ẩn email và không tra cứu qua email) |
| `GET` | `/api/v1/internal-proposals/candidates/eligibility` | JWT: MENTOR, HR, STAFF, ADMIN | query: `batchId`, `jobId`, `keyword` | Tra cứu điều kiện tham gia IOC (`ROLE_HR` chỉ nhận tên, lớp và cờ `eligible = true/false`; ẩn email, lý do kỷ luật và công ty thực tập khác) |
| `GET` | `/api/v1/internal-proposals/companies/active` | JWT: MENTOR, HR, STAFF, ADMIN | — | Danh sách doanh nghiệp đang hoạt động để Mentor chọn gửi đề xuất |
| `GET` | `/api/v1/internal-proposals/ioc-batches` | JWT: MENTOR, HR, STAFF, ADMIN | — | Danh sách đợt thực tập IOC hiện hành |

### 6. `CandidateInvitationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/me/invitations` | JWT: CANDIDATE | — | Lấy thông tin has vai trò |
| `POST` | `/api/v1/jobs/me/invitations/{id}/decline` | JWT: CANDIDATE | — | Tạo mới / gửi has vai trò |

### 7. `InvitationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/jobs/{jobId}/invitations/{userId}` | JWT: HR | JSON body | Tạo mới / gửi has vai trò |
| `GET` | `/api/v1/jobs/{jobId}/invitations` | JWT: HR | — | Lấy thông tin has vai trò |

### 8. `JobQueryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/jobs` / `/api/v1/jobs` | JWT Bearer | query: `q`, `keyword`, `position`, `level`, `type`... | Lấy danh sách tin tuyển dụng (JD) |

### 9. Private JD Interns & Complaint Execution Facade (`InternalComplaintExecutionController`)
*API xem học viên JD nội bộ, hạn chế kỷ luật và facade thực thi khiếu nại*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}` | `X-Internal-Service-Token` (Internal) | — | Xác thực ngữ cảnh ghi danh học viên cho evidence-service lúc tạo khiếu nại |
| `POST` | `/api/v1/jobs/internal/{jobId}/execute-complaint-action` | `X-Internal-Service-Token` (Internal) | JSON body | Facade thực thi nguyên tử (idempotent) phương án xử lý khiếu nại học viên |
| `POST` | `/api/v1/jobs/internal/complaints/{complaintId}/compensate` | `X-Internal-Service-Token` (Internal) | JSON body | Hoàn tác khiếu nại từ trạng thái lỗi thực thi (nội bộ, idempotent) |
| `POST` | `/api/v1/jobs/internal/ioc-enrollments/release` | `X-Internal-Service-Token` (Internal) | JSON body | Giải phóng học viên thực tập IOC khi đóng JD hoặc hoàn thành đợt (nội bộ, idempotent) |
| `GET` | `/` | `X-Internal-Service-Token` (Internal) | — | Danh sách học viên tham gia JD nội bộ kèm kỹ năng và lịch đợt IOC |
| `GET` | `/api/v1/staff/intern-restrictions` | `X-Internal-Service-Token` (Internal) | — | Danh sách học viên đang bị đình chỉ/thu hồi quyền thực tập nội bộ |
| `POST` | `/api/v1/staff/intern-restrictions/{id}/lift` | `X-Internal-Service-Token` (Internal) | — | Danh sách học viên đang bị đình chỉ/thu hồi quyền thực tập nội bộ |

### 10. `InternalInternshipDemandController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/internal/internship-demands` / `/jobs/internal/internship-demands` | `X-Internal-Service-Token` (Internal) | — | Lấy approved thực tập IOC nhu cầu thực tập (nội bộ) |

### 10b. `InternalJobErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/jobs/internal/{userId}/erasure` / `/jobs/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa và ẩn danh dữ liệu việc làm của người dùng theo GDPR (nội bộ, idempotent) |

### 11. `InternalJobAdminStatsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/internal/admin-stats` | `X-Internal-Service-Token` (Internal) | query: `stalePendingHours` | Lấy Quản trị viên thống kê (nội bộ) |

### 12. `InternalJobViewsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/internal/job-views/stats` / `/api/v1/jobs/internal/job-views/stats` | `X-Internal-Service-Token` (Internal) | query: `from`, `to`, `companyId`, `jobId` | Lấy tin tuyển dụng (JD) lượt xem thống kê (nội bộ) |

### 13. `InternalMentorJobController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates` | `X-Internal-Service-Token` (Internal) | query: `mentorEmail` | Lấy Mentor đã ghi danh ứng viên (nội bộ) |
| `GET` | `/api/v1/jobs/internal/candidates/{userId}/jds` | `X-Internal-Service-Token` (Internal) | query: `extraJobIds` | Lấy ứng viên jds (nội bộ) |
| `GET` | `/api/v1/jobs/internal/{jobId}/skills-detail` | `X-Internal-Service-Token` (Internal) | — | Lấy tin tuyển dụng (JD) kỹ năng chi tiết (nội bộ) |

### 14. Tin tuyển dụng (`JobController`)
*API quản lý tin tuyển dụng (JD) theo vị trí và kỹ năng yêu cầu*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/jobs` / `/jobs` | JWT: HR | JSON body | Tạo mới tin tuyển dụng (Bản nháp) |
| `PUT` | `/` | JWT: HR | JSON body | Cập nhật thông tin tin tuyển dụng |
| `PUT` | `/` | JWT: HR | JSON body | Cập nhật danh sách kỹ năng yêu cầu cho JD |
| `POST` | `/` | JWT: HR | — | Gửi duyệt tin tuyển dụng |
| `POST` | `/` | JWT: HR | — | Đóng tin tuyển dụng |
| `POST` | `/` | `X-Internal-Service-Token` (Internal) | JSON body | Đóng tin tuyển dụng nội bộ (Internal) |
| `POST` | `/` | `X-Internal-Service-Token` (Internal) | JSON body | Khóa doanh nghiệp nội bộ (Internal) |
| `GET` | `/api/v1/jobs/internal/{id}` / `/jobs/internal/{id}` | `X-Internal-Service-Token` (Internal) | — | Lấy chi tiết tin tuyển dụng nội bộ (không ghi `job_views`, trả đủ `hrEmails`) |
| `POST` | `/api/v1/jobs/internal/statuses` / `/jobs/internal/statuses` | `X-Internal-Service-Token` (Internal) | JSON body (`List<UUID>`) | Lấy map trạng thái (`APPROVED`/`EXPIRED`/`CLOSED`...) theo danh sách Job ID (nội bộ) |
| `POST` | `/api/v1/jobs/internal/companies/names` / `/jobs/internal/companies/names` | `X-Internal-Service-Token` (Internal) | JSON body | Lấy tên doanh nghiệp theo danh sách ID (nội bộ) |
| `GET` | `/api/v1/jobs/internal/companies/{id}/status` / `/jobs/internal/companies/{id}/status` | `X-Internal-Service-Token` (Internal) | — | Kiểm tra trạng thái hoạt động/khóa của doanh nghiệp (nội bộ) |
| `GET` | `/api/v1/companies/me/jobs` / `/companies/me/jobs` | JWT: HR | query: `status`, `visibility`, `level`, `type`, `q`, `sort`, `page`, `size` | Danh sách tin tuyển dụng của công ty tôi (tìm kiếm, lọc, sắp xếp) |
| `PUT` | `/` | JWT: HR | JSON body | Cập nhật danh sách ứng viên ghi danh vào JD nội bộ (Private) |
| `POST` | `/` | JWT: HR | — | Đồng bộ lại ứng viên của JD nội bộ sang Recruitment & Profile IOC |
| `GET` | `/` | JWT Bearer | — | Xem chi tiết tin tuyển dụng |
| `GET` | `/api/v1/staff/jobs` / `/staff/jobs` | JWT: ADMIN, STAFF | query: `status`, `companyId`, `page`, `size` | Danh sách tin tuyển dụng cho Cán bộ |
| `POST` | `/api/v1/staff/jobs/{id}/approve` / `/staff/jobs/{id}/approve` | JWT: ADMIN, STAFF | JSON body (tùy chọn cho JD Private) | Phê duyệt tin tuyển dụng (kèm cấu hình đợt IOC, Mentor, ứng viên nếu là JD Nội bộ) |
| `POST` | `/` | JWT: ADMIN, STAFF | JSON body | Từ chối tin tuyển dụng |

### 15. Việc làm đã lưu (`SavedJobController`)
*API lưu và bỏ lưu tin tuyển dụng cho ứng viên*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/candidate/saved-jobs` | JWT: CANDIDATE | — | Lấy danh sách việc làm đã lưu |
| `POST` | `/api/v1/candidate/saved-jobs` | JWT: CANDIDATE | JSON body | Lấy danh sách việc làm đã lưu |
| `DELETE` | `/api/v1/candidate/saved-jobs/{jobId}` | JWT: CANDIDATE | — | Bỏ lưu việc làm khỏi danh sách quan tâm |

### 16. `JobSummaryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/companies/me/jobs/summary` | JWT: HR | — | Lấy thông tin has vai trò |

### 17. Độ khớp kỹ năng ứng viên với JD (`MatchController`)
*API tính toán điểm khớp ứng viên với JD theo kỹ năng (DN-06)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/internal/{id}/match/{userId}` / `/jobs/internal/{id}/match/{userId}` | `X-Internal-Service-Token` (Internal) | — | Xem điểm khớp của ứng viên với tin tuyển dụng (Internal) |
| `GET` | `/api/v1/jobs/{id}/match/me` / `/jobs/{id}/match/me` | JWT: CANDIDATE | — | Xem điểm khớp của chính mình với tin tuyển dụng (CANDIDATE) |
| `GET` | `/api/v1/jobs/{id}/match/{userId}` / `/jobs/{id}/match/{userId}` | JWT: ADMIN, HR, STAFF | — | Xem điểm khớp của ứng viên với tin tuyển dụng (HR/STAFF/ADMIN) |
| `POST` | `/api/v1/jobs/internal/match-scores/mark-stale/{userId}` / `/jobs/internal/match-scores/mark-stale/{userId}` | `X-Internal-Service-Token` (Internal) | — | Đánh dấu stale cache match_scores của một ứng viên (Internal) |

### 18. `ShortlistController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/jobs/{jobId}/shortlist/{userId}` | JWT: HR | — | Tạo mới / gửi has vai trò |
| `DELETE` | `/api/v1/jobs/{jobId}/shortlist/{userId}` | JWT: HR | — | Xóa has vai trò |
| `GET` | `/api/v1/jobs/{jobId}/shortlist` | JWT: HR | — | Lấy thông tin has vai trò |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8085/swagger-ui/index.html` *(tắt ở production)*.
