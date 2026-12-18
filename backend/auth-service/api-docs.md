# API Documentation — `auth-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `auth-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8081` (`http://auth-service:8081` trong Docker network) |
| **Cơ sở dữ liệu** | `auth_db` |
| **Số Controller / Endpoint** | `5` controller · `37` endpoint |
| **Trách nhiệm chính** | SSO ticket (60s), đăng nhập HR/nội bộ, quản lý tài khoản, phát hành JWT HS256, tra cứu lmsUserId nội bộ |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AuthController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/auth/sso` / `/auth/sso` | Public | JSON body | Sso Login |
| `POST` | `/api/v1/auth/login` / `/api/v1/auth/hr/login` | Public | JSON body | Hr Login |
| `POST` | `/api/v1/auth/forgot-password` / `/auth/forgot-password` | Public | JSON body | Forgot Password |
| `POST` | `/api/v1/auth/change-password` / `/auth/change-password` | JWT Bearer | JSON body | Change Password |
| `POST` | `/api/v1/auth/first-time-password` / `/auth/first-time-password` | JWT Bearer | JSON body | First Time Password |
| `POST` | `/api/v1/auth/refresh` / `/auth/refresh` | Public | — | Refresh Session |
| `POST` | `/api/v1/auth/logout` / `/auth/logout` | JWT Bearer | — | Logout |
| `POST` | `/api/v1/auth/reset-password` / `/auth/reset-password` | Public | JSON body | Reset Password |
| `GET` | `/api/v1/auth/me` / `/auth/me` | JWT Bearer | — | Get Current User |

### 2. `HrAccountAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/auth/internal/hr-accounts` | `X-Internal-Service-Token` (Internal) | JSON body | Create Hr Account |
| `POST` | `/api/v1/auth/internal/hr-accounts/{id}/lock` | `X-Internal-Service-Token` (Internal) | JSON body | Lock Hr Account |
| `POST` | `/api/v1/auth/internal/hr-accounts/{id}/unlock` | `X-Internal-Service-Token` (Internal) | — | Unlock Hr Account |
| `DELETE` | `/api/v1/auth/internal/hr-accounts/{id}` | `X-Internal-Service-Token` (Internal) | — | Delete Hr Account |
| `GET` | `/api/v1/auth/internal/hr-accounts` | `X-Internal-Service-Token` (Internal) | query: `companyId` | Has Any Role |
| `GET` | `/api/v1/auth/internal/hr-accounts/count` | `X-Internal-Service-Token` (Internal) | query: `companyIds` | Has Any Role |

### 3. `InternalUserLookupController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/auth/internal/users/stats` | `X-Internal-Service-Token` (Internal) | — | Get User Stats |
| `GET` | `/api/v1/auth/internal/users/{userId:[0-9a-fA-F-]{36}}` | `X-Internal-Service-Token` (Internal) | — | Get User By Id |
| `GET` | `/api/v1/auth/internal/users/by-email` | `X-Internal-Service-Token` (Internal) | query: `email` | Get User By Email |
| `GET` | `/api/v1/auth/internal/users/mentors` | `X-Internal-Service-Token` (Internal) | query: `q` | List Mentors |
| `GET` | `/api/v1/auth/internal/users/admins` | `X-Internal-Service-Token` (Internal) | — | List Active Admin Ids |
| `GET` | `/api/v1/auth/internal/users/reviewers` | `X-Internal-Service-Token` (Internal) | — | List Active Reviewer Ids |
| `GET` | `/api/v1/auth/internal/users/by-lms-id` | `X-Internal-Service-Token` (Internal) | query: `lmsUserId` | Get User By Lms Id |
| `POST` | `/api/v1/auth/internal/users/mentor-session` | `X-Internal-Service-Token` (Internal) | JSON body | Issue Mentor Session |
| `GET` | `/api/v1/auth/internal/user-counts-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Get User Counts By Roles |
| `GET` | `/api/v1/auth/internal/user-ids-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Get User Ids By Roles |
| `POST` | `/api/v1/auth/internal/users/{id}/lock` | `X-Internal-Service-Token` (Internal) | JSON body | Lock User Internal |
| `GET` | `/api/v1/auth/internal/active-users-by-roles` | `X-Internal-Service-Token` (Internal) | query: `rolesParam` | Get Active Users By Roles |

### 4. `SystemSettingAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/settings` | JWT: ADMIN | — | List Settings |
| `PUT` | `/api/v1/admin/settings/{key}` | JWT: ADMIN | JSON body | Update Setting |

### 5. `UserAccountAdminController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/users/summary` | JWT: ADMIN | — | Get Summary |
| `GET` | `/api/v1/admin/users` | JWT: ADMIN | query: `role`, `status`, `q`, `page`, `size` | List Users |
| `GET` | `/api/v1/admin/users/{id}/login-history` | JWT: ADMIN | — | Get Login History |
| `POST` | `/api/v1/admin/users` | JWT: ADMIN | JSON body | Create Internal User |
| `PATCH` | `/api/v1/admin/users/{id}/lock` | JWT: ADMIN | JSON body | Lock User |
| `PATCH` | `/api/v1/admin/users/{id}/unlock` | JWT: ADMIN | — | Unlock User |
| `POST` | `/api/v1/admin/users/{id}/reset-password` | JWT: ADMIN | — | Reset Password |
| `PATCH` | `/api/v1/admin/users/{id}/role` | JWT: ADMIN | JSON body | Change Role |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8081/swagger-ui/index.html` *(tắt ở production)*.
