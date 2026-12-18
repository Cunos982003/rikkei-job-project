# API Documentation — `api-gateway`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `api-gateway` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8080` (`http://api-gateway:8080` trong Docker network) |
| **Cơ sở dữ liệu** | `Redis (rate limit)` |
| **Số Controller / Endpoint** | `1` controller · `3` endpoint |
| **Trách nhiệm chính** | Định tuyến tập trung, xác thực JWT HS256, rate limit Redis, CORS |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## 1. Kiến trúc định tuyến Gateway

`api-gateway` là điểm vào duy nhất (cổng `8080`), định tuyến toàn bộ request tới 10 backend service với chuỗi filter `TraceCorrelation → MaintenanceMode → RateLimit (Redis) → JwtAuthentication (HS256) → IdentityHeader` và xóa header CORS từ downstream.

Xem bảng routing đầy đủ, rate limit và chính sách CORS tại **[docs/specs/api-gateway-specification.md](../../docs/specs/api-gateway-specification.md)**.

---

## 2. Endpoint trực tiếp trên API Gateway

### 1. `MonitoringAuthController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/monitoring/session` | JWT Bearer | — | Tạo mới phiên |
| `DELETE` | `/api/v1/monitoring/session` | JWT Bearer | — | Xóa clear phiên |
| `GET` | `/api/v1/monitoring/auth-proxy` | JWT Bearer | — | Xác minh xác thực proxy |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8080/swagger-ui/index.html` *(tắt ở production)*.
