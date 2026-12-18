# Rikkei Jobs

> Nền tảng kết nối ứng viên thuộc hệ sinh thái Rikkei Education với doanh nghiệp tuyển dụng, dựa trên **năng lực đã được xác thực**.

![Status](https://img.shields.io/badge/status-Active%20Development-brightgreen)
![Java](https://img.shields.io/badge/Java-17%20(Gradle)-007396?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F?logo=springboot)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?logo=postgresql)
![Redis](https://img.shields.io/badge/Redis-7-DC382D?logo=redis)

## Mục lục

- [1. Giới thiệu](#1-giới-thiệu)
- [2. Tính năng chính](#2-tính-năng-chính)
- [3. Kiến trúc hệ thống](#3-kiến-trúc-hệ-thống)
- [4. Tech stack](#4-tech-stack)
- [5. Cấu trúc repository](#5-cấu-trúc-repository)
- [6. Bắt đầu nhanh](#6-bắt-đầu-nhanh)
- [7. Monitoring, Logging & Distributed Tracing](#7-monitoring-logging--distributed-tracing)
- [8. Quy ước phát triển](#8-quy-ước-phát-triển)
- [9. Kiểm thử](#9-kiểm-thử)
- [10. Bảo mật và quyền riêng tư](#10-bảo-mật-và-quyền-riêng-tư)
- [11. Tài liệu dự án](#11-tài-liệu-dự-án)

---

## 1. Giới thiệu

**Rikkei Jobs** đồng bộ trực tiếp điểm môn học, kết quả thi, kết quả thực tập (IOC) và đánh giá của Mentor từ các hệ thống đào tạo đang vận hành để dựng hồ sơ năng lực có bằng chứng xác thực. Ngoài việc ứng tuyển, hệ thống còn chỉ ra các kỹ năng ứng viên đang thiếu so với vị trí/JD mong muốn và gợi ý lộ trình học bổ sung ngay trên LMS.

Hành trình của học viên/ứng viên:

```text
Khảo thí → Rikkei LMS → Giám sát học tập → Thực tập IOC → Việc làm (Rikkei Jobs)
```

### Vai trò người dùng

| Vai trò | Mã vai trò | Cách đăng nhập |
|---|---|---|
| Ứng viên, Mentor, Cán bộ tuyển dụng, Quản trị | `CANDIDATE`, `MENTOR`, `STAFF`, `ADMIN` | SSO từ `lms-student`, `lms-admin`, `lms-pm` bằng vé dùng một lần (hiệu lực tối đa 60 giây) hoặc tài khoản nội bộ |
| Doanh nghiệp (HR) | `HR` | Tài khoản riêng do cán bộ hệ thống cấp. Bắt buộc đổi mật khẩu lần đầu, khóa 15 phút sau 5 lần nhập sai, link quên mật khẩu dùng một lần và hết hạn sau 30 phút |

---

## 2. Tính năng chính

Hệ thống gồm 7 module nghiệp vụ cốt lõi:

| # | Module | Nội dung |
|---|---|---|
| 1 | Hồ sơ năng lực ứng viên | Skill Profile có bằng chứng xác thực, CV chuẩn (xuất PDF), Portfolio, chứng chỉ, consent công khai |
| 2 | Doanh nghiệp và JD | Hồ sơ doanh nghiệp, tài khoản HR, đăng và quản lý JD (`PUBLIC` & `PRIVATE` nội bộ/IOC), duyệt JD, danh sách ứng viên đã ứng tuyển |
| 3 | Thực tập (IOC) | Đề xuất & đặt nhu cầu thực tập, Private JD cho lớp IOC, ghép ứng viên vào đợt IOC, đồng bộ kết quả nghiệm thu và đánh giá Mentor |
| 4 | Đánh giá năng lực | Phiếu đánh giá Mentor (theo năng lực & theo kỹ năng JD), tự đánh giá, chỉ số năng lực tổng hợp có trọng số, huy hiệu (Badge), báo sai & khiếu nại |
| 5 | Đào tạo bổ sung | Phân tích Skill Gap, đề xuất môn học và lộ trình học bổ sung trên LMS, theo dõi tiến độ & tự động đồng bộ lại kỹ năng |
| 6 | Ứng tuyển và tuyển dụng | Ứng tuyển bằng CV → Sàng lọc → Phỏng vấn nhiều vòng (phòng phỏng vấn WebRTC/Coturn + recording hoặc Rikkei Meet) → Offer → Nhận việc |
| 7 | AI Career Assistant | Gợi ý việc làm, góp ý & viết nháp CV, luyện phỏng vấn giả định theo từng JD, chat trợ lý nghề nghiệp (hỗ trợ OpenAI / Gemini / Claude / Mock) |

### Quy tắc tính điểm và hiển thị

- Chỉ số kỹ năng (`0–100`, 4 bậc: `0–39` Cơ bản, `40–69` Khá, `70–84` Tốt, `85–100` Xuất sắc) được tính theo trung bình cộng có trọng số của các nguồn bằng chứng **đã xác thực**. Trọng số do Quản trị viên cấu hình.
- Dữ liệu **tự khai** không cộng vào chỉ số chính thức, chỉ hiển thị riêng để đối chiếu.
- Thiếu kỹ năng bắt buộc của JD thì ứng viên vẫn được hiển thị kèm cảnh báo, không bị ẩn.
- Huy hiệu cấp theo điều kiện kép (chỉ số kỹ năng đạt ngưỡng và bằng chứng thực tế); Quản trị viên có thể cấp hoặc thu hồi thủ công bắt buộc kèm lý do.

---

## 3. Kiến trúc hệ thống

Hệ thống được triển khai theo kiến trúc **Microservices**: 1 API Gateway, 9 service nghiệp vụ Spring Boot, 1 service AI Career Spring Boot, 1 Frontend React SPA và 1 Mock Server Node.js (môi trường dev/test).

```mermaid
flowchart LR
    FE["Frontend React 19 SPA"] -->|"HTTP/WS + Bearer JWT"| GW["api-gateway :8080"]
    GW --> AUTH["auth-service :8081"]
    GW --> PROF["profile-service :8082"]
    GW --> EVID["evidence-service :8083"]
    GW --> ASSESS["assessment-service :8084"]
    GW --> JOB["job-service :8085"]
    GW --> REC["recruitment-service :8086"]
    GW --> NOTI["notification-service :8087"]
    GW --> AUDIT["audit-service :8088"]
    GW --> LEARN["learning-service :8089"]
    GW --> AI["ai-career-service :8090"]

    REC -->|"REST + Internal Token"| JOB
    REC -->|"REST + Internal Token"| PROF
    REC -->|"REST + Internal Token"| ASSESS
    REC -->|"REST + Internal Token"| AUTH
    REC -->|"REST + Internal Token"| NOTI
    JOB -->|"REST + Internal Token"| PROF
    JOB -->|"REST + Internal Token"| ASSESS
    JOB -->|"REST + Internal Token"| REC
    JOB -->|"REST + Internal Token"| NOTI
    LEARN -->|"REST + Internal Token"| ASSESS
    LEARN -->|"REST + Internal Token"| JOB
    LEARN -->|"REST + Internal Token"| AUTH
    LEARN -->|"REST + Internal Token"| NOTI
    EVID -->|"REST + Internal Token"| ASSESS
    EVID -->|"REST + Internal Token"| JOB
    EVID -->|"REST + Internal Token"| AUDIT
    AI -->|"REST + Forward JWT / Internal Token"| PROF
    AI -->|"REST + Internal Token"| ASSESS
    AI -->|"REST + Internal Token"| JOB
    OTHERS["Các service nghiệp vụ"] -.->|"REST: X-Internal-Service-Token"| AUDIT

    GW --- R1[("Redis 7")]
    AUTH --- R1
    AUTH --- DB1[("auth_db")]
    PROF --- DB2[("profile_db")]
    EVID --- DB3[("evidence_db")]
    ASSESS --- DB4[("assessment_db")]
    JOB --- DB5[("job_db")]
    REC --- DB6[("recruitment_db")]
    NOTI --- DB7[("notification_db")]
    AUDIT --- DB8[("audit_db")]
    LEARN --- DB9[("learning_db")]
    AI --- DB10[("ai_db")]

    AUTH -->|"X-Service-Key"| EXT1["LMS / Khảo thí / PM (hoặc Mock :9000)"]
    PROF -->|"X-Service-Key"| EXT1
    LEARN -->|"X-Service-Key"| EXT1
    REC -->|"WebRTC + Coturn / Meet"| EXT2["Coturn / Rikkei Meet"]
    NOTI -->|"SMTP"| EXT3["Mailpit (dev) / SMTP (prod)"]
    AI -->|"HTTPS API"| EXT4["OpenAI / Gemini / Claude"]
```

Frontend gọi mọi API và WebSocket qua `api-gateway` (hoặc Nginx reverse proxy ở production). Gateway xác thực chữ ký JWT (`HS256`), giới hạn tần suất bằng Redis và chèn `X-User-Id` đã xác minh. Các service tự kiểm tra phân quyền theo vai trò (`ROLE_*`) và quyền sở hữu tài nguyên. **Frontend không được coi là lớp bảo vệ.**

### Danh sách 11 Backend Services

| Service | Port | Database | Trách nhiệm chính |
|---|---|---|---|
| `api-gateway` | `8080` | Redis (rate limit) | Định tuyến `/api/v1/**` & `/ws/**`, xác thực JWT, rate limit theo IP & user, CORS |
| `auth-service` | `8081` | `auth_db` | SSO ticket (60s), đăng nhập HR/nội bộ, khóa tài khoản (5 lần sai / 15 phút), reset mật khẩu (30 phút), cấp JWT `HS256`, quản lý tài khoản & cấu hình hệ thống |
| `profile-service` | `8082` | `profile_db` | Hồ sơ ứng viên, CV chuẩn (xuất PDF), portfolio, chứng chỉ, upload tệp an toàn (kiểm tra magic bytes/MIME, chặn SVG/HTML), consent công khai, đồng bộ nguồn ngoài, mở khóa liên hệ, xóa dữ liệu |
| `evidence-service` | `8083` | `evidence_db` | Báo sai bằng chứng (`evidence_reports`), báo cáo vi phạm (`violation_reports`), khiếu nại thực tập sinh (`intern_complaints` & lịch sử xử lý) |
| `assessment-service` | `8084` | `assessment_db` | Danh mục kỹ năng & bài đánh giá, bằng chứng kỹ năng & trọng số nguồn, phiếu tự đánh giá & phiếu Mentor (gồm đánh giá theo kỹ năng JD), chỉ số năng lực tổng hợp, huy hiệu (Badge), change logs |
| `job-service` | `8085` | `job_db` | Hồ sơ doanh nghiệp, quản lý JD (`PUBLIC` & `PRIVATE` nội bộ/IOC), duyệt JD, danh sách ứng viên ghi danh thực tập, đề xuất thực tập nội bộ, lưu việc, lời mời ứng tuyển, điểm khớp (`match_scores`), xử lý kỷ luật thực tập |
| `recruitment-service` | `8086` | `recruitment_db` | Ứng tuyển, state machine đơn ứng tuyển (optimistic locking `@Version`), phỏng vấn nhiều vòng, lịch & khung giờ phỏng vấn, WebRTC signaling & recording, Offer & tự động hết hạn, đợt thực tập IOC (`internship_batches`, `internship_placements`), dashboard Admin |
| `notification-service` | `8087` | `notification_db` | Thông báo trong ứng dụng (WebSocket + REST, idempotency key), gửi email theo template, thông báo toàn hệ thống (`system_announcements`) |
| `audit-service` | `8088` | `audit_db` | Nhận và lưu nhật ký thao tác bất biến (`audit_logs`, `edit_history`, append-only), truy vấn audit log cho `STAFF` và `ADMIN` |
| `learning-service` | `8089` | `learning_db` | Phân tích Skill Gap, ánh xạ kỹ năng sang khóa học LMS, gợi ý & quản lý lộ trình học bổ sung, ghi danh & đồng bộ tiến độ LMS (retry cờ `skill_synced`), theo dõi upskilling cho Staff & Mentor |
| `ai_career_service` | `8090` | `ai_db` | Trợ lý nghề nghiệp (Spring Boot): gợi ý việc làm, review & viết nháp CV, luyện phỏng vấn giả định theo JD, chat AI, che PII trước khi gọi LLM, giới hạn lượt dùng theo ngày, tự động xóa log cũ |

### Quy tắc giao tiếp giữa các service

- **REST đồng bộ** (`RestClient` kèm `TracingClientHttpRequestInterceptor` để truyền `traceparent` OpenTelemetry): mọi giao tiếp liên dịch vụ thực hiện qua HTTP/REST nội bộ.
- **Xác thực nội bộ fail-closed**: các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` khớp biến môi trường `INTERNAL_SERVICE_TOKEN` (từ chối `403 Forbidden` nếu thiếu hoặc không khớp).
- **WebSocket thời gian thực**: `notification-service` đẩy thông báo in-app; `recruitment-service` chạy WebRTC signaling cho phòng phỏng vấn trực tuyến (phối hợp với máy chủ `coturn`).
- **Database-per-Service**: mỗi service sở hữu một PostgreSQL database riêng (10 DB trên cùng cụm PostgreSQL 17), quản lý schema bằng Flyway (`ddl-auto: validate` ở production), tuyệt đối không truy cập chéo DB của service khác.

---

## 4. Tech stack

| Lớp | Công nghệ thực tế trong mã nguồn |
|---|---|
| **Backend** | Java 17 (Gradle), Spring Boot `4.1.2`, Spring Web MVC, Spring Security, Spring Data JPA (Hibernate), Flyway, Lombok (9/11 service), Spring Cloud Gateway MVC, springdoc-openapi, WebSocket |
| **AI Career Service** | Java 17 / Spring Boot `4.1.2` (`ai_career_service/`), `AIProvider` đa nhà cung cấp (`openai`, `gemini`, `claude`, `mock`), PII masking, quota theo ngày |
| **Dữ liệu & Cache** | PostgreSQL 17 (10 database độc lập), Redis 7 (rate limit, SSO ticket, token revocation) |
| **Bảo mật** | JWT `HS256` (`JWT_SECRET`), `BCryptPasswordEncoder`, `X-Internal-Service-Token`, `X-Service-Key` (tích hợp hệ thống ngoài), fail-closed `UserDetailsService`, kiểm tra định dạng/magic bytes tệp tải lên |
| **Frontend** | React `19.3`, TypeScript, Vite `8.3`, Tailwind CSS `v4`, React Router `v7`, TanStack Query `v5`, React Hook Form + Zod `v4`, Axios, Recharts, Lucide React, Sonner, Sentry (`@sentry/react`), oxlint, Vitest |
| **Real-time & Media** | WebSocket, WebRTC, Coturn (`coturn/coturn:4.6-alpine`) cho phòng phỏng vấn trực tuyến |
| **Mock & Email (Dev)** | Node.js Mock Server (`mock/`, cổng `9000`, `X-Service-Key`), Mailpit (`1025` / `8025`) |
| **Observability & DevOps** | Docker, Docker Compose (`infra/docker-compose.yml` & `docker-compose.prod.yml`), GitHub Actions CI/CD, Prometheus, Grafana, Loki, Promtail, Tempo (OpenTelemetry), cAdvisor, Postgres/Redis/Node/Nginx Exporters |
| **Kiểm thử** | JUnit 5, Mockito, AssertJ, Spring MockMvc, H2 in-memory (test), Vitest, Node test runner (`mock/test.js`) |

---

## 5. Cấu trúc repository

```text
rikkei-job-project/
├── .github/workflows/               # CI/CD: backend-ci, frontend-ci, ci, docker-build, deploy, integration-test
├── backend/                         # API Gateway + 9 microservices Java (Spring Boot 4.1.2 / Gradle)
│   ├── api-gateway/                 # Cổng 8080
│   ├── auth-service/                # Cổng 8081 (auth_db)
│   ├── profile-service/             # Cổng 8082 (profile_db)
│   ├── evidence-service/            # Cổng 8083 (evidence_db)
│   ├── assessment-service/          # Cổng 8084 (assessment_db)
│   ├── job-service/                 # Cổng 8085 (job_db)
│   ├── recruitment-service/         # Cổng 8086 (recruitment_db)
│   ├── notification-service/        # Cổng 8087 (notification_db)
│   ├── audit-service/               # Cổng 8088 (audit_db)
│   ├── learning-service/            # Cổng 8089 (learning_db)
│   └── common-actuator.yaml         # Cấu hình Actuator/Prometheus dùng chung
├── ai_career_service/               # AI Career Assistant — Java Spring Boot 4.1.2 / Gradle (cổng 8090, ai_db)
├── frontend/                        # React 19 SPA, TypeScript, Vite, Tailwind CSS v4 (cổng 5173)
├── mock/                            # Mock API hệ thống ngoài: LMS, Khảo thí, PM, Meet (Node.js, cổng 9000)
├── infra/                           # Docker Compose local, init-db, monitoring, tempo, seed, docker/nginx
├── docs/                            # Đặc tả nghiệp vụ, kiến trúc, database, conventions, báo cáo
├── docker-compose.prod.yml          # Stack production đầy đủ (VPS)
├── .env.example                     # Biến môi trường mẫu cho local/dev
├── .env.prod.example                # Biến môi trường mẫu cho production
└── README.md
```

Chi tiết cây thư mục nội bộ xem tại [docs/kien-truc-du-an.md](docs/kien-truc-du-an.md).

---

## 6. Bắt đầu nhanh

### Yêu cầu môi trường

- Git, Docker và Docker Compose
- JDK 17+ (khuyến nghị JDK 17 hoặc 21; các service dùng Gradle Wrapper `./gradlew`)
- Node.js 20+ (LTS) và npm

### Cấu hình biến môi trường

```bash
cp .env.example .env
# Điền POSTGRES_PASSWORD, JWT_SECRET (>= 32 ký tự), INTERNAL_SERVICE_TOKEN, LMS_SERVICE_KEY và thông tin SMTP/AI (nếu dùng)
```

> Không commit `.env` hoặc `.env.prod`.

### Cách 1: Chạy toàn bộ hệ thống bằng Docker Compose (Local)

```bash
# Khởi động hạ tầng nền (PostgreSQL, Redis, Mailpit, Mock API, Loki, Promtail, Tempo)
docker compose --env-file .env -f infra/docker-compose.yml up -d

# Khởi động kèm toàn bộ backend microservices và frontend
docker compose --env-file .env -f infra/docker-compose.yml --profile app up --build -d
```

> Script [infra/init-db/01-create-databases.sql](infra/init-db/01-create-databases.sql) tự động tạo đủ 10 database (`auth_db`, `profile_db`, `job_db`, `recruitment_db`, `assessment_db`, `evidence_db`, `learning_db`, `notification_db`, `audit_db`, `ai_db`) ở lần khởi tạo PostgreSQL đầu tiên.

### Cách 2: Chạy từng thành phần cục bộ (Dev)

```bash
# 1. Mock Server hệ thống ngoài (cổng 9000)
cd mock && npm install && npm start

# 2. Một backend service bất kỳ bằng Gradle (ví dụ auth-service)
cd backend/auth-service && ./gradlew bootRun
# (Windows: gradlew.bat bootRun)

# 3. AI Career Service (cổng 8090)
cd ai_career_service && ./gradlew bootRun

# 4. Frontend (cổng 5173)
cd frontend && npm install && npm run dev
```

### Quy ước AI Career Service (`ai_career_service`)

- Biến `AI_PROVIDER` nhận một trong các giá trị: `openai | gemini | claude | mock` (mặc định `mock` ở dev).
- Mỗi nhà cung cấp có thể cấu hình riêng qua `OPENAI_API_KEY`, `GEMINI_API_KEY`, `CLAUDE_API_KEY` (hoặc `AI_PROVIDER_API_KEY`).

### Triển khai VPS (Production)

```bash
cp .env.prod.example .env.prod
# Chỉnh .env.prod: mật khẩu mạnh, JWT_SECRET (openssl rand -hex 32), INTERNAL_SERVICE_TOKEN, domain, LMS/PM, SMTP, AI keys
docker compose --env-file .env.prod -f docker-compose.prod.yml config -q
docker compose --env-file .env.prod -f docker-compose.prod.yml up --build -d
docker compose --env-file .env.prod -f docker-compose.prod.yml ps
```

Frontend mặc định bind tại `127.0.0.1:8080` (đổi qua `FRONTEND_PORT`) để reverse proxy bên ngoài kết thúc HTTPS. Production tắt Swagger UI (`SPRINGDOC_SWAGGER_UI_ENABLED=false`) và chặn route tạo vé SSO mock. Chi tiết cấu hình WebRTC/Coturn trên VPS xem tại [docs/meet-vps-deployment.md](docs/meet-vps-deployment.md).

### Bảng cổng dịch vụ ở môi trường local

| Thành phần | Port |
|---|---|
| Frontend (Vite) | `5173` (proxy `/api` về gateway) |
| API Gateway | `8080` |
| `auth` / `profile` / `evidence` / `assessment` | `8081` / `8082` / `8083` / `8084` |
| `job` / `recruitment` / `notification` | `8085` / `8086` / `8087` |
| `audit` / `learning` / `ai-career` | `8088` / `8089` / `8090` |
| PostgreSQL 17 | `5432` |
| Redis 7 | `6379` |
| Mock API Server (LMS / Exam / PM / Meet) | `9000` |
| Mailpit (SMTP / Web UI) | `1025` / `8025` |
| Coturn (WebRTC STUN/TURN) | `3478` (TCP/UDP) |
| Grafana / Prometheus | `3000` / `9090` |
| Loki / Tempo (Query / OTLP gRPC / OTLP HTTP) | `3100` / `3200` / `4317` / `4318` |

---

## 7. Monitoring, Logging & Distributed Tracing

Hệ thống sử dụng stack **Prometheus + Loki/Promtail + Tempo + Grafana** (cấu hình tại `infra/monitoring/` và `infra/tempo/tempo.yml`):

```bash
docker compose --env-file .env -f infra/docker-compose.yml --profile monitoring up -d
```

- **Grafana (`http://localhost:3000`)**: tự động provision 3 datasource (`Prometheus`, `Loki`, `Tempo`) và dashboard giám sát.
- **Prometheus (`http://localhost:9090`)**: scrape `/actuator/prometheus` từ 11 service Spring Boot, cùng `postgres-exporter`, `redis-exporter`, `nginx-exporter`, `node-exporter`, `cadvisor`.
- **Loki (`3100`) + Promtail**: thu thập log JSON có cấu trúc (gắn `traceId`, `spanId`, `service`, `userId`, `role`), retention **14 ngày** (`336h`).
- **Tempo (`3200`, `4317`, `4318`)**: nhận OpenTelemetry trace từ các service Spring Boot, nối trực tiếp **Log ↔ Trace** trên Grafana.

Chi tiết xem tại [infra/monitoring/README.md](infra/monitoring/README.md) và thư mục [docs/observability/](docs/observability/).

---

## 8. Quy ước phát triển

> Chi tiết đầy đủ xem tại **[docs/conventions.md](docs/conventions.md)** và **[docs/quy-chuan-api-response.md](docs/quy-chuan-api-response.md)**.

| Hạng mục | Quy ước |
|---|---|
| API | Prefix `/api/v1/`, danh từ số nhiều, JSON `camelCase`, bọc theo `ApiResponse<T>` |
| Xác thực người dùng | Header `Authorization: Bearer <JWT>` |
| Xác thực nội bộ | Header `X-Internal-Service-Token` (fail-closed) |
| Phân trang | `?page=0&size=20` (0-indexed, `size <= 100`), trả `PageData<T>` |
| Thời gian | Lưu UTC (`timestamptz`), trả về ISO 8601 |
| 5 Vai trò | `CANDIDATE`, `HR`, `MENTOR`, `STAFF`, `ADMIN` |
| Nhánh Git | `main` (production), `dev` (tích hợp), nhánh tính năng `feature/<mã>-<tên>`, sửa lỗi `fix/<tên>` |
| Commit | [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `chore:` |
| Mock hệ thống ngoài | Chạy tại `mock/`, cổng `9000`, bắt buộc header `X-Service-Key` khớp `LMS_SERVICE_KEY` |

---

## 9. Kiểm thử

```bash
# Backend (chạy cho từng service, ví dụ recruitment-service)
./backend/recruitment-service/gradlew -p backend/recruitment-service test --no-daemon

# AI Career Service
./ai_career_service/gradlew -p ai_career_service test --no-daemon

# Frontend (typecheck, lint với oxlint, unit test với Vitest)
cd frontend
npx tsc -b tsconfig.json --noEmit
npx oxlint src
npm test

# Mock API Server
node mock/test.js
```

---

## 10. Bảo mật và quyền riêng tư

- **Công khai hồ sơ (opt-in & phê duyệt)**: hồ sơ mặc định Riêng tư, chỉ xuất hiện với doanh nghiệp khi ứng viên bật công khai **và** cán bộ đã duyệt. Rút đồng ý có hiệu lực ngay lập tức (ngoại lệ: doanh nghiệp đã nhận đơn ứng tuyển trước đó).
- **Bảo vệ PII (Email, SĐT)**: doanh nghiệp không thấy thông tin liên hệ khi tìm kiếm ứng viên; chỉ mở khóa khi ứng viên nộp đơn vào JD của doanh nghiệp đó hoặc cán bộ duyệt mở liên hệ (mọi lần mở khóa đều ghi audit log).
- **AI an toàn**: che PII trước khi gọi LLM, chỉ truy vấn dữ liệu của chính người dùng đang đăng nhập, giới hạn lượt dùng theo ngày và tự động xóa log cũ.
- **Upload an toàn**: kiểm tra dung lượng (chứng chỉ ≤ 5 MB, avatar ≤ 2 MB), kiểm tra định dạng/magic bytes thật, cấm `.svg` và `.html`, truy cập qua endpoint kiểm quyền/token có thời hạn.
- **Audit log bất biến**: bảng `audit_logs` và `edit_history` trong `audit_db` chỉ cho phép ghi mới (append-only).
- **Phân quyền ở backend**: mọi endpoint đều kiểm tra JWT/role và quyền sở hữu tài nguyên ở tầng API; các endpoint nội bộ fail-closed theo `INTERNAL_SERVICE_TOKEN`.

---

## 11. Tài liệu dự án

| Tài liệu | Đường dẫn |
|---|---|
| Đặc tả nghiệp vụ dự án | [docs/mo-ta-du-an-rikkei-jobs.md](docs/mo-ta-du-an-rikkei-jobs.md) |
| Kiến trúc & cấu trúc thư mục | [docs/kien-truc-du-an.md](docs/kien-truc-du-an.md) |
| Tech stack & quyết định kiến trúc | [docs/rikkei-jobs-tech-stack.md](docs/rikkei-jobs-tech-stack.md) |
| Thiết kế cơ sở dữ liệu (ERD + 10 DBD PostgreSQL) | [docs/DATABASE.md](docs/DATABASE.md) & [docs/schema.dbml](docs/schema.dbml) |
| Đặc tả chi tiết 11 Microservices | [docs/specs/service-specifications.md](docs/specs/service-specifications.md) |
| Giao tiếp liên dịch vụ (REST/WS, Timeout, Retry) | [docs/specs/service-communication.md](docs/specs/service-communication.md) |
| Đặc tả API Gateway (Routing, JWT, Rate Limit) | [docs/specs/api-gateway-specification.md](docs/specs/api-gateway-specification.md) |
| Đặc tả Bảo mật (JWT, RBAC, Secrets, PII) | [docs/specs/security-specification.md](docs/specs/security-specification.md) |
| Đặc tả Tích hợp AI (`ai_career_service`) | [docs/specs/ai-integration-specification.md](docs/specs/ai-integration-specification.md) |
| Đặc tả CI/CD, Deploy & Rollback | [docs/specs/cicd-and-deployment.md](docs/specs/cicd-and-deployment.md) |
| Đặc tả Backup & Recovery (10 DB + Volumes) | [docs/specs/backup-and-recovery.md](docs/specs/backup-and-recovery.md) |
| Quy chuẩn dự án (Conventions) | [docs/conventions.md](docs/conventions.md) |
| Quy chuẩn API Response | [docs/quy-chuan-api-response.md](docs/quy-chuan-api-response.md) |
| Thuật toán Matching Score | [docs/matching.md](docs/matching.md) |
| Triển khai phòng họp WebRTC / Coturn | [docs/meet-vps-deployment.md](docs/meet-vps-deployment.md) |
| Hướng dẫn Monitoring & Logging | [infra/monitoring/README.md](infra/monitoring/README.md) |
| Tài liệu API từng service | `backend/<service>/api-docs.md`, `ai_career_service/docs/api-docs.md`, `mock/api-docs.md` |

---

*Cập nhật theo mã nguồn thực tế: 12/2026*
