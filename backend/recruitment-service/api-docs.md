# API Documentation — `recruitment-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `recruitment-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8086` (`http://recruitment-service:8086` trong Docker network) |
| **Cơ sở dữ liệu** | `recruitment_db` |
| **Số Controller / Endpoint** | `13` controller · `67` endpoint |
| **Trách nhiệm chính** | Đơn ứng tuyển (@Version), phỏng vấn nhiều vòng, WebRTC signaling + recording, Offer, đợt IOC, link đánh giá, Admin Dashboard |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `BoardController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/jobs/{id}/board` | JWT: ADMIN, HR, STAFF | — | Get Board |

### 2. `EvaluationLinkController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/integrations/pm/evaluation-links` | JWT Bearer | JSON body | Create Evaluation Link |
| `GET` | `/evaluate/{token}` | JWT Bearer | — | Resolve Evaluation Link |

### 3. `HrApplicationSummaryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/hr/applications/summary` | JWT: HR | — | Has Role |

### 4. `HrJobApplicantsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/hr/jobs/{jobId}/applicants` | JWT: ADMIN, HR, STAFF | query: `keyword`, `workPhase`, `status`, `page`, `size` | Has Any Role |

### 5. `InternalIocEnrollmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/recruitments/internal/ioc-enroll` | `X-Internal-Service-Token` (Internal) | JSON body | Bulk Enroll Ioc |
| `POST` | `/api/v1/recruitments/internal/ioc-unenroll` | `X-Internal-Service-Token` (Internal) | JSON body | Unenroll Ioc |
| `GET` | `/api/v1/recruitments/internal/candidates/{userId}/placements` | `X-Internal-Service-Token` (Internal) | — | Get Candidate Placements |
| `GET` | `/api/v1/recruitments/internal/ioc-batches` | `X-Internal-Service-Token` (Internal) | query: `includeClosed` | Get Ioc Batches |
| `GET` | `/api/v1/recruitments/internal/candidates/{userId}/active-internship` | `X-Internal-Service-Token` (Internal) | — | Get Candidate Active Internship |
| `POST` | `/api/v1/recruitments/internal/candidates/active-internships/check` | `X-Internal-Service-Token` (Internal) | JSON body | Check Candidates Active Internships |

### 6. `InternalMentorRoundController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitment/internal/mentor-rounds` | `X-Internal-Service-Token` (Internal) | query: `email` | Get Mentor Interview Rounds |

### 7. `InternalRecruitmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitment/applications/check` | `X-Internal-Service-Token` (Internal) | query: `companyId`, `userId` | Has Active Application |

### 8. `InternshipPlacementController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/staff/internship-batches` | JWT: ADMIN, STAFF | — | Has Any Role |
| `POST` | `/api/v1/staff/internship-batches` | JWT: ADMIN, STAFF | JSON body | Has Any Role |
| `PUT` | `/api/v1/staff/internship-batches/{id}` | JWT: ADMIN, STAFF | JSON body | Has Any Role |
| `PATCH` | `/api/v1/staff/internship-batches/{id}/status` | JWT: ADMIN, STAFF | JSON body | Has Any Role |
| `GET` | `/api/v1/staff/internship-demands` | JWT: ADMIN, STAFF | — | Has Any Role |
| `GET` | `/api/v1/staff/internship-placements/history` | JWT: ADMIN, STAFF | — | Has Any Role |
| `POST` | `/api/v1/staff/internship-placements` | JWT: ADMIN, STAFF | JSON body | Has Any Role |
| `POST` | `/api/v1/staff/internship-placements/{id}/cancel` | JWT: ADMIN, STAFF | — | Has Any Role |
| `POST` | `/api/v1/staff/internship-placements/{id}/complete` | JWT: ADMIN, STAFF | — | Has Any Role |
| `GET` | `/api/v1/companies/me/interns` | JWT: ADMIN, STAFF | — | Has Role |
| `GET` | `/api/v1/companies/me/interns/{userId}` | JWT: HR | — | Has Role |
| `GET` | `/api/v1/me/active-internship` | JWT: HR | — | Has Role |
| `POST` | `/api/v1/recruitments/candidates/active-internships/check` | JWT: ADMIN, HR, MENTOR, STAFF | JSON body | Has Any Role |

