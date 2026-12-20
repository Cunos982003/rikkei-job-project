# API Documentation — `ai_career_service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `ai_career_service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8090` (`http://ai_career_service:8090` trong Docker network) |
| **Cơ sở dữ liệu** | `ai_db` |
| **Số Controller / Endpoint** | `8` controller · `29` endpoint |
| **Trách nhiệm chính** | Trợ lý nghề nghiệp AI: gợi ý việc làm, nháp CV, luyện phỏng vấn giả định theo JD, chat AI, che PII, quota ngày, cấu hình AI |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AICareerController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/me/job-recommendations` / `/api/v1/me/job-recommendations` | JWT Bearer | query: `diverse` | Lấy gợi ý việc làm AI |

### 2. `AIDraftController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/ai-drafts/quota` / `/api/v1/ai-drafts/quota` | JWT Bearer | — | Lấy bản nháp hạn mức sử dụng |
| `POST` | `/` | JWT Bearer | JSON body | Tạo mới bản nháp |
| `POST` | `/` | JWT Bearer | — | Chấp nhận AI bản nháp |
| `POST` | `/` | JWT Bearer | — | Hủy bỏ AI bản nháp |
| `GET` | `/` | JWT Bearer | — | Lấy lịch sử |

### 3. `AdminAiController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/admin/ai-config` / `/api/v1/admin/ai-config` | JWT: ADMIN | — | Lấy cấu hình |
| `PUT` | `/admin/ai-config` / `/api/v1/admin/ai-config` | JWT: ADMIN | JSON body | Cập nhật cấu hình |
| `GET` | `/admin/ai-logs` / `/api/v1/admin/ai-logs` | JWT: ADMIN | query: `feature`, `userId`, `status`, `from`, `to` | Lấy nhật ký |
| `GET` | `/admin/ai-usage/summary` / `/api/v1/admin/ai-usage/summary` | JWT: ADMIN | query: `from`, `to` | Lấy lượt sử dụng tổng hợp |

### 4. `ConversationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/me/conversations` / `/api/v1/me/conversations` | JWT Bearer | JSON body | Tạo mới hội thoại AI |
| `GET` | `/me/conversations` / `/api/v1/me/conversations` | JWT Bearer | — | Lấy danh sách hội thoại AI |
| `GET` | `/me/conversations/quota` / `/api/v1/me/conversations/quota` | JWT Bearer | — | Lấy hạn mức sử dụng |
| `GET` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | — | Lấy tin nhắn |
| `DELETE` | `/me/conversations/{id}` / `/api/v1/me/conversations/{id}` | JWT Bearer | — | Xóa hội thoại AI |
| `POST` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | JSON body | Gửi tin nhắn |
| `POST` | `/me/conversations/{id}/messages` / `/api/v1/me/conversations/{id}/messages` | JWT Bearer | JSON body | Phát trực tiếp tin nhắn |

### 5. `InternalAiStatsController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/internal/v1/ai/stats` | `X-Internal-Service-Token` (Internal) | query: `windowHours` | Lấy AI thống kê (nội bộ) |

### 5b. `InternalAiErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/ai/internal/{userId}/erasure` / `/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa và ẩn danh dữ liệu AI Career của người dùng theo GDPR (nội bộ, idempotent) |

### 6. `InterviewPracticeController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/me/interview-practices` / `/api/v1/me/interview-practices` | JWT Bearer | JSON body | Tạo mới luyện phỏng vấn AI |
| `GET` | `/me/interview-practices/quota` / `/api/v1/me/interview-practices/quota` | JWT Bearer | — | Lấy luyện phỏng vấn AI hạn mức sử dụng |
| `GET` | `/me/interview-practices` / `/api/v1/me/interview-practices` | JWT Bearer | — | Lấy danh sách luyện phỏng vấn AI |
| `GET` | `/me/interview-practices/{id}` / `/api/v1/me/interview-practices/{id}` | JWT Bearer | — | Lấy luyện phỏng vấn AI |
| `POST` | `/me/interview-practices/{id}/questions/{qid}/start` / `/api/v1/me/interview-practices/{id}/questions/{qid}/start` | JWT Bearer | — | Bắt đầu câu hỏi |
| `POST` | `/me/interview-practices/{id}/questions/{qid}/answer` / `/api/v1/me/interview-practices/{id}/questions/{qid}/answer` | JWT Bearer | JSON body | Gửi answer |
| `POST` | `/me/interview-practices/{id}/finish` / `/api/v1/me/interview-practices/{id}/finish` | JWT Bearer | — | Hoàn tất luyện phỏng vấn AI |
| `DELETE` | `/me/interview-practices/{id}` / `/api/v1/me/interview-practices/{id}` | JWT Bearer | — | Xóa luyện phỏng vấn AI |

### 7. `RecruitmentMatchScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/recruitments/{userId}/jobs/{jobId}/match-score` | JWT Bearer | — | Lấy điểm khớp điểm số |
| `GET` | `/internal/v1/recruitments/{userId}/jobs/{jobId}/match-score` | `X-Internal-Service-Token` (Internal) | — | Lấy nội bộ điểm khớp điểm số |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8090/swagger-ui/index.html` *(tắt ở production)*.
