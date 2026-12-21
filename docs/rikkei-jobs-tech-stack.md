# Rikkei Jobs: Tài liệu Tech Stack và Kiến trúc Thực tế

| Thông tin | Nội dung |
|---|---|
| Phiên bản | 2.0 (đồng bộ theo mã nguồn thực tế) |
| Trạng thái | Đang vận hành & triển khai |
| Kiến trúc | 11 Spring Boot Microservices (Gradle) + 1 React 19 SPA + 1 Node.js Mock Server |
| Cơ sở dữ liệu | PostgreSQL 17 (10 database độc lập theo từng service) + Redis 7 |
| Ngày cập nhật | 12/2026 |

---

## 1. Mục đích tài liệu

Tài liệu này phản ánh chính xác kiến trúc, công nghệ, luồng giao tiếp và cấu hình hạ tầng **đang được triển khai thực tế trong mã nguồn** của dự án **Rikkei Jobs**. Các quyết định kiến trúc đã thay đổi so với bản đề xuất MVP 1.0 (như tách `core-service` thành các service độc lập, chuyển `ai_career_service` sang Java Spring Boot, dùng REST nội bộ + `X-Internal-Service-Token` thay cho Kafka, chuyển từ Maven sang Gradle) đều được cập nhật thống nhất bên dưới.

---

## 2. Quyết định kiến trúc thực tế

| Mã | Quyết định thực tế | Lý do / Ghi chú triển khai |
|---|---|---|
| D01 | Microservices đầy đủ: 1 `api-gateway`, 9 service nghiệp vụ, 1 `ai_career_service` (tất cả bằng Java/Spring Boot), 1 React SPA | Tách biệt rõ ranh giới miền nghiệp vụ, triển khai & scale độc lập từng container |
| D02 | Java 17 toolchain, Spring Boot `4.1.2`, build bằng **Gradle** (`./gradlew`) | Đồng nhất công cụ build và phiên bản framework trên toàn bộ 11 service |
| D03 | **Database-per-Service**: 10 database PostgreSQL 17 riêng biệt (`auth_db` … `ai_db`), quản lý schema bằng **Flyway** | Không truy cập chéo DB; production bật `ddl-auto: validate` và `validate-on-migrate: true` |
| D04 | Giao tiếp liên dịch vụ qua **REST đồng bộ** (`RestClient` + `TracingClientHttpRequestInterceptor`) và **WebSocket** (thông báo & WebRTC signaling) | Giảm độ phức tạp vận hành so với Kafka/Outbox; giữ trace xuyên suốt bằng OpenTelemetry |
| D05 | Xác thực nội bộ **fail-closed** bằng header `X-Internal-Service-Token` (khớp biến `INTERNAL_SERVICE_TOKEN`) | Mọi endpoint `/internal/**` từ chối `403 Forbidden` khi thiếu hoặc sai token |
| D06 | `audit-service` (`audit_db`) độc lập ghi bảng `audit_logs` và `edit_history` theo cơ chế append-only | Tập trung nhật ký kiểm toán, tách tải khỏi các service nghiệp vụ |
| D07 | JWT ký bằng **HS256** (`JWT_SECRET` ≥ 32 byte đồng bộ giữa `api-gateway` và các service), mật khẩu băm bằng **BCrypt** | Đơn giản hóa triển khai, kết hợp fail-closed `UserDetailsService` trên các service stateless |
| D08 | Vé SSO có thời hạn tối đa 60 giây, lưu kiểm tra chống dùng lại (`used_sso_tickets` / Redis) | Ngăn phát lại vé SSO (replay attack) |
| D09 | Tìm kiếm và lọc dữ liệu trực tiếp trên PostgreSQL 17 kết hợp phân trang chuẩn `PageData` (`size <= 100`) | Không cần vận hành cụm Elasticsearch/OpenSearch riêng |
| D10 | Kiểm tra điều kiện công khai hồ sơ (`consent` + phê duyệt) trực tiếp tại thời điểm truy vấn | Thu hồi công khai có hiệu lực ngay lập tức |
| D11 | Phòng phỏng vấn trực tuyến tích hợp **WebRTC** (signaling trong `recruitment-service`, relay qua **Coturn**) kèm hỗ trợ ghi hình và adapter Rikkei Meet | Vận hành trực tiếp ngay trên hệ thống, không phụ thuộc hoàn toàn nền tảng thứ ba |
| D12 | `ai_career_service` viết bằng Java/Spring Boot với interface `AIProvider` (`openai`, `gemini`, `claude`, `mock`), che PII trước khi gọi LLM, giới hạn lượt/ngày | Dùng chung hệ sinh thái Spring Boot, Actuator, OpenTelemetry, Flyway với toàn dự án |
| D13 | Tệp tải lên kiểm tra dung lượng (chứng chỉ ≤ 5 MB, avatar ≤ 2 MB), kiểm tra magic bytes/MIME thật, chặn `.svg`/`.html`, lưu trữ qua volume bền vững và phục vụ có kiểm quyền | Không cần vận hành thêm MinIO/ClamAV trên VPS giới hạn RAM |
| D14 | Monorepo, CI/CD bằng GitHub Actions (`.github/workflows/`), triển khai Docker Compose (`docker-compose.prod.yml`) trên VPS với giới hạn RAM tối ưu cho từng JVM | Tối ưu chi phí tài nguyên trên 1 VPS (SerialGC, TieredStopAtLevel=1, giới hạn Hikari/Tomcat) |
| D15 | Mock hệ thống ngoài (LMS, Khảo thí, PM, Meet) bằng **Node.js** (`mock/`, cổng `9000`, bắt buộc `X-Service-Key`) | Nhẹ, dễ viết kịch bản test tự động (`mock/test.js`), đồng bộ cấu trúc dữ liệu mẫu |