### 9. `InterviewScheduleController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/rounds/{roundId}/slots` | JWT Bearer | JSON body | Propose Slots |
| `GET` | `/api/v1/rounds/{roundId}/slots` | JWT Bearer | — | List Round Slots |
| `POST` | `/api/v1/rounds/{roundId}/reschedule` | JWT Bearer | JSON body | Reschedule |
| `GET` | `/api/v1/me/interviews` | JWT Bearer | — | List My Interviews |
| `POST` | `/api/v1/me/interviews/{roundId}/pick` | JWT Bearer | JSON body | Pick Slot |
| `GET` | `/api/v1/companies/me/interviews` | JWT Bearer | — | List Company Interviews |
| `GET` | `/api/v1/companies/me/interview-invitations` | JWT Bearer | query: `status`, `q` | List Company Interview Invitations |
| `GET` | `/api/v1/interviews/{scheduleId}/room-access` | JWT Bearer | — | Get Room Access |
| `POST` | `/api/v1/interviews/{scheduleId}/complete` | JWT Bearer | — | Complete Interview |
| `GET` | `/api/v1/companies/me/interview-history` | JWT Bearer | query: `result`, `q` | List Company Interview History |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings` | JWT Bearer | — | List Recordings |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings/stream-token` | JWT Bearer | — | Issue Recording Stream Token |
| `GET` | `/api/v1/interviews/{scheduleId}/recordings/status` | JWT Bearer | — | Get Recording Status |
| `POST` | `/api/v1/interviews/{scheduleId}/recordings/segments` | JWT Bearer | multipart/form-data; query: `segmentIndex`, `file` | Upload Recording Segment |
| `POST` | `/api/v1/interviews/{scheduleId}/recordings/finalize` | JWT Bearer | query: `durationSeconds` | Finalize Recording |
| `GET` | `/api/v1/interviews/{scheduleId}/recording` | JWT Bearer | query: `download`, `streamToken`, `recordingId` | Stream Recording |
| `POST` | `/api/v1/interviews/confirmation` | JWT Bearer | JSON body | Confirm Attendance |

### 10. `OfferController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1` | JWT Bearer | JSON body | Send Offer |
| `POST` | `/api/v1` | JWT Bearer | — | Confirm Onboard |
| `GET` | `/api/v1/hr/applications` / `/api/v1/applications` | JWT: HR (hoặc STAFF/ADMIN) | query: `jobId`, `status` | List For Hr |
| `GET` | `/api/v1/me/offers` | JWT Bearer | — | List My Offers |
| `GET` | `/api/v1/me/offers/{id}` | JWT Bearer | — | Get My Offer |
| `POST` | `/api/v1/me/offers/{id}/accept` | JWT Bearer | — | Accept Offer |
| `POST` | `/api/v1/me/offers/{id}/decline` | JWT Bearer | JSON body | Decline Offer |
| `GET` | `/api/v1/me/employment-records` | JWT Bearer | — | List My Employment Records |

### 11. `RecruitmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1` | JWT Bearer | JSON body | Recruit |
| `GET` | `/api/v1/me/recruitments` | JWT Bearer | query: `status` | List |
| `GET` | `/api/v1/me/recruitments/{id}` | JWT Bearer | — | Get |
| `GET` | `/api/v1` | JWT Bearer | — | Get For Review |
| `POST` | `/api/v1` | JWT Bearer | JSON body | Transition |
| `POST` | `/api/v1` | JWT Bearer | JSON body | Create Round |
| `PUT` | `/api/v1` | JWT Bearer | JSON body | Update Round |
| `DELETE` | `/api/v1` | JWT Bearer | — | Delete Round |
| `GET` | `/api/v1/staff/recruitments` / `/api/v1/staff/applications` | JWT: STAFF, ADMIN | query: `companyId`, `jobId`, `status` | List For Staff |
| `POST` | `/api/v1/me/recruitments/{id}/withdraw` | JWT Bearer | JSON body | Withdraw |
| `GET` | `/api/v1/recruitments/{id}/cv-snapshot` | JWT Bearer | — | Get Cv Snapshot |

### 12. Recruitment Reports (`RecruitmentReportController`)
*Báo cáo hiệu quả tuyển dụng & xuất Excel (UT-05)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/reports/recruitment` | JWT: ADMIN, HR, STAFF | query: `from`, `to`, `companyId`, `jobId`, `courseName` | Lấy báo cáo phễu tuyển dụng theo thời gian, công ty, JD và khoá học |
| `GET` | `/api/v1/reports/recruitment/export` | JWT: ADMIN, HR, STAFF | query: `from`, `to`, `companyId`, `jobId`, `courseName` | Xuất báo cáo tuyển dụng ra file Excel (.xlsx) |

### 13. `AdminDashboardController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/dashboard/summary` / `/admin/dashboard/summary` | JWT: ADMIN | — | Get Summary |
| `GET` | `/api/v1/admin/dashboard/trends` / `/admin/dashboard/trends` | JWT: ADMIN | query: `range` | Get Trends |
| `GET` | `/api/v1/admin/dashboard/alerts` / `/admin/dashboard/alerts` | JWT: ADMIN | — | Get Alerts |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8086/swagger-ui/index.html` *(tắt ở production)*.
