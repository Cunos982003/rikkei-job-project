# API Documentation — `evidence-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `evidence-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8083` (`http://evidence-service:8083` trong Docker network) |
| **Cơ sở dữ liệu** | `evidence_db` |
| **Số Controller / Endpoint** | `3` controller · `25` endpoint |
| **Trách nhiệm chính** | Báo sai bằng chứng, tố cáo vi phạm, khiếu nại thực tập sinh IOC & lịch sử xử lý |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `EvidenceReportController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/reports` | JWT Bearer | JSON body | Create Evidence Report |
| `GET` | `/reports/me` | JWT Bearer | query: `page`, `size` | List My Evidence Reports |
| `GET` | `/reports` | JWT Bearer | query: `status`, `userId`, `page`, `size` | List Evidence Reports |
| `POST` | `/reports/{id}/resolve` | JWT Bearer | JSON body | Resolve Evidence Report |
| `POST` | `/reports/{id}/reject` | JWT Bearer | JSON body | Reject Evidence Report |
| `GET` | `/reports/mentors` | JWT Bearer | query: `q` | List Available Mentors |
| `POST` | `/reports/{id}/forward-mentor` | JWT Bearer | JSON body | Forward To Mentor |
| `GET` | `/reports/mentor` | JWT Bearer | query: `status`, `page`, `size` | List Mentor Evidence Reports |
| `POST` | `/reports/{id}/mentor-resolve` | JWT Bearer | JSON body | Mentor Resolve Evidence Report |
| `POST` | `/reports/{id}/mentor-reject` | JWT Bearer | JSON body | Mentor Reject Evidence Report |
| `POST` | `/violations` | JWT Bearer | JSON body | Create Violation Report |
| `GET` | `/violations` | JWT Bearer | query: `status`, `targetType`, `page`, `size` | List Violation Reports |
| `POST` | `/violations/{id}/resolve` | JWT Bearer | JSON body | Resolve Violation Report |
| `POST` | `/violations/{id}/dismiss` | JWT Bearer | JSON body | Dismiss Violation Report |

### 2. `InternComplaintController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/hr/intern-complaints` | JWT: HR (hoặc STAFF/ADMIN) | JSON body | Create Complaint |
| `GET` | `/api/v1/hr/intern-complaints` | JWT: HR (hoặc STAFF/ADMIN) | query: `status`, `jobId` | List Hr Complaints |
| `GET` | `/api/v1/staff/intern-complaints` | JWT: STAFF, ADMIN | query: `status`, `companyId`, `jobId` | List Staff Complaints |
| `POST` | `/api/v1/staff/intern-complaints/{id}/review` | JWT: STAFF, ADMIN | JSON body | Staff Review Step1 |
| `POST` | `/api/v1/staff/intern-complaints/{id}/resolution-decision` | JWT: STAFF, ADMIN | JSON body | Staff Resolution Decision |
| `POST` | `/api/v1/staff/intern-complaints/{id}/retry-execution` | JWT: STAFF, ADMIN | — | Retry Execution |
| `GET` | `/api/v1/mentor/intern-complaints` | JWT: MENTOR (hoặc STAFF/ADMIN) | query: `status` | List Mentor Complaints |
| `POST` | `/api/v1/mentor/intern-complaints/{id}/propose-resolution` | JWT: MENTOR (hoặc STAFF/ADMIN) | JSON body | Mentor Propose Resolution |
| `POST` | `/api/v1/intern-complaints/{id}/cancel` | JWT Bearer | JSON body | Cancel Complaint |
| `GET` | `/api/v1/intern-complaints/{id}` | JWT Bearer | — | Get Detail |

### 3. `InternalEvidenceErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/profiles/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Erase User Evidence Data |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8083/swagger-ui/index.html` *(tắt ở production)*.
