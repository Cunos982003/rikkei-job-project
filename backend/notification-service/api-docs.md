# API Documentation — `notification-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `notification-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8087` (`http://notification-service:8087` trong Docker network) |
| **Cơ sở dữ liệu** | `notification_db` |
| **Số Controller / Endpoint** | `5` controller · `22` endpoint |
| **Trách nhiệm chính** | Thông báo in-app (WebSocket + idempotency key), thông báo toàn hệ thống, mẫu email SMTP |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AdminAnnouncementController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/admin/announcements` / `/admin/announcements` | JWT: ADMIN | JSON body | Tạo mới thông báo hệ thống |
| `GET` | `/api/v1/admin/announcements` / `/admin/announcements` | JWT: ADMIN | query: `page`, `size` | Lấy tất cả thông báo hệ thống |
| `GET` | `/api/v1/admin/announcements/my` / `/admin/announcements/my` | JWT: ADMIN | query: `page`, `Authentication` | Lấy thông báo hệ thống của tôi |
| `GET` | `/api/v1/admin/announcements/preview-recipients` / `/admin/announcements/preview-recipients` | JWT: ADMIN | query: `roles` | Xem trước recipients theo vai trò |
| `GET` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}` | JWT: ADMIN | — | Lấy thông báo hệ thống theo ID |
| `GET` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}/preview-recipients` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}/preview-recipients` | JWT: ADMIN | — | Xem trước recipients |
| `POST` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}/send` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}/send` | JWT: ADMIN | — | Gửi thông báo hệ thống |

### 2. `AdminEmailTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/email-templates` / `/admin/email-templates` | JWT: ADMIN | — | Lấy tất cả mẫu |
| `GET` | `/api/v1/admin/email-templates/{code}` / `/admin/email-templates/{code}` | JWT: ADMIN | — | Lấy tất cả mẫu |
| `PUT` | `/api/v1/admin/email-templates/{code}` / `/admin/email-templates/{code}` | JWT: ADMIN | JSON body | Cập nhật mẫu |
| `POST` | `/api/v1/admin/email-templates/{code}/preview` / `/admin/email-templates/{code}/preview` | JWT: ADMIN | JSON body | Xem trước mẫu |
| `POST` | `/api/v1/admin/email-templates/{code}/reset` / `/admin/email-templates/{code}/reset` | JWT: ADMIN | — | Đặt lại mẫu |

### 3. `InternalEmailTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/notifications/internal/email-templates/{code}/render` | `X-Internal-Service-Token` (Internal) | JSON body | Tạo mới / gửi render mẫu |

### 4. `InternalNotificationErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/notifications/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa thông báo và đóng kết nối SSE của người dùng theo GDPR (nội bộ, idempotent) |

### 5. `NotificationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/notifications` / `/api/v1/notifications/me` | JWT Bearer | query: `unreadOnly`, `page`, `size` | Lấy thông báo của tôi |
| `GET` | `/api/v1/notifications/unread-count` | JWT Bearer | — | Lấy chưa đọc số lượng |
| `GET` | `/api/v1/notifications/stream` | JWT Bearer | — | Phát trực tiếp thông báo |
| `PUT` | `/api/v1/notifications/{id}/read` | JWT Bearer | — | Phát trực tiếp thông báo |
| `PUT` | `/api/v1/notifications/read-all` | JWT Bearer | — | Đánh dấu tất cả as đã đọc |
| `PUT` | `/api/v1/notifications/read-by-context` | JWT Bearer | JSON body | Đánh dấu as đã đọc theo context |
| `DELETE` | `/api/v1/notifications/{id}` | JWT Bearer | — | Xóa thông báo |
| `POST` | `/api/v1/notifications/internal/send` | `X-Internal-Service-Token` (Internal) | JSON body | Tạo mới thông báo (nội bộ) |
| `POST` | `/api/v1/notifications/internal/send-batch` | `X-Internal-Service-Token` (Internal) | JSON array (tối đa 200 phần tử) | Tạo mới hàng loạt thông báo (nội bộ, xử lý idempotency độc lập từng phần tử) |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8087/swagger-ui/index.html` *(tắt ở production)*.
