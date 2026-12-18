# API Documentation — `ai_career_service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `ai_career_service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8090` (`http://ai_career_service:8090` trong Docker network) |
| **Cơ sở dữ liệu** | `ai_db` |
| **Số Controller / Endpoint** | `7` controller · `28` endpoint |
| **Trách nhiệm chính** | Trợ lý nghề nghiệp AI: gợi ý việc làm, nháp CV, luyện phỏng vấn giả định theo JD, chat AI, che PII, quota ngày, cấu hình AI |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AICareerController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/me/job-recommendations` / `/api/v1/me/job-recommendations` | JWT Bearer | query: `diverse` | Get Recommendations |

### 2. `AIDraftController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/ai-drafts/quota` / `/api/v1/ai-drafts/quota` | JWT Bearer | — | Get Draft Quota |
| `POST` | `/` | JWT Bearer | JSON body | Create Draft |
| `POST` | `/` | JWT Bearer | — | Accept |
| `POST` | `/` | JWT Bearer | — | Discard |
| `GET` | `/` | JWT Bearer | — | Get History |

### 3. `AdminAiController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/admin/ai-config` / `/api/v1/admin/ai-config` | JWT: ADMIN | — | Get Config |
| `PUT` | `/admin/ai-config` / `/api/v1/admin/ai-config` | JWT: ADMIN | JSON body | Update Config |
| `GET` | `/admin/ai-logs` / `/api/v1/admin/ai-logs` | JWT: ADMIN | query: `feature`, `userId`, `status`, `from`, `to` | Get Logs |
| `GET` | `/admin/ai-usage/summary` / `/api/v1/admin/ai-usage/summary` | JWT: ADMIN | query: `from`, `to` | Get Usage Summary |

### 4. `ConversationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/me/conversations` / `/api/v1/me/conversations` | JWT Bearer | JSON body | Create Conversation |
| `GET` | `/me/conversations` / `/api/v1/me/conversations` | JWT Bearer | — | List Conversations |
| `GET` | `/me/conversations/quota` / `/api/v1/me/conversations/quota` | JWT Bearer | — | Get Quota |
| `GET` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | — | Get Messages |
| `DELETE` | `/me/conversations/{id}` / `/api/v1/me/conversations/{id}` | JWT Bearer | — | Delete Conversation |
| `POST` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | JSON body | Send Message |
| `POST` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | JSON body | Stream Message |

### 5. `InternalAiStatsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/internal/v1/ai/stats` | `X-Internal-Service-Token` (Internal) | query: `windowHours` | Get Ai Stats |

### 6. `InterviewPracticeController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/me/interview-practices` / `/api/v1/me/interview-practices` | JWT Bearer | JSON body | Create Practice |
| `GET` | `/me/interview-practices/quota` / `/api/v1/me/interview-practices/quota` | JWT Bearer | — | Get Practice Quota |
| `GET` | `/me/interview-practices` / `/api/v1/me/interview-practices` | JWT Bearer | — | List Practices |
| `GET` | `/me/interview-practices/{id}` / `/api/v1/me/interview-practices/{id}` | JWT Bearer | — | Get Practice |
| `POST` | `/me/interview-practices/{id}/questions/{qid}/start` / `/api/v1/me/interview-practices/{id}/questions/{qid}/start` | JWT Bearer | — | Start Question |
| `POST` | `/me/interview-practices/{id}/questions/{qid}/answer` / `/api/v1/me/interview-practices/{id}/questions/{qid}/answer` | JWT Bearer | JSON body | Submit Answer |
| `POST` | `/me/interview-practices/{id}/finish` / `/api/v1/me/interview-practices/{id}/finish` | JWT Bearer | — | Finish Practice |
| `DELETE` | `/me/interview-practices/{id}` / `/api/v1/me/interview-practices/{id}` | JWT Bearer | — | Delete Practice |

### 7. `RecruitmentMatchScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitments/{userId}/jobs/{jobId}/match-score` | `X-Internal-Service-Token` (Internal) | — | Get Match Score |
| `GET` | `/internal/v1/recruitments/{userId}/jobs/{jobId}/match-score` | `X-Internal-Service-Token` (Internal) | — | Get Internal Match Score |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8090/swagger-ui/index.html` *(tắt ở production)*.
