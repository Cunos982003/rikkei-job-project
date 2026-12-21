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
| `POST` | `/reports` | JWT Bearer | JSON body | Tạo mới bằng chứng báo cáo |
| `GET` | `/reports/me` | JWT Bearer | query: `page`, `size` | Lấy danh sách bằng chứng báo cáo của tôi |
| `GET` | `/reports` | JWT Bearer | query: `status`, `userId`, `page`, `size` | Lấy danh sách bằng chứng báo cáo |
| `POST` | `/reports/{id}/resolve` | JWT Bearer | JSON body | Xử lý bằng chứng báo cáo |
| `POST` | `/reports/{id}/reject` | JWT Bearer | JSON body | Từ chối bằng chứng báo cáo |
| `GET` | `/reports/mentors` | JWT Bearer | query: `q` | Lấy danh sách khả dụng Mentor |
| `POST` | `/reports/{id}/forward-mentor` | JWT Bearer | JSON body | Tạo mới / gửi forward tới Mentor |
| `GET` | `/reports/mentor` | JWT Bearer | query: `status`, `page`, `size` | Lấy danh sách Mentor bằng chứng báo cáo |
| `POST` | `/reports/{id}/mentor-resolve` | JWT Bearer | JSON body | Tạo mới / gửi Mentor resolve bằng chứng báo cáo |
| `POST` | `/reports/{id}/mentor-reject` | JWT Bearer | JSON body | Tạo mới / gửi Mentor từ chối bằng chứng báo cáo |
| `POST` | `/violations` | JWT Bearer | JSON body | Tạo mới vi phạm báo cáo |
| `GET` | `/violations` | JWT Bearer | query: `status`, `targetType`, `page`, `size` | Lấy danh sách vi phạm báo cáo |
| `POST` | `/violations/{id}/resolve` | JWT Bearer | JSON body | Xử lý vi phạm báo cáo |
| `POST` | `/violations/{id}/dismiss` | JWT Bearer | JSON body | Tạo mới / gửi dismiss vi phạm báo cáo |

### 2. `InternComplaintController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/hr/intern-complaints` | JWT: HR (hoặc STAFF/ADMIN) | JSON body | Tạo mới khiếu nại |
| `GET` | `/api/v1/hr/intern-complaints` | JWT: HR (hoặc STAFF/ADMIN) | query: `status`, `jobId`, `page`, `size` | Lấy danh sách HR khiếu nại (phân trang `PageData`) |
| `GET` | `/api/v1/staff/intern-complaints` | JWT: STAFF, ADMIN | query: `status`, `companyId`, `jobId`, `page`, `size` | Lấy danh sách Cán bộ khiếu nại (phân trang `PageData`) |
| `POST` | `/api/v1/staff/intern-complaints/{id}/review` | JWT: STAFF, ADMIN | JSON body | Tạo mới / gửi Cán bộ duyệt step1 |
| `POST` | `/api/v1/staff/intern-complaints/{id}/resolution-decision` | JWT: STAFF, ADMIN | JSON body | Tạo mới / gửi Cán bộ resolution decision |
| `POST` | `/api/v1/staff/intern-complaints/{id}/retry-execution` | JWT: STAFF, ADMIN | — | Tạo mới / gửi retry execution |
| `GET` | `/api/v1/mentor/intern-complaints` | JWT: MENTOR (hoặc STAFF/ADMIN) | query: `status`, `page`, `size` | Lấy danh sách Mentor khiếu nại (phân trang `PageData`) |
| `POST` | `/api/v1/mentor/intern-complaints/{id}/propose-resolution` | JWT: MENTOR (hoặc STAFF/ADMIN) | JSON body | Tạo mới / gửi Mentor propose resolution |
| `POST` | `/api/v1/intern-complaints/{id}/cancel` | JWT Bearer | JSON body | Hủy khiếu nại |
| `GET` | `/api/v1/intern-complaints/{id}` | JWT Bearer | — | Lấy chi tiết |

### 3. `InternalEvidenceErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/profiles/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa erase người dùng bằng chứng dữ liệu (nội bộ) |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8083/swagger-ui/index.html` *(tắt ở production)*.
