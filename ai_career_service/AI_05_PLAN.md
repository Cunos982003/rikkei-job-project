# Kế hoạch & Lưu ý triển khai [AI-05]: AI Governance, PII Masking, Quota & Logging

## 1. Mục tiêu
Đảm bảo sử dụng AI an toàn và kiểm soát được chi phí/vận hành trên toàn bộ các tính năng AI (`RECOMMEND`, `CV`, `PRACTICE`, `CHAT`):
- Che dữ liệu cá nhân (PII) trước khi gửi tới mô hình AI.
- Giới hạn lượt sử dụng theo tài khoản mỗi ngày (`daily_limit_per_user`).
- Ghi nhật ký gọi AI (`ai_logs`) phục vụ tra cứu, kiểm soát chất lượng và thống kê token/latency.
- Đổi cấu hình AI (`provider`, `model`, `temperature`, `max_tokens`, `daily_limit_per_user`, `enabled`) qua trang Admin mà không cần sửa code hay restart service.

---

## 2. Đánh giá mức độ phù hợp với kiến trúc hiện tại

Toàn bộ tính năng AI (AI-01 đến AI-04) hiện đều nằm trong `ai_career_service` (Spring Boot 4.1.2 / Java 17, port `8090`, database `ai_db`, Flyway `V1`–`V4`). Không có service nào khác gọi trực tiếp OpenAI/Gemini/Claude.

### Điểm đã có sẵn để tận dụng
- **Provider**: `AIProvider`, `AbstractHttpAIProvider`, `OpenAIProvider`, `GeminiProvider`, `ClaudeProvider`, `MockProvider`.
- **Quota DB**: Bảng `ai_usage(user_id, date, count)` (`V2__chat_assistant.sql`) và `AiUsageService` + `QuotaExceededException` (`429` trong `ChatExceptionHandler`).
- **Gateway & Auth**: `api-gateway` có `IdentityHeaderFilter` gắn `X-User-Id`, `X-User-Role` từ JWT và route `/ai-career/**` trỏ về `ai-career-service`.
- **Frontend Admin**: Đã có nhóm route `ADMIN` (`RoleGuard allowedRoles={["ADMIN"]}` trong `AppRoutes.tsx`), menu `ADMIN` trong `Sidebar.tsx`, và `recharts` (`^3.11.3`) trong `package.json`.

---

## 3. Kế hoạch triển khai theo từng phần

### Giai đoạn 1 — Database (`ai_career_service` / `ai_db`)
- Tạo Flyway migration `V5__ai_governance.sql`:
  - `ai_config(id, provider, model, temperature, max_tokens, daily_limit_per_user, enabled, updated_by, updated_at)` + seed 1 dòng cấu hình mặc định.
  - `ai_logs(id, user_id, feature, provider, model, prompt_masked, response, tokens_in, tokens_out, latency_ms, status, created_at)` + index cho filter và summary (`created_at`, `feature`, `status`, `user_id`).
  - Dùng chung bảng `ai_usage(user_id, date, count)` cho pipeline AI chung.

### Giai đoạn 2 — Backend (`ai_career_service`)
1. Tạo `AiPiiMasker` + `AiPiiMaskerTest` (≥ 10 chuỗi mẫu).
2. Nâng cấp `AIProvider`, `AbstractHttpAIProvider`, `OpenAIProvider`, `GeminiProvider`, `ClaudeProvider`, `MockProvider` và tạo `AIProviderRegistry` hỗ trợ `model`, `temperature`, `max_tokens` động và trả về `tokens_in`, `tokens_out`.
3. Tạo entity/repository/service cho `ai_config` và `ai_logs`, đồng bộ `AiUsageService` đọc `daily_limit_per_user` từ `ai_config`.
4. Xây dựng `AiGatewayService` và chuyển 4 service (`CareerService`, `AIDraftService`, `InterviewPracticeService`, `ConversationService`) sang gọi qua `AiGatewayService`.
5. Tạo `AdminAiController` với các endpoint:
   - `GET /admin/ai-config`
   - `PUT /admin/ai-config`
   - `GET /admin/ai-logs?feature=&userId=&status=&from=&to=`
   - `GET /admin/ai-usage/summary`

### Giai đoạn 3 — API Gateway (`backend/api-gateway`)
- Bổ sung route `/admin/ai-config`, `/admin/ai-logs`, `/admin/ai-usage/**` trỏ về `${GATEWAY_AI_URL:http://localhost:8090}` (song song với route `/ai-career/**` hiện có).

### Giai đoạn 4 — Frontend Admin (`frontend`)
1. Tạo `frontend/src/api/endpoints/adminAi.api.ts`.
2. Tạo 2 trang Admin:
   - `AdminAiConfigPage` (`/admin/ai-config`): cấu hình `provider`, `model`, `temperature`, `max_tokens`, `daily_limit_per_user`, `enabled`.
   - `AdminAiLogsPage` (`/admin/ai-logs`): bộ lọc (`feature`, `userId`, `status`, `from`, `to`), bảng nhật ký, modal/drawer xem chi tiết `prompt_masked` & `response`, biểu đồ lượt dùng theo ngày (`recharts`) + thống kê theo `feature` và token.
3. Khai báo route trong `AppRoutes.tsx` (`RoleGuard allowedRoles={["ADMIN"]}`) và menu trong `Sidebar.tsx`.

### Giai đoạn 5 — Kiểm thử
- Chạy `./gradlew test` tại `ai_career_service` (unit test `AiPiiMasker`, test `429` + `BLOCKED`, test `enabled = false` không `500`, test Admin APIs).
- Chạy `npm run build` và `npm run lint` tại `frontend`.
