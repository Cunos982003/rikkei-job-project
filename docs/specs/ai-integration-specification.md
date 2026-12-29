# Đặc Tả Tích Hợp AI (AI Integration Specification)

Tài liệu này mô tả kiến trúc tích hợp LLM trong **`ai_career_service`** (`:8090`, Java 17 / Spring Boot `4.1.2`), cơ chế chọn nhà cung cấp (`AIProvider`), cấu hình API key, che PII, giới hạn quota, timeout và fallback.

> Xem thêm chi tiết chức năng & PromQL tại [ai_career_service/docs/SERVICE_FUNCTIONS.md](../../ai_career_service/docs/SERVICE_FUNCTIONS.md) và [ai_career_service/docs/prometheus-promql.md](../../ai_career_service/docs/prometheus-promql.md).

---

## 1. Kiến trúc Đa Nhà Cung Cấp (`AIProvider`)

Toàn bộ lời gọi AI đi qua interface **`AIProvider`** và registry **`AIProviderRegistry`** (`com.example.ai_career_service.provider`), hỗ trợ chuyển đổi nhà cung cấp qua biến môi trường `AI_PROVIDER` hoặc cấu hình động của `ADMIN` trong bảng `ai_config`:

| Giá trị `AI_PROVIDER` | Class triển khai | Biến API Key | Endpoint mặc định | Model mặc định |
|---|---|---|---|---|
| `openai` | `OpenAIProvider` | `AI_OPENAI_API_KEY` | `https://api.openai.com/v1/chat/completions` | `gpt-4o-mini` |
| `gemini` | `GeminiProvider` | `AI_GEMINI_API_KEY` | `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent` | `gemini-2.0-flash` |
| `claude` | `ClaudeProvider` | `AI_CLAUDE_API_KEY` | `https://api.anthropic.com/v1/messages` | `claude-3-5-haiku-latest` |
| `mock` *(mặc định dev)* | `MockProvider` | Không yêu cầu | Nội bộ (không gọi mạng ngoài) | `mock` |

> **Lưu ý cấu hình `.env.prod`:** Không khai báo biến `AI_PROVIDER_API_KEY:?` bắt buộc trong `docker-compose.prod.yml` vì mỗi nhà cung cấp dùng khóa riêng (`AI_OPENAI_API_KEY`, `AI_GEMINI_API_KEY`, `AI_CLAUDE_API_KEY`). Chỉ cần điền khóa cho đúng nhà cung cấp đang bật trong `AI_PROVIDER` (hoặc cấu hình trong `ai_config`).

---

## 2. Luồng xử lý chuẩn (AI Safety Pipeline)

Mọi tính năng AI (gợi ý việc làm, viết/review CV, luyện phỏng vấn giả định theo JD, chat trợ lý) bắt buộc đi qua 6 bước tuần tự:

```mermaid
flowchart LR
    A["1. Xác thực JWT\n(đúng user đang đăng nhập)"] --> B["2. Kiểm tra Quota ngày\n(ai_usage / ai_draft_usage / ai_practice_usage)"]
    B --> C["3. Tải dữ liệu nội bộ\n(profile, assessment, job)"]
    C --> D["4. Che PII\n(AiPiiMasker)"]
    D --> E["5. Gọi AIProvider\n(timeout + metric ai.request)"]
    E --> F["6. Lưu kết quả & ai_logs\n(đã che PII, TTL 90 ngày)"]
```

