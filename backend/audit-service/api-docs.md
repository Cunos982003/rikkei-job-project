# API Documentation — `audit-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `audit-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8088` (`http://audit-service:8088` trong Docker network) |
| **Cơ sở dữ liệu** | `audit_db` |
| **Số Controller / Endpoint** | `2` controller · `5` endpoint |
| **Trách nhiệm chính** | Nhật ký kiểm toán bất biến (audit_logs, edit_history, append-only) và truy vấn cho STAFF/ADMIN |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AuditLogController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/events` / `/internal/audit-logs` | `X-Internal-Service-Token` (Internal) | JSON body | Ghi nhận event |
| `GET` | `/logs/summary` | JWT Bearer | — | Lấy tổng hợp |
| `GET` | `/logs` | JWT Bearer | query: `actorType`, `actorId`, `action`, `targetType`, `targetId`... | Lấy nhật ký |
| `GET` | `/logs/export` | JWT Bearer | query: `format`, `actorType`, `actorId`, `action`, `targetType`... | Xuất nhật ký |

### 2. `InternalAuditErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/audit/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa cache danh tính kiểm toán của người dùng theo GDPR, giữ nguyên bản ghi audit bất biến (nội bộ, idempotent) |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8088/swagger-ui/index.html` *(tắt ở production)*.
