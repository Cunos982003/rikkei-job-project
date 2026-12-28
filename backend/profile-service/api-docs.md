# API Documentation — `profile-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `profile-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8082` (`http://profile-service:8082` trong Docker network) |
| **Cơ sở dữ liệu** | `profile_db` |
| **Số Controller / Endpoint** | `15` controller · `91` endpoint |
| **Trách nhiệm chính** | Hồ sơ ứng viên, CV chuẩn (PDF), portfolio, chứng chỉ, upload an toàn, consent công khai, mở khóa liên hệ, đồng bộ nguồn ngoài |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AdminProfileEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/profiles/{userId}` | JWT: ADMIN | JSON body | Cập nhật hồ sơ năng lực |

### 2. `CandidateDirectoryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/candidate-directory/skills` | JWT Bearer | — | Lấy danh sách kỹ năng danh bạ ứng viên |
| `GET` | `/api/v1/candidates` | JWT Bearer | query: `keyword`, `page`, `size` | Lấy danh sách ứng viên công khai (ẩn PII khi chưa mở liên hệ) |
| `GET` | `/api/v1/candidates/{userId}` | JWT Bearer | — | Lấy chi tiết ứng viên kèm `contactLocked` và `contactAccessStatus` (`LOCKED` \| `PENDING` \| `UNLOCKED`); tự ghi nhật ký đúng căn cứ `APPLICATION` hoặc `APPROVED_REQUEST` khi HR có quyền xem PII |

### 3. `CertificateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/profiles/me/certificates` | JWT Bearer | JSON body | Tạo mới chứng chỉ |
| `GET` | `/api/v1/profiles/me/certificates` | JWT Bearer | — | Lấy chứng chỉ |
| `GET` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | — | Lấy chứng chỉ |
| `PUT` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | JSON body | Cập nhật chứng chỉ |
| `DELETE` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | — | Xóa chứng chỉ |

### 4. `ContactController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/candidates/{userId}/contact-requests` | JWT: HR | JSON body (`reason`, `jobId?`) | HR gửi yêu cầu mở khóa liên hệ tới chính ứng viên (chặn trùng `PENDING`/`APPROVED` theo từng cặp `(hrId, userId)` và áp dụng thời gian chờ cấu hình `profile.contact_request_cooldown_days`, mặc định 1 ngày/lần) |
| `GET` | `/api/v1/candidates/{userId}/contact` | JWT: HR | — | HR mở xem Email & SĐT ứng viên khi đủ quyền (`APPLICATION` theo công ty hoặc `APPROVED_REQUEST` của chính HR đó) và ghi nhật ký truy cập |
| `GET` | `/api/v1/me/contact-access-logs` | JWT: CANDIDATE | — | Ứng viên xem nhật ký các HR/doanh nghiệp đã mở thông tin liên hệ của mình (kèm `companyName`, `hrName`, `hrEmail`) |
| `GET` | `/api/v1/me/contact-requests` | JWT: CANDIDATE | query: `status?` | Ứng viên xem danh sách yêu cầu mở thông tin liên hệ gửi tới mình (kèm `companyName`, `hrName`/`hrEmail`, `reason`, `rejectReason`) |
| `POST` | `/api/v1/me/contact-requests/{id}/approve` | JWT: CANDIDATE | — | Ứng viên tự chấp thuận yêu cầu mở thông tin liên hệ thuộc về mình và thông báo cho HR |
| `POST` | `/api/v1/me/contact-requests/{id}/reject` | JWT: CANDIDATE | JSON body (`reason?`) | Ứng viên tự từ chối yêu cầu mở thông tin liên hệ thuộc về mình (kèm lý do tùy chọn) và thông báo cho HR |
| `GET` | `/api/v1/staff/contact-requests` | JWT: STAFF, ADMIN | query: `status?` | Cán bộ vận hành tra cứu lịch sử yêu cầu mở liên hệ ở chế độ chỉ xem giám sát (enrich batch `companyName`, `hrName`/`hrEmail`, `candidateName`/`candidateEmail`) |
| `GET` | `/api/v1/staff/contact-access-logs` | JWT: STAFF, ADMIN | query: `companyId`, `userId`, `from`, `to` | Cán bộ vận hành tra cứu nhật ký mở liên hệ (enrich batch `companyName`, `hrName`/`hrEmail` từ `auth-service`, `candidateName`/`candidateEmail`) |

### 5. `EducationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/profiles/me/educations` | JWT Bearer | JSON body | Tạo mới học vấn |
| `GET` | `/api/v1/profiles/me/educations` | JWT Bearer | — | Lấy học vấn |
| `GET` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | — | Lấy học vấn |
| `PUT` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | JSON body | Cập nhật học vấn |
| `DELETE` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | — | Xóa học vấn |

### 6. `FileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/files` | JWT Bearer | multipart/form-data; query: `file`, `category` | Tải lên tệp |
| `GET` | `/api/v1/files/sign` | JWT Bearer | query: `path` | Lấy thông tin sign tệp URL |
| `GET` | `/api/v1/files/{storedName}` | JWT Bearer | query: `exp`, `sig` | Tải xuống tệp |
| `GET` | `/api/v1/files/minio/{storedName:.+}` | JWT Bearer | query: `exp`, `sig` | Tải xuống từ minio |

### 7. `InternalAssessmentBridgeController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/visibility/{userId}` | `X-Internal-Service-Token` (Internal) | — | Kiểm tra trạng thái công khai (nội bộ) |
| `GET` | `/api/v1/profiles/internal/candidates/{userId}` | `X-Internal-Service-Token` (Internal) | — | Lấy ứng viên tổng hợp (nội bộ) |
| `POST` | `/api/v1/profiles/internal/candidates/batch` | `X-Internal-Service-Token` (Internal) | JSON body | Lấy ứng viên summaries (nội bộ) |
| `GET` | `/api/v1/profiles/internal/candidates/search` | `X-Internal-Service-Token` (Internal) | query: `keyword` | Tìm kiếm ứng viên (nội bộ) |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}/summary` | `X-Internal-Service-Token` (Internal) | — | Lấy thực tập IOC tổng hợp (nội bộ) |
| `GET` | `/api/v1/profiles/internal/internships/mentor` | `X-Internal-Service-Token` (Internal) | query: `email`, `includeEnded` | Lấy Mentor thực tập IOC (nội bộ, hỗ trợ trả cả kỳ đã kết thúc khi `includeEnded=true`) |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}/tasks` | `X-Internal-Service-Token` (Internal) | query: `mentorEmail`, `batchId` | Lấy ứng viên thực tập IOC nhiệm vụ (nội bộ) |
| `POST` | `/api/v1/profiles/internal/internships/enroll` | `X-Internal-Service-Token` (Internal) | JSON body | Ghi danh nội bộ tin tuyển dụng (JD) thực tập IOC |
| `POST` | `/api/v1/profiles/internal/internships/unenroll` | `X-Internal-Service-Token` (Internal) | JSON body | Hủy ghi danh nội bộ tin tuyển dụng (JD) thực tập IOC |
| `POST` | `/api/v1/profiles/internal/internships/status` | `X-Internal-Service-Token` (Internal) | JSON body | Cập nhật trạng thái thực tập IOC theo vòng đời (`COMPLETED`/`CLOSED`/`REMOVED`, chỉ ẩn portfolio & recompute badge khi `REMOVED`) (nội bộ, idempotent) |
| `POST` | `/api/v1/profiles/internal/{userId}/force-private` | `X-Internal-Service-Token` (Internal) | JSON body | Chuyển hồ sơ sang `PRIVATE` và đánh dấu `match_scores` stale khi tài khoản bị khóa hoặc đổi vai trò ở `auth-service` (nội bộ, idempotent) |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}` | `X-Internal-Service-Token` (Internal) | — | Lấy ứng viên thực tập IOC (nội bộ) |
| `GET` | `/api/v1/profiles/internal/mentor/assigned-candidates` | `X-Internal-Service-Token` (Internal) | query: `mentorId`, `mentorEmail` | Lấy Mentor được phân công ứng viên (nội bộ) |