---

## 3. Danh sách 11 Service Backend

| Service | Port | Database | Công nghệ & nhiệm vụ đặc thù |
|---|---|---|---|
| `api-gateway` | `8080` | Redis (rate limit) | Spring Cloud Gateway MVC, lọc JWT `HS256`, Redis RateLimiter (IP + user), ghi đè `X-User-Id`/`X-User-Role`, CORS |
| `auth-service` | `8081` | `auth_db` | Spring Security, BCrypt, SSO ticket (60s), lockout HR (5 lần sai / 15p), reset token (30p), cấp JWT, tra cứu nội bộ `lmsUserId` |
| `profile-service` | `8082` | `profile_db` | JPA, Flyway (23 migrations), xuất CV PDF (OpenPDF/Dejavu fonts), portfolio, consent, upload an toàn, mở khóa liên hệ, đồng bộ LMS/Exam/PM |
| `evidence-service` | `8083` | `evidence_db` | Báo sai bằng chứng, tố cáo vi phạm, khiếu nại thực tập sinh & lịch sử xử lý, gọi `assessment-service`, `job-service`, `audit-service` |
| `assessment-service` | `8084` | `assessment_db` | Danh mục kỹ năng & đề đánh giá, trọng số nguồn, phiếu Mentor & đánh giá kỹ năng theo JD, tự đánh giá, tính chỉ số tổng hợp, huy hiệu (Badge) |
| `job-service` | `8085` | `job_db` | Quản lý công ty & JD (`PUBLIC` / `PRIVATE` IOC), duyệt JD, điểm khớp (`match_scores`), tìm ứng viên khớp, danh sách ghi danh thực tập, đề xuất IOC |
| `recruitment-service` | `8086` | `recruitment_db` | State machine đơn ứng tuyển (`@Version` optimistic lock), phỏng vấn nhiều vòng, WebSocket signaling WebRTC + recording, lịch & Offer scheduler, đợt IOC, dashboard Admin |
| `notification-service` | `8087` | `notification_db` | WebSocket thông báo in-app (idempotency key), Spring Mail (SMTP/Mailpit) theo template, thông báo toàn hệ thống |
| `audit-service` | `8088` | `audit_db` | Lưu nhật ký `audit_logs` và `edit_history` bất biến (append-only), truy vấn lọc cho `STAFF`/`ADMIN` |
| `learning-service` | `8089` | `learning_db` | Phân tích Skill Gap (`REQUIRES_NEW`), lộ trình học bổ sung, đồng bộ LMS kèm cờ retry `skill_synced`, theo dõi upskilling cho Staff & Mentor, xuất Excel |
| `ai_career_service` | `8090` | `ai_db` | `AIProvider` (`openai`/`gemini`/`claude`/`mock`), gợi ý việc làm, review & nháp CV, luyện phỏng vấn giả định theo JD, chat AI, che PII, quota ngày |

---

## 4. Tech stack chi tiết

### 4.1 Backend (Java / Spring Boot)