1. **Phạm vi dữ liệu & Tách biệt ngữ cảnh**: Chỉ truy vấn hồ sơ/CV/kỹ năng của **chính `userId` trong JWT** (`HttpRecommendationDataSource`, `HttpAIDraftDataSource`); tuyệt đối không truy xuất chéo dữ liệu ứng viên khác. Hội thoại nhiều lượt gửi theo cấu trúc `ChatTurn` (`executeMessages`), dữ liệu không tin cậy từ hồ sơ/JD/bài trả lời được bọc delimiter (`<UNTRUSTED_PROFILE_DATA>`, `<UNTRUSTED_JD_DATA>`, `<CANDIDATE_ANSWER>`), và `AIDraftService` tách riêng `candidateEvidenceSnapshot` (loại bỏ `targetJobTitle`/`jobSkills`) làm nguồn đối chiếu chống bịa đặt.
2. **Che PII (`AiPiiMasker`) & Khóa model**: `CandidateContextService.buildProfileSummary` không đưa `Họ tên` thật vào prompt; `AiPiiMasker` chuẩn hóa Unicode NFD (che tên có dấu/không dấu, các khóa JSON tiếng Việt nhạy cảm, email, SĐT, mã định danh) trước khi gửi LLM, trước khi lưu `ai_logs` và trước khi ghi log lỗi retry. Tên model Gemini chỉ chấp nhận `^[a-zA-Z0-9._-]+$` (chặn path traversal), và `JwtTokenProvider` bắt buộc `JWT_SECRET >= 32 bytes`.
3. **Quota nguyên tử & Cô lập Executor**: Các bảng đếm quota ngày (`ai_usage`, `ai_draft_usage`, `ai_practice_usage` bất biến ngay cả khi xóa phiên luyện PV) dùng `INSERT ... ON CONFLICT DO UPDATE ... WHERE count < :limit` trên PostgreSQL; SSE chat dùng pool `aiChatExecutor` (giới hạn luồng đồng thời theo `userId`), tách biệt khỏi `aiRecommendationExecutor` của gợi ý việc làm.
4. **Đo lường độ trễ & lỗi**: Gắn Micrometer timer `ai.request` với histogram percentiles (`p50`, `p95`, `p99`) đẩy về Prometheus/Grafana.

---

## 3. Quota, Timeout & Fallback

| Tham số | Biến môi trường | Mặc định | Mục đích |
|---|---|---:|---|
| Hạn mức Chat / ngày | `AI_CHAT_DAILY_LIMIT` | `30` | Giới hạn lượt hỏi đáp AI mỗi tài khoản/ngày |
| Hạn mức viết nháp CV / ngày | `AI_DRAFT_DAILY_LIMIT` | `30` | Giới hạn lượt sinh nội dung CV mỗi ngày |
| Số bản nháp tối đa / CV | `AI_DRAFT_MAX_PER_CV` | `5` | Tránh phình dữ liệu bảng `ai_drafts` |
| Hạn mức luyện phỏng vấn / ngày | `AI_PRACTICE_DAILY_LIMIT` | `5` | Giới hạn phiên mock interview mỗi ngày |
| Tổng phiên lưu / user | `AI_PRACTICE_MAX_PER_USER` | `50` | Giới hạn lưu trữ lịch sử luyện phỏng vấn |
| Thời gian trả lời / câu hỏi | `AI_PRACTICE_QUESTION_SECONDS` | `300` | Thời gian chuẩn cho mỗi câu hỏi phỏng vấn (5 phút) |
| Timeout gợi ý việc làm | `AI_RECOMMENDATION_TIMEOUT_SECONDS` | `10` | Tránh treo request khi LLM phản hồi chậm |
| Múi giờ reset quota | `AI_QUOTA_TIMEZONE` | `Asia/Ho_Chi_Minh` | Reset hạn mức vào 00:00 theo giờ Việt Nam |
| Thời gian lưu log AI | `AI_LOG_RETENTION_DAYS` | `90` | Tự động xóa `ai_logs` quá 90 ngày |

> **Cấu hình động từ trang Admin (`AdminAiConfigPage` → bảng `ai_config`, Flyway `V7`):** Admin có thể thay đổi trực tiếp `provider`, `model`, `temperature`, `maxTokens`, `dailyLimitPerUser` (Chat), `practiceQuestionSeconds` (`60–900s`), `practiceDailyLimit` (`1–50`), `draftDailyLimit` (`1–200`), `draftMaxPerCv` (`1–20`), `logRetentionDays` (`7–365`) và trạng thái `enabled` với hiệu lực tức thì (cache TTL 30 giây, không cần restart).

- **Xử lý khi vượt quota**: Trả HTTP **`429 Too Many Requests`** (`QuotaExceededException`) theo chuẩn `ApiResponse`.
- **Fallback khi service dữ liệu hoặc LLM gián đoạn**:
  - `UnavailableRecommendationDataSource` / `UnavailableAIDraftDataSource` xử lý suy giảm an toàn khi tắt tích hợp hoặc service nguồn tạm lỗi.
  - Ở môi trường dev/CI không có API key, `AI_PROVIDER=mock` (`MockProvider`) cho phép kiểm thử đầy đủ toàn bộ luồng mà không tốn chi phí token.
