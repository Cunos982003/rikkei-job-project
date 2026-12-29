# Đặc Tả API Gateway (API Gateway Specification)

Tài liệu này mô tả chi tiết cấu hình định tuyến, chuỗi filter bảo mật, giới hạn tần suất (Rate Limiting), CORS và xử lý header của **`api-gateway`** (`backend/api-gateway`, cổng `8080`, Spring Cloud Gateway MVC).

---

## 1. Chuỗi Filter xử lý Request

Mọi HTTP request đi qua `api-gateway` đều lần lượt đi qua chuỗi filter trong package `com.example.apigateway.security`:

```mermaid
flowchart LR
    REQ["Client / Nginx"] --> TR["TraceCorrelationFilter\n(traceId / spanId)"]
    TR --> MAINT["MaintenanceModeFilter\n(chặn khi hệ thống bảo trì)"]
    MAINT --> RL["RateLimitFilter\n(Redis: IP & User)"]
    RL --> JWT["JwtAuthenticationFilter\n(xác thực HS256 JWT)"]
    JWT --> ID["IdentityHeaderFilter\n(ghi đè X-User-Id / X-User-Role)"]
    ID --> ROUTE["Spring Cloud Gateway MVC\n(Routing + Strip CORS downstream)"]
    ROUTE --> SVC["Target Microservice"]
```

1. **`TraceCorrelationFilter` & `TraceContextFilter`**: gắn `traceId`, `spanId` vào MDC log JSON và truyền sang downstream.
2. **`MaintenanceModeFilter`**: kiểm tra cờ bảo trì hệ thống (từ cấu hình `auth-service` / Redis) và trả `503 Service Unavailable` cho người dùng thường khi bật chế độ bảo trì (cho phép `ADMIN` và endpoint health/auth).
3. **`RateLimitFilter`**: áp dụng giới hạn tần suất dựa trên Redis theo IP thực (lấy qua `server.forward-headers-strategy: native` + `internal-proxies`) và theo tài khoản người dùng.
4. **`JwtAuthenticationFilter`**: xác thực chữ ký và thời hạn JWT `HS256` bằng `JWT_SECRET`, bỏ qua các route công khai (đăng nhập, SSO exchange, quên/đặt lại mật khẩu, actuator health).
5. **`IdentityHeaderFilter`**: **xóa bỏ hoàn toàn** `X-User-Id` / `X-User-Role` do client tự gửi và **ghi đè** bằng giá trị trích xuất từ JWT đã xác minh.

---

## 2. Bảng định tuyến (Routing Table)

Nguồn chuẩn: [backend/api-gateway/src/main/resources/application.yaml](../../backend/api-gateway/src/main/resources/application.yaml).

### 2.1. Route trực tiếp theo miền nghiệp vụ

| Route ID | Đường dẫn (Predicates) | Service đích | Bộ lọc đặc biệt |
|---|---|---|---|
| `auth` | `/api/v1/auth/**`, `/auth/**`, `/api/v1/admin/users/**`, `/api/v1/admin/settings/**` | `auth-service :8081` | Strip CORS downstream |
| `profile` / `profile-admin` | `/api/v1/profiles/**`, `/api/v1/files/**`, `/api/v1/candidates/**`, `/api/v1/candidate-directory/**`, `/api/v1/staff/profile-reviews`, `/api/v1/staff/contact-requests/**`, `/api/v1/me/contact-requests/**`, `/api/v1/me/contact-access-logs`, `/api/v1/staff/sync/**`, `/me/**` | `profile-service :8082` | Strip CORS downstream |
| `assessment-profile-subresources` (`order: -1`) | `/api/v1/profiles/*/skills`, `/badges`, `/competency`, `/evaluations`, `/api/v1/profiles/me/self-skills` | `assessment-service :8084` | Ưu tiên cao hơn `profile` |
| `assessment-skills` | `/api/v1/skills/**`, `/api/v1/skill-catalog/**` | `assessment-service :8084` | `RewritePath /api/v1/skills -> /api/v1/skill-catalog` |
| `assessment` / `assessment-admin` / `assessment-self-assessment` | `/api/v1/evaluations/**`, `/api/v1/evaluation-templates/**`, `/api/v1/mentor/**`, `/api/v1/competency/**`, `/api/v1/me/self-assessments/**`, `/api/v1/admin/skills|score-weights|badges|evidences|change-logs/**` | `assessment-service :8084` | Strip CORS downstream |
| `evidence-admin-direct` | `/api/v1/evidence-disputes/**` | `evidence-service :8083` | `RewritePath -> /reports` |
| `evidence-violations-direct` | `/api/v1/admin/overrides/**` | `evidence-service :8083` | `RewritePath -> /violations` |
| `evidence-intern-complaints` (`order: -1`) | `/api/v1/{hr,staff,mentor}/intern-complaints/**`, `/api/v1/intern-complaints/**` | `evidence-service :8083` | Ưu tiên cao hơn `job`/`assessment` |
| `job` / `job-internal-proposals` | `/api/v1/companies/**`, `/api/v1/jobs/**`, `/api/v1/staff/jobs/**`, `/api/v1/candidate/saved-jobs/**`, `/api/v1/*/internal-proposals/**`, `/api/v1/staff/intern-restrictions/**` | `job-service :8085` | Strip CORS downstream |
| `recruitment` / `recruitment-board` (`order: -1`) / `recruitment-admin-dashboard` | `/api/v1/jobs/*/board`, `/api/v1/jobs/*/recruit|apply`, `/api/v1/recruitments/**`, `/api/v1/applications/**`, `/api/v1/interviews/**`, `/api/v1/me/offers/**`, `/api/v1/staff/internship-batches|placements/**`, `/api/v1/hr/jobs/*/applicants`, `/api/v1/admin/dashboard/**` | `recruitment-service :8086` | `recruitment-board` ưu tiên cao hơn `job`; `POST /api/v1/evaluate/exchange` rewrite về `/evaluate/exchange` (chặn external `/internal/**` và `actuator/**`) |
| `notification-direct` | `/api/v1/notifications/**`, `/api/v1/admin/announcements/**`, `/api/v1/admin/email-templates/**` | `notification-service :8087` | Strip CORS downstream |
| `audit-admin-direct` | `/api/v1/admin/audit-logs/**` | `audit-service :8088` | `RewritePath -> /logs` |
| `learning` (`order: -1`) | `/api/v1/learning/**` *(gồm `/api/v1/learning/mentor/candidates/*/learning-path`)*, `/api/v1/staff/upskilling/**`, `/api/v1/me/target`, `/gap-analysis`, `/course-suggestions`, `/enrollments/**`, `/learning-path/**` | `learning-service :8089` | Ưu tiên cao hơn `profile` (`/me/**`) |
| `ai-*` | `/ai-career/**` (`StripPrefix=1`), `/api/v1/me/conversations/**`, `/me/job-recommendations/**`, `/me/interview-practices/**`, `/api/v1/cvs/*/ai-write`, `/ai-drafts/**`, `/api/v1/admin/ai-config|ai-logs|ai-usage/**` | `ai_career_service :8090` | Strip CORS downstream |

