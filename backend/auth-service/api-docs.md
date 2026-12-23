# API Documentation — `auth-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `auth-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8081` (`http://auth-service:8081` trong Docker network) |
| **Cơ sở dữ liệu** | `auth_db` |
| **Số Controller / Endpoint** | `5` controller · `40` endpoint |
| **Trách nhiệm chính** | SSO ticket (60s), đăng nhập HR/nội bộ, quản lý tài khoản, phát hành JWT HS256, tra cứu lmsUserId nội bộ |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AuthController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/auth/sso` / `/auth/sso` | Public | JSON body | Tạo mới / gửi SSO login |
| `POST` | `/api/v1/auth/login` / `/api/v1/auth/hr/login` | Public | JSON body | Tạo mới / gửi HR login |
| `POST` | `/api/v1/auth/forgot-password` / `/auth/forgot-password` | Public | JSON body | Yêu cầu đặt lại mật khẩu |
| `POST` | `/api/v1/auth/change-password` / `/auth/change-password` | JWT Bearer | JSON body | Thay đổi mật khẩu |
| `POST` | `/api/v1/auth/first-time-password` / `/auth/first-time-password` | JWT Bearer | JSON body | Tạo mới / gửi first time mật khẩu |
| `POST` | `/api/v1/auth/refresh` / `/auth/refresh` | Public | — | Làm mới phiên |
| `POST` | `/api/v1/auth/logout` / `/auth/logout` | JWT Bearer | — | Đăng xuất xác thực |
| `POST` | `/api/v1/auth/reset-password` / `/auth/reset-password` | Public | JSON body | Đặt lại mật khẩu |
| `GET` | `/api/v1/auth/me` / `/auth/me` | JWT Bearer | — | Lấy hiện tại người dùng |

### 2. `HrAccountAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/auth/internal/hr-accounts` | `X-Internal-Service-Token` (Internal) | JSON body | Tạo mới HR tài khoản |
| `POST` | `/api/v1/auth/internal/hr-accounts/{id}/lock` | `X-Internal-Service-Token` (Internal) | JSON body | Khóa HR tài khoản |
| `POST` | `/api/v1/auth/internal/hr-accounts/{id}/unlock` | `X-Internal-Service-Token` (Internal) | — | Mở khóa HR tài khoản |
| `DELETE` | `/api/v1/auth/internal/hr-accounts/{id}` | `X-Internal-Service-Token` (Internal) | — | Xóa HR tài khoản |
| `GET` | `/api/v1/auth/internal/hr-accounts` | `X-Internal-Service-Token` (Internal) | query: `companyId` | Lấy danh sách tài khoản HR theo doanh nghiệp |
| `GET` | `/api/v1/auth/internal/hr-accounts/{id}` | `X-Internal-Service-Token` (Internal) | — | Lấy chi tiết tài khoản HR theo ID |
| `GET` | `/api/v1/auth/internal/hr-accounts/count` | `X-Internal-Service-Token` (Internal) | query: `companyIds` | Lấy thông tin has any vai trò |

### 3. `InternalUserLookupController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/auth/internal/settings/{key}` | `X-Internal-Service-Token` (Internal) | — | Lấy cấu hình hệ thống theo khóa (nội bộ) |
| `GET` | `/api/v1/auth/internal/users/stats` | `X-Internal-Service-Token` (Internal) | — | Lấy người dùng thống kê |
| `GET` | `/api/v1/auth/internal/users/{userId:[0-9a-fA-F-]{36}}` | `X-Internal-Service-Token` (Internal) | — | Lấy người dùng theo ID |
| `POST` | `/api/v1/auth/internal/users/batch` | `X-Internal-Service-Token` (Internal) | JSON body (`UUID[]`, tối đa 200) | Lấy danh sách người dùng theo danh sách ID |
| `GET` | `/api/v1/auth/internal/users/by-email` | `X-Internal-Service-Token` (Internal) | query: `email` | Lấy người dùng theo email |
| `GET` | `/api/v1/auth/internal/users/mentors` | `X-Internal-Service-Token` (Internal) | query: `q` | Lấy danh sách Mentor |
| `GET` | `/api/v1/auth/internal/users/admins` | `X-Internal-Service-Token` (Internal) | — | Lấy danh sách đang hoạt động Quản trị viên danh sách ID |
| `GET` | `/api/v1/auth/internal/users/reviewers` | `X-Internal-Service-Token` (Internal) | — | Lấy danh sách đang hoạt động Quản trị viên danh sách ID |
| `GET` | `/api/v1/auth/internal/users/by-lms-id` | `X-Internal-Service-Token` (Internal) | query: `lmsUserId` | Lấy danh sách đang hoạt động reviewer danh sách ID |
| `POST` | `/api/v1/auth/internal/users/mentor-session` | `X-Internal-Service-Token` (Internal) | JSON body | Cấp Mentor phiên |
| `GET` | `/api/v1/auth/internal/user-counts-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Lấy người dùng counts theo vai trò |
| `GET` | `/api/v1/auth/internal/user-ids-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Lấy người dùng danh sách ID theo vai trò |
| `POST` | `/api/v1/auth/internal/users/{id}/lock` | `X-Internal-Service-Token` (Internal) | JSON body | Khóa người dùng nội bộ |
| `GET` | `/api/v1/auth/internal/active-users-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Lấy đang hoạt động người dùng theo vai trò |
| `DELETE` | `/api/v1/auth/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa và ẩn danh tài khoản, thu hồi JWT/Redis theo GDPR (nội bộ, idempotent) |

### 4. `SystemSettingAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/settings` | JWT: ADMIN | — | Lấy danh sách cấu hình hệ thống |
| `PUT` | `/api/v1/admin/settings/{key}` | JWT: ADMIN | JSON body | Lấy danh sách cấu hình hệ thống |

### 5. `UserAccountAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/users/summary` | JWT: ADMIN | — | Lấy tổng hợp |
| `GET` | `/api/v1/admin/users` | JWT: ADMIN | query: `role`, `status`, `q`, `page`, `size` | Lấy tổng hợp |
| `GET` | `/api/v1/admin/users/{id}/login-history` | JWT: ADMIN | — | Lấy login lịch sử |
| `POST` | `/api/v1/admin/users` | JWT: ADMIN | JSON body | Lấy login lịch sử |
| `PATCH` | `/api/v1/admin/users/{id}/lock` | JWT: ADMIN | JSON body | Khóa người dùng |
| `PATCH` | `/api/v1/admin/users/{id}/unlock` | JWT: ADMIN | — | Mở khóa người dùng |
| `POST` | `/api/v1/admin/users/{id}/reset-password` | JWT: ADMIN | — | Đặt lại mật khẩu |
| `PATCH` | `/api/v1/admin/users/{id}/role` | JWT: ADMIN | JSON body | Thay đổi vai trò |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8081/swagger-ui/index.html` *(tắt ở production)*.