| Nhóm | Công nghệ | Phiên bản / Ghi chú |
|---|---|---|
| Ngôn ngữ & Build | Java 17, Gradle Wrapper (`./gradlew`) | Tất cả 11 service |
| Framework | Spring Boot `4.1.2` | Web MVC, Security, Data JPA, Validation, Actuator, Mail, WebSocket |
| Boilerplate | Lombok | Dùng ở 9/11 service (trừ `auth-service`, `job-service`) |
| Migration | Flyway | 108 file migration trên 10 database PostgreSQL |
| HTTP Client | Spring `RestClient` | Kèm timeout + `TracingClientHttpRequestInterceptor` |
| Tài liệu API | `springdoc-openapi` (`3.2.0`) | Đồng bộ trên **11/11 service** kèm `@Operation(summary)` tiếng Việt (`428` endpoint); bật ở dev, tắt ở production (`SPRINGDOC_API_DOCS_ENABLED=false`, `SPRINGDOC_SWAGGER_UI_ENABLED=false`) |
| Logging & Tracing | SLF4J + Logback JSON + OpenTelemetry OTLP | Gắn `traceId`, `spanId`, `service`, `userId`, `role`; xuất trace sang Tempo |
| Metrics | Micrometer + Actuator `/actuator/prometheus` | Scrape bởi Prometheus |
| Kiểm thử | JUnit 5, Mockito, AssertJ, Spring MockMvc, H2 | Unit test, controller security test, context load test |

### 4.2 Frontend (React SPA)

| Nhóm | Công nghệ | Phiên bản thực tế (`frontend/package.json`) |
|---|---|---|
| UI & Ngôn ngữ | React + TypeScript | React `^19.3.0`, TypeScript `~7.0.2` |
| Build tool | Vite | `^8.3.0` |
| Styling & Icons | Tailwind CSS + Lucide React | Tailwind `^4.3.3` |
| Routing | React Router | `^7.18.4` |
| Server State | TanStack Query | `^5.104.2` |
| HTTP Client | Axios | `^1.20.0` (tự động gắn Bearer JWT & unwrap `ApiResponse`) |
| Form & Validation | React Hook Form + Zod | RHF `^7.90.0`, Zod `^4.6.7` |
| Biểu đồ & Thông báo | Recharts, Sonner | Recharts `^3.11.3` |
| Giám sát lỗi FE | Sentry (`@sentry/react`) | `^11.25.0` |
| Lint & Kiểm thử | **oxlint**, Vitest, Testing Library | oxlint `^1.81.0`, Vitest `^5.1.2` |

### 4.3 Hạ tầng, Real-time & Observability

| Thành phần | Công nghệ / Image | Vai trò |
|---|---|---|
| Database | `postgres:17-alpine` | 10 database độc lập + `prometheus_exporter` |
| Cache / Rate Limit | `redis:7-alpine` | Rate limit gateway, SSO / token revocation |
| WebRTC STUN/TURN | `coturn/coturn:4.6-alpine` | Relay âm thanh/hình ảnh cho phòng phỏng vấn trực tuyến |
| Email (Dev) | `axllent/mailpit:latest` | Bắt email SMTP local (`1025` / Web `8025`) |
| Mock API (Dev) | Node.js (`mock/server.js`) | Giả lập LMS, Khảo thí, PM, Meet tại cổng `9000` |
| Metrics | `prom/prometheus:v3.2.1` + exporters | Thu thập metric JVM, Postgres, Redis, Nginx, Host, Container (cAdvisor) |
| Logs | `grafana/loki:3.0.0` + `grafana/promtail:3.0.0` | Gom log JSON tập trung, retention 14 ngày |
| Traces | `grafana/tempo:2.4.1` | Lưu trace OpenTelemetry, liên kết Log ↔ Trace |
| Dashboard | `grafana/grafana:11.5.2` | Hiển thị tập trung Prometheus, Loki, Tempo |

---

## 5. Tài liệu liên quan

- Kiến trúc thư mục chi tiết: [docs/kien-truc-du-an.md](kien-truc-du-an.md)
- Thiết kế 10 database PostgreSQL: [docs/DATABASE.md](DATABASE.md)
- Tối ưu RAM JVM & container production: [docs/toi-uu-ram-du-an.md](toi-uu-ram-du-an.md)
- Triển khai WebRTC / Coturn trên VPS: [docs/meet-vps-deployment.md](meet-vps-deployment.md)