### 8. `InternalCandidateCoursesController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/candidate-courses` | `X-Internal-Service-Token` (Internal) | query: `userIds` | Lấy ứng viên khóa học (nội bộ) |
| `POST` | `/api/v1/profiles/internal/candidate-courses` | `X-Internal-Service-Token` (Internal) | JSON body | Gửi ứng viên khóa học (nội bộ) |

### 9. `InternalCvDraftController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/cvs/{cvId}/snapshot` | `X-Internal-Service-Token` (Internal) | query: `userId`, `projectId` | Lấy CV bản nháp bản chụp CV (nội bộ) |
| `POST` | `/api/v1/profiles/internal/cvs/{cvId}/apply-draft` | `X-Internal-Service-Token` (Internal) | JSON body | Ứng tuyển bản nháp tới CV (nội bộ) |

### 10. Internships (TT-01) (`InternshipController`)
*API đồng bộ và tra cứu lịch sử thực tập IOC của ứng viên*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me/internships` | JWT Bearer | — | Đồng bộ và lấy danh sách thực tập IOC của tôi |
| `GET` | `/api/v1/profiles/{userId}/internships` | JWT Bearer | — | Lấy danh sách thực tập IOC theo userId ứng viên |
| `GET` | `/api/v1/profiles/{userId}/internships/{id}` | JWT Bearer | — | Lấy chi tiết 1 đợt thực tập IOC theo internshipId |
| `GET` | `/api/v1/profiles/public/{publicToken}/internships` | JWT Bearer | — | Khai |

### 11. `ProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me` | JWT Bearer | — | Lấy hồ sơ năng lực của tôi |
| `PUT` | `/api/v1/profiles/me` | JWT Bearer | JSON body | Cập nhật hồ sơ năng lực của tôi |
| `POST` | `/api/v1/profiles/me/publish` | JWT Bearer | JSON body | Xuất bản hồ sơ năng lực |
| `POST` | `/api/v1/profiles/me/withdraw` | JWT Bearer | — | Rút hồ sơ năng lực |
| `DELETE` | `/api/v1/profiles/me/erasure` | JWT Bearer | — | Xóa erase hồ sơ năng lực của tôi |
| `GET` | `/api/v1/profiles/me/review-history` | JWT Bearer | — | Duyệt lịch sử |
| `GET` | `/api/v1/profiles/me/portfolio` | JWT Bearer | — | Lấy portfolio của tôi |
| `GET` | `/api/v1/profiles/{userId}/portfolio` | JWT Bearer | — | Lấy công khai portfolio |
| `POST` | `/api/v1/profiles/me/portfolio` | JWT Bearer | JSON body | Tạo mới dự án |
| `PUT` | `/api/v1/profiles/me/portfolio/{projectId}` | JWT Bearer | JSON body | Cập nhật dự án |
| `DELETE` | `/api/v1/profiles/me/portfolio/{projectId}` | JWT Bearer | — | Xóa dự án |
| `PUT` | `/api/v1/profiles/me/portfolio/order` | JWT Bearer | JSON body | Cập nhật reorder dự án |
| `POST` | `/api/v1/profiles/me/portfolio/{projectId}/media` | JWT Bearer | multipart/form-data | Tải lên tệp đa phương tiện |
| `DELETE` | `/api/v1/profiles/me/portfolio/{projectId}/media/{mediaId}` | JWT Bearer | — | Xóa tệp đa phương tiện |
| `PUT` | `/api/v1/profiles/me/portfolio/{projectId}/media/order` | JWT Bearer | JSON body | Cập nhật reorder tệp đa phương tiện |
| `GET` | `/api/v1/profiles/me/cvs` | JWT Bearer | — | Lấy c vs của tôi |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | — | Lấy CV của tôi |
| `POST` | `/api/v1/profiles/me/cvs` | JWT Bearer | JSON body | Tạo mới CV |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | JSON body | Cập nhật CV |
| `DELETE` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | — | Xóa CV |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/sections` | JWT Bearer | — | Lấy CV các mục CV |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}/sections` | JWT Bearer | JSON body | Tạo hoặc cập nhật mục CV |
| `DELETE` | `/api/v1/profiles/me/cvs/{cvId}/sections/{sectionType}` | JWT Bearer | — | Xóa mục CV |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}/sections/order` | JWT Bearer | JSON body | Cập nhật reorder các mục CV |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/preview` | JWT Bearer | — | Lấy CV preview |
| `POST` | `/api/v1/profiles/me/cvs/{cvId}/generate-pdf` | JWT Bearer | query: `HttpServletRequest` | Sinh PDF |
| `GET` | `/api/v1/profiles/public/{publicToken}` | JWT Bearer | — | Lấy công khai CV |
| `GET` | `/api/v1/profiles/public/{publicToken}/preview` | JWT Bearer | — | Lấy công khai CV preview |
| `GET` | `/api/v1/profiles/public/{publicToken}/pdf` | JWT Bearer | query: `inline`, `HttpServletRequest` | Tải xuống công khai PDF |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/pdf` | JWT Bearer | query: `inline`, `HttpServletRequest` | Tải xuống nội bộ PDF |

