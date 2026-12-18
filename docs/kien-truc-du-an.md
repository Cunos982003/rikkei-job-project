# Kiến Trúc & Cấu Trúc Thư Mục Dự Án Rikkei Jobs

Tài liệu này mô tả cấu trúc thực tế của monorepo **Rikkei Jobs** theo mô hình 11 Spring Boot microservices (Gradle), 1 React 19 SPA và hạ tầng Docker/Observability.

```text
rikkei-job-project/
├── .github/
│   └── workflows/
│       ├── backend-ci.yml                  # Build & test 11 service Java/Gradle (path filter theo service)
│       ├── frontend-ci.yml                 # tsc -b, oxlint, Vitest & Vite build cho frontend
│       ├── ci.yml                          # Kiểm tra tổng hợp (Docker Compose strict validation, ...)
│       ├── docker-build.yml                # Build & push Docker images lên GHCR
│       ├── deploy.yml                      # Triển khai tự động lên VPS qua Docker Compose
│       └── integration-test.yml            # Kiểm thử tích hợp đa service
│
├── backend/                                # 1 API Gateway + 9 microservices nghiệp vụ (Spring Boot 4.1.2, Java 17, Gradle)
│   ├── common-actuator.yaml                # Cấu hình Actuator/Prometheus dùng chung
│   │
│   ├── api-gateway/                        # Port 8080 — Spring Cloud Gateway MVC + Redis RateLimiter + JWT Filter
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/apigateway/
│   │       │   ├── config/                 # Route định tuyến /api/v1/**, /ws/**, CORS, SecurityConfig
│   │       │   └── filter/                 # Xác thực JWT HS256, rate limit Redis, inject X-User-Id/X-User-Role
│   │       └── resources/application.yaml
│   │
│   ├── auth-service/                       # Port 8081 — auth_db (8 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/authservice/
│   │       │   ├── controller/             # AuthController, AdminAccountController, InternalUserLookupController, SystemSettingController
│   │       │   ├── service/                # SSO ticket (60s), đăng nhập HR/nội bộ, lockout (5 lần/15p), reset mật khẩu (30p)
│   │       │   ├── security/               # JwtService (HS256), JwtAuthenticationFilter, BCrypt, fail-closed UserDetailsService
│   │       │   ├── entity/                 # User, UsedSsoTicket, PasswordResetToken, LoginHistory, SystemSetting
│   │       │   └── repository/
│   │       └── resources/db/migration/     # V1..V8
│   │
│   ├── profile-service/                    # Port 8082 — profile_db (23 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/profileservice/
│   │       │   ├── controller/             # Profile, CV (xuất PDF), Portfolio, Certificate, Consent, File, Contact, Sync
│   │       │   ├── service/                # Quản lý hồ sơ, kiểm tra file an toàn, đồng bộ LMS/Exam/PM, xóa dữ liệu
│   │       │   ├── entity/                 # CandidateProfile, Cv, CvSection, PortfolioProject, Education, Certificate, File, ...
│   │       │   └── repository/
│   │       └── resources/db/migration/     # V1..V23
│   │
│   ├── evidence-service/                   # Port 8083 — evidence_db (5 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/evidence_service/
│   │       │   ├── controller/             # EvidenceReport, ViolationReport, InternComplaint
│   │       │   ├── service/                # Quy trình báo sai bằng chứng, tố cáo vi phạm, xử lý khiếu nại thực tập
│   │       │   ├── client/                 # Gọi assessment-service, job-service, audit-service (X-Internal-Service-Token)
│   │       │   └── entity/                 # EvidenceReport, ViolationReport, InternComplaint, InternComplaintHistory
│   │       └── resources/db/migration/     # V1..V5
│   │
│   ├── assessment-service/                 # Port 8084 — assessment_db (9 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/assessment_service/
│   │       │   ├── controller/             # Skill, Assessment, Evaluation (Mentor/JD), SelfAssessment, Badge, Weight
│   │       │   ├── service/                # Tính chỉ số năng lực có trọng số, cấp/thu hồi badge, đồng bộ bằng chứng LMS
│   │       │   └── entity/                 # Skill, SkillEvidence, SkillScore, ScoreWeight, Evaluation, EvaluationJdSkillScore, BadgeRule, ...
│   │       └── resources/db/migration/     # V1..V9
│   │
│   ├── job-service/                        # Port 8085 — job_db (23 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/jobservice/
│   │       │   ├── controller/             # Job (PUBLIC/PRIVATE), Company, Match, SavedJob, Invitation, Shortlist, Proposal, Internal
│   │       │   ├── service/                # Duyệt JD, tính Matching Score, tìm kiếm ứng viên khớp, quản lý lớp IOC & kỷ luật
│   │       │   └── entity/                 # Company, Job, JobSkill, MatchScore, JobEnrolledCandidate, InternalInternshipProposal, ...
│   │       └── resources/db/migration/     # V1..V23
│   │
│   ├── recruitment-service/                # Port 8086 — recruitment_db (21 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/recruitment_service/
│   │       │   ├── controller/             # Recruitment, Interview, Offer, EvaluationLink, InternshipBatch/Placement, AdminDashboard, Internal
│   │       │   ├── service/                # State machine đơn ứng tuyển (@Version), phỏng vấn nhiều vòng, ghi hình, Offer scheduler, IOC
│   │       │   ├── websocket/              # InterviewRoomSignalingHandler (WebRTC signaling + room lifecycle)
│   │       │   ├── integration/            # JobServiceClient, ProfileServiceClient, AssessmentServiceClient, NotificationClient, MeetClient
│   │       │   └── entity/                 # Recruitment, RecruitmentStatusHistory, InterviewRound/Slot/Schedule/Recording, Offer, InternshipBatch/Placement
│   │       └── resources/db/migration/     # V1..V21 (gồm V20261218_01__add_optimistic_lock_version.sql)
│   │
│   ├── notification-service/               # Port 8087 — notification_db (5 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/notification_service/
│   │       │   ├── controller/             # Notification, Announcement, EmailTemplate, InternalNotification
│   │       │   ├── service/                # Gửi in-app (idempotent), WebSocket push, gửi email SMTP theo template
│   │       │   └── entity/                 # Notification, SystemAnnouncement, EmailTemplate
│   │       └── resources/db/migration/     # V1..V5
│   │
│   ├── audit-service/                      # Port 8088 — audit_db (2 Flyway migrations)
│   │   ├── build.gradle
│   │   ├── Dockerfile
│   │   ├── api-docs.md
│   │   └── src/main/
│   │       ├── java/com/example/audit_service/
│   │       │   ├── controller/             # AuditLogController, InternalAuditController
│   │       │   ├── service/                # Ghi nhận bất biến (append-only) & truy vấn nhật ký
│   │       │   └── entity/                 # AuditLog, EditHistory
│   │       └── resources/db/migration/     # V1..V2
│   │
│   └── learning-service/                   # Port 8089 — learning_db (6 Flyway migrations)
│       ├── build.gradle
│       ├── Dockerfile
│       ├── api-docs.md
│       └── src/main/
│           ├── java/com/example/learningservice/
│           │   ├── controller/             # GapAnalysis, LearningPath, CourseSuggestion, StaffUpskilling, MentorLearningPath
│           │   ├── service/                # Phân tích Skill Gap (REQUIRES_NEW), sinh lộ trình, đồng bộ LMS (retry skill_synced), xuất Excel
│           │   ├── scheduler/              # DailyEnrollmentSyncJob
│           │   ├── client/                 # AuthServiceClient, JobServiceClient, ProfileServiceClient, LmsClient, NotificationClient
│           │   └── entity/                 # CandidateTarget, GapResult, SkillCourseMapping, Enrollment, LearningPath, LearningPathStep
│           └── resources/db/migration/     # V1..V6
│
├── ai_career_service/                      # Port 8090 — Java Spring Boot 4.1.2 / Gradle — ai_db (6 Flyway migrations)
│   ├── build.gradle
│   ├── Dockerfile
│   ├── docs/                               # api-docs.md, SERVICE_FUNCTIONS.md, prometheus-promql.md
│   └── src/main/
│       ├── java/com/example/ai_career_service/
│       │   ├── controller/                 # AICareerController, InterviewPracticeController, ChatController, CvDraftController, AdminAiConfigController
│       │   ├── service/                    # Gợi ý việc làm, review/viết CV, mock interview, che PII, quản lý quota ngày
│       │   ├── provider/                   # AIProvider (OpenAI, Gemini, Claude, Mock)
│       │   ├── integration/                # Gọi profile-service, assessment-service, job-service
│       │   └── entity/                     # JobRecommendation, InterviewPractice, ChatConversation, AiUsage, AiDraft, AiConfig, AiLog
│       └── resources/db/migration/         # V1..V6
│
├── frontend/                               # React 19 + TypeScript + Vite 8 + Tailwind CSS v4 + TanStack Query v5 + oxlint
│   ├── package.json
│   ├── vite.config.ts
│   ├── tsconfig.json / tsconfig.app.json
│   └── src/
│       ├── main.tsx / App.tsx
│       ├── api/                            # client.ts (Axios + Bearer + refresh/unwrap ApiResponse), endpoints/*.api.ts
│       ├── routes/                         # Định tuyến theo 5 vai trò & route guards
│       ├── layouts/                        # AppShell, Sidebar, Header theo vai trò
│       ├── pages/                          # Trang theo vai trò: candidate/, hr/, mentor/, staff/, admin/, public/
│       ├── features/                       # Module nghiệp vụ: auth, profile, jobs, recruitment, interview, learning, ai, assessment, ...
│       ├── components/                     # UI primitives & shared components (feedback, modals, badges, charts)
│       ├── hooks/ / store/ / lib/ / utils/ / common/ / service/
│       └── test/                           # Unit tests (Vitest + Testing Library)
│
├── mock/                                   # Mock Server Node.js (Port 9000) — Giả lập LMS, Khảo thí, PM, Rikkei Meet
│   ├── server.js                           # Express/HTTP server, bắt buộc header X-Service-Key
│   ├── test.js                             # Automated test suite (48 test cases)
│   └── api-docs.md
│
├── infra/
│   ├── docker-compose.yml                  # Stack local/dev (postgres, redis, mailpit, mock-api, monitoring, profile app)
│   ├── docker/                             # Cấu hình Nginx reverse proxy, Dockerfile phụ trợ
│   ├── init-db/
│   │   ├── 01-create-databases.sql         # Khởi tạo 10 database cho 10 service
│   │   └── 02-create-monitoring-user.sql   # Role prometheus_exporter (pg_monitor)
│   ├── monitoring/                         # Prometheus, Grafana provisioning/dashboards, Loki, Promtail
│   ├── tempo/                              # tempo.yml (OpenTelemetry trace storage)
│   ├── seed/                               # Script tạo dữ liệu mẫu
│   └── wiremock/                           # Mapping tham chiếu cũ (mặc định dùng mock/ Node.js)
│
├── docs/                                   # Tài liệu đặc tả, kiến trúc, database, conventions, observability, báo cáo
├── docker-compose.prod.yml                 # Stack production đầy đủ (11 backend + frontend + postgres + redis + coturn + observability)
├── .env.example / .env.prod.example        # Mẫu biến môi trường
└── README.md
```

---

## Tóm tắt luồng gọi chính giữa các thành phần

1. **Client → Gateway**: Mọi request HTTP (`/api/v1/**`) và WebSocket (`/ws/**`) đi qua `api-gateway` (`:8080`). Gateway kiểm tra JWT `HS256`, áp dụng rate limit trên Redis và ghi đè header `X-User-Id` / `X-User-Role` từ token đã xác minh.
2. **Service → Service (REST nội bộ)**: Sử dụng `RestClient` kèm header `X-Internal-Service-Token` (fail-closed) và `TracingClientHttpRequestInterceptor` (OpenTelemetry `traceparent`).
3. **Observability**: Toàn bộ 11 service xuất log JSON ra stdout (Promtail → Loki), metric tại `/actuator/prometheus` (Prometheus), và trace qua OTLP HTTP `http://tempo:4318/v1/traces` (Tempo), hiển thị tập trung trên Grafana.