### 2.2. Route theo tiền tố service (`/api/services/{service}/**`)
- Hỗ trợ gọi tường minh tới từng service (`auth`, `profile`, `evidence`, `assessment`, `job`, `recruitment`, `notification`, `audit`, `learning`, `ai`) với `StripPrefix=3`.

---

## 3. Rate Limiting (Redis)

| Tham số cấu hình | Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---:|---|
| Giới hạn chung | `GATEWAY_RATE_LIMIT_PER_MINUTE` | `300` req/phút | Giới hạn tổng thể cho API thông thường theo IP/user |
| Giới hạn endpoint Auth | `GATEWAY_AUTH_RATE_LIMIT_PER_MINUTE` | `20` req/phút | Chống brute-force đăng nhập / quên mật khẩu |
| Fallback Auth khi Redis lỗi | `GATEWAY_AUTH_FALLBACK_RATE_LIMIT_PER_MINUTE` | `10` req/phút | Giới hạn cục bộ cho endpoint Auth khi mất kết nối Redis |
| Hành vi khi Redis lỗi | `GATEWAY_RATE_LIMIT_FAIL_OPEN` | `true` | Cho qua API thường khi Redis gián đoạn tạm thời (vẫn giữ fallback cho Auth) |

- Khi vượt ngưỡng, Gateway trả **`429 Too Many Requests`** kèm thông điệp tiếng Việt theo chuẩn `ApiResponse`.

---

## 4. Chính sách CORS & Proxy Headers

- **CORS tập trung duy nhất tại Gateway**: Mọi route đều gắn `RemoveResponseHeader=Access-Control-Allow-*` để tránh header CORS bị lặp 2 lần từ downstream service.
- Danh sách origin hợp lệ cấu hình qua `GATEWAY_ALLOWED_ORIGINS` (mặc định local: `http://localhost:5173`; production: domain thật của hệ thống).
- Tin cậy `X-Forwarded-For` / `X-Forwarded-Proto` chỉ từ `GATEWAY_INTERNAL_PROXIES` (dải loopback và mạng nội bộ RFC 1918 của Docker/Nginx).
- **Lọc header bảo mật (`IdentityHeaderFilter`)**:
  - Xóa và ghi đè `X-User-Id`, `X-User-Role`, `X-Company-Id`, `X-User-Email` từ JWT đã xác thực.
  - Luôn strip `X-Internal-Service-Token` từ request bên ngoài.
  - Chỉ cho phép forward `X-Service-Key` duy nhất trên route `POST /integrations/pm/evaluation-links` (phục vụ hệ thống PM tích hợp); strip `X-Service-Key` trên toàn bộ route còn lại.
- **Xử lý lỗi kết nối downstream & SSE (`GatewayHttpClientConfig`, `GatewayDownstreamExceptionResolver`)**:
  - Ép HTTP/1.1 (`HttpClient.Version.HTTP_1_1`) cho kết nối nội bộ qua `JdkClientHttpRequestFactory`, giữ timeout đọc dài (`35m`) cho SSE `/api/v1/notifications/stream` và stream tệp/recording.
  - Khi downstream tạm thời chưa sẵn sàng hoặc đóng socket (`ResourceAccessException`, `ClosedChannelException`, `ConnectException`, `HttpTimeoutException`), `GatewayDownstreamExceptionResolver` ghi log ngắn gọn mức `WARN` và trả JSON `503 Service Unavailable` theo chuẩn `GatewayError` (hoặc đóng sạch nếu response đã commit) thay vì để `DispatcherServlet` xả stacktrace `ERROR`.
- **Upload multipart & đồng bộ Dev/Prod Nginx**:
  - `api-gateway` cấu hình đồng bộ `spring.servlet.multipart.max-file-size: 200MB`, `max-request-size: 250MB`, `server.tomcat.max-swallow-size: -1` (khớp Nginx `250m` cho recording phỏng vấn).
  - `infra/docker/frontend.conf` (dev) đã bổ sung proxy SSE `/api/v1/notifications/stream` (`proxy_buffering off`, timeout `3600s`) và `/uploads/` sang `job-service:8085` khớp với `frontend.prod.conf`.