### 12. `StaffProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/staff/profile-reviews` | JWT: STAFF, ADMIN | query: `status`, `q`, `classCode`, `page`, `size` | Lấy danh sách hồ sơ năng lực duyệt |
| `GET` | `/api/v1/staff/profiles/{userId}/preview` | JWT: STAFF, ADMIN | — | Xem trước hồ sơ năng lực |
| `PUT` | `/api/v1/staff/profiles/{userId}/self-declared` | JWT: STAFF, ADMIN | JSON body | Chỉnh sửa tự đánh giá declared |
| `POST` | `/api/v1/staff/profiles/{userId}/approve` | JWT: STAFF, ADMIN | — | Phê duyệt Cán bộ hồ sơ năng lực |
| `POST` | `/api/v1/staff/profiles/{userId}/reject` | JWT: STAFF, ADMIN | JSON body | Từ chối Cán bộ hồ sơ năng lực |

### 13. `StaffSyncController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/staff/sync/{userId}` / `/staff/sync/{userId}` | JWT: STAFF, ADMIN | — | Đồng bộ ứng viên |
| `POST` | `/api/v1/staff/sync/trigger-nightly` / `/staff/sync/trigger-nightly` | JWT: STAFF, ADMIN | — | Kích hoạt nightly đồng bộ |
| `GET` | `/api/v1/staff/sync-runs` / `/staff/sync-runs` | JWT: STAFF, ADMIN | query: `status`, `userId`, `page`, `size` | Lấy đồng bộ lượt chạy |
| `GET` | `/api/v1/staff/external-records` / `/staff/external-records` | JWT: STAFF, ADMIN | query: `userId`, `source` | Lấy nguồn ngoài bản ghi |
| `PUT` | `/api/v1/staff/external-records/{id}/override` / `/staff/external-records/{id}/override` | JWT: STAFF, ADMIN | JSON body | Cập nhật chỉnh sửa tay field |

### 14. `InternalCandidateSearchController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/public-candidates` | `X-Internal-Service-Token` (Internal) | query: `skillCodes`, `page`, `size` | Tìm kiếm ứng viên search (nội bộ) |
| `POST` | `/api/v1/profiles/internal/batch-public-candidates` | `X-Internal-Service-Token` (Internal) | JSON body | Xử lý hàng loạt theo người dùng danh sách ID (nội bộ) |
| `POST` | `/api/v1/profiles/internal/batch-candidate-names` | `X-Internal-Service-Token` (Internal) | JSON body | Xử lý hàng loạt ứng viên names (nội bộ) |

### 15. `InternalSkillScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/public-user-ids` | `X-Internal-Service-Token` (Internal) | — | Lấy công khai người dùng danh sách ID (nội bộ) |
| `POST` | `/api/v1/profiles/internal/batch-summary` | `X-Internal-Service-Token` (Internal) | JSON body | Lấy hàng loạt ứng viên summaries (nội bộ) |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8082/swagger-ui/index.html` *(tắt ở production)*.
