# Đặc Tả CI/CD, Triển Khai & Rollback (CI/CD & Deployment Specification)

Tài liệu này mô tả pipeline **GitHub Actions CI/CD**, quy trình triển khai sản xuất bằng **Docker Compose** trên VPS (`docker-compose.prod.yml`), chuỗi **Health Check** và quy trình **Rollback** an toàn.

---

## 1. Kiến trúc GitHub Actions Workflows (`.github/workflows/`)

| Workflow | Trigger | Vai trò chính |
|---|---|---|
| `ci.yml` | `push` / `pull_request` (`dev`, `main`) | Orchestrator chính: `validate-yaml` → `backend` + `frontend` → `docker` → `deploy` → `summary` |
| `backend-ci.yml` | Gọi bởi `ci.yml` hoặc `workflow_dispatch` | Chạy Gradle build & unit/context test cho từng backend service (path filter theo thay đổi) |
| `frontend-ci.yml` | Gọi bởi `ci.yml` hoặc `workflow_dispatch` | `npm ci`, kiểm tra kiểu (`tsc -b tsconfig.json --noEmit`), lint (`oxlint`), Vitest & `vite build` (path filter theo thay đổi `frontend/` & workflow CI) |
| `docker-build.yml` | Gọi bởi `ci.yml` sau khi test xanh | Phát hiện service thay đổi (`detect-changes`), build & push Docker image lên `ghcr.io/cunos982003/rikkei-job-project-<service>:<git-sha>` và `:latest` |
| `deploy.yml` | Gọi bởi `ci.yml` khi merge vào nhánh triển khai / chạy tay | SSH lên VPS, validate compose, pull image mới và chạy `docker compose up -d` |
| `integration-test.yml` | `workflow_dispatch` | Chạy bộ kiểm thử tích hợp đa service |

### 1.1. Các cổng kiểm tra bắt buộc trước khi merge
1. **Strict YAML check** (`validate-yaml`): Cấm duplicate mapping key trên `docker-compose.prod.yml`, `infra/docker-compose.yml` và `application.yaml`.
2. **Flyway version uniqueness**: Không tồn tại 2 file migration trùng prefix (`V<x>__`) trong cùng 1 service.
3. **Backend tests**: `./gradlew -p backend/<service> test --no-daemon` (bao gồm `*ApplicationTests` / `contextLoads()`).
4. **Frontend parity**: `tsc -b tsconfig.json --noEmit` + `oxlint` + `npm test`.

---

## 2. Quy trình Triển khai Production (VPS)

Triển khai sử dụng [docker-compose.prod.yml](../../docker-compose.prod.yml) cùng file bí mật `.env.prod` (không commit vào Git):

```bash
# 1. Xác thực cú pháp Compose & biến môi trường bắt buộc
docker compose --env-file .env.prod -f docker-compose.prod.yml config -q

# 2. Kéo image mới nhất từ GHCR và khởi động cập nhật
docker compose --env-file .env.prod -f docker-compose.prod.yml pull
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d

# 3. Kiểm tra trạng thái healthy của toàn bộ container
docker compose --env-file .env.prod -f docker-compose.prod.yml ps
```

### 2.1. Chuỗi phụ thuộc & Health Check
- **Hạ tầng nền**: `postgres` (`pg_isready`), `redis` (`redis-cli ping`) phải đạt `service_healthy` trước khi 10 backend service khởi động.
- **Backend Services**: Mỗi service có healthcheck `curl -f http://localhost:<port>/actuator/health` (`start_period: 60s`, `interval: 10s`, `timeout: 5s`, `retries: 5`).
- **API Gateway & Frontend**: Chỉ khởi động khi toàn bộ service cốt lõi (`auth`, `profile`, `assessment`, `job`, `recruitment`, `learning`, `ai-career`, `notification`) đạt `service_healthy`.
- **Mock Server (PM2 `rikkei-mock`)**: Workflow [deploy.yml](../../.github/workflows/deploy.yml) đối chiếu hash thư mục `mock/` và biến môi trường (`LMS_SERVICE_KEY`, `PM_SERVICE_KEY`, `FRONTEND_BASE_URL`) qua `.deploy-config-hashes`; chỉ khởi động lại `rikkei-mock` khi mã nguồn/env thay đổi hoặc tiến trình chưa chạy (đồng thời tự dọn tiến trình cũ `mock-api` nếu còn sót).
- **Tối ưu RAM JVM**: Cấu hình giới hạn bộ nhớ container + `JAVA_TOOL_OPTIONS` (`-XX:+UseSerialGC -XX:+TieredCompilation -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError`, Hikari `max=5`, Tomcat `max=30`) — chi tiết xem [docs/toi-uu-ram-du-an.md](../toi-uu-ram-du-an.md).

---

## 3. Quy trình Rollback khi Deploy lỗi

### 3.1. Rollback nhanh một service về bản Commit SHA ổn định trước đó
Mỗi lần build đều gắn tag `<git-sha>` riêng cho từng service trên GHCR (`<SERVICE>_IMAGE_TAG` trong `docker-compose.prod.yml`). Ví dụ rollback riêng `learning-service`:

```bash
# 1. Xác định commit SHA ổn định trước đó (ví dụ a31eaa43...)
export LEARNING_SERVICE_IMAGE_TAG=<previous-good-sha>

# 2. Kéo lại image cũ và khởi động lại đúng service bị lỗi
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --no-deps learning-service

# 3. Kiểm tra log và health
docker logs rikkei-job-project-learning-service-1 --tail 80
docker compose --env-file .env.prod -f docker-compose.prod.yml ps
```

### 3.2. Rollback toàn bộ stack
1. `git checkout <previous-good-commit>` (hoặc đặt `IMAGE_TAG=<previous-good-sha>` trong `.env.prod`).
2. Chạy `docker compose --env-file .env.prod -f docker-compose.prod.yml up -d`.

### 3.3. Quy tắc Rollback đối với Flyway Database Migration
- **Tuyệt đối không sửa hoặc xóa file migration đã chạy thành công trên production** (sẽ gây lỗi checksum mismatch khi bật `validate-on-migrate`).
- Ưu tiên thiết kế migration theo hướng **expand-and-contract** (thêm cột có `DEFAULT` / `IF NOT EXISTS`) để image cũ vẫn chạy được ngay cả khi DB đã lên phiên bản mới.
- Nếu cần hoàn tác thay đổi schema sau khi đã migrate, tạo **1 file migration mới tiến tới (forward-fix)** thay vì sửa bảng `flyway_schema_history` bằng tay.
- Trong trường hợp nghiêm trọng cần phục hồi dữ liệu về thời điểm trước deploy, thực hiện theo [backup-and-recovery.md](backup-and-recovery.md).
