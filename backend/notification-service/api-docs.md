# API Documentation — `notification-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `notification-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8087` (`http://notification-service:8087` trong Docker network) |
| **Cơ sở dữ liệu** | `notification_db` |
| **Số Controller / Endpoint** | `4` controller · `21` endpoint |
| **Trách nhiệm chính** | Thông báo in-app (WebSocket + idempotency key), thông báo toàn hệ thống, mẫu email SMTP |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AdminAnnouncementController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/admin/announcements` / `/admin/announcements` | JWT: ADMIN | JSON body | Create Announcement |
| `GET` | `/api/v1/admin/announcements` / `/admin/announcements` | JWT: ADMIN | query: `page`, `size` | Get All Announcements |
| `GET` | `/api/v1/admin/announcements/my` / `/admin/announcements/my` | JWT: ADMIN | query: `page`, `Authentication` | Get My Announcements |
| `GET` | `/api/v1/admin/announcements/preview-recipients` / `/admin/announcements/preview-recipients` | JWT: ADMIN | query: `roles` | Preview Recipients By Roles |
| `GET` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}` | JWT: ADMIN | — | Get Announcement By Id |
| `GET` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}/preview-recipients` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}/preview-recipients` | JWT: ADMIN | — | Preview Recipients |
| `POST` | `/api/v1/admin/announcements/{id:[0-9a-fA-F-]{36}}/send` / `/admin/announcements/{id:[0-9a-fA-F-]{36}}/send` | JWT: ADMIN | — | Send Announcement |

### 2. `AdminEmailTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/email-templates` / `/admin/email-templates` | JWT: ADMIN | — | Get All Templates |
| `GET` | `/api/v1/admin/email-templates/{code}` / `/admin/email-templates/{code}` | JWT: ADMIN | — | Get Template |
| `PUT` | `/api/v1/admin/email-templates/{code}` / `/admin/email-templates/{code}` | JWT: ADMIN | JSON body | Update Template |
| `POST` | `/api/v1/admin/email-templates/{code}/preview` / `/admin/email-templates/{code}/preview` | JWT: ADMIN | JSON body | Preview Template |
| `POST` | `/api/v1/admin/email-templates/{code}/reset` / `/admin/email-templates/{code}/reset` | JWT: ADMIN | — | Reset Template |

### 3. `InternalEmailTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/notifications/internal/email-templates/{code}/render` | `X-Internal-Service-Token` (Internal) | JSON body | Render Template |

### 4. `NotificationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/notifications` / `/api/v1/notifications/me` | JWT Bearer | query: `unreadOnly`, `page`, `size` | Get My Notifications |
| `GET` | `/api/v1/notifications/unread-count` | JWT Bearer | — | Get Unread Count |
| `GET` | `/api/v1/notifications/stream` | JWT Bearer | — | Stream Notifications |
| `PUT` | `/api/v1/notifications/{id}/read` | JWT Bearer | — | Mark As Read |
| `PUT` | `/api/v1/notifications/read-all` | JWT Bearer | — | Mark All As Read |
| `PUT` | `/api/v1/notifications/read-by-context` | JWT Bearer | JSON body | Mark As Read By Context |
| `DELETE` | `/api/v1/notifications/{id}` | JWT Bearer | — | Delete Notification |
| `POST` | `/api/v1/notifications/internal/send` | `X-Internal-Service-Token` (Internal) | JSON body | Create Notification |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8087/swagger-ui/index.html` *(tắt ở production)*.
