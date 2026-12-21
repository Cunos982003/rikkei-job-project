# Đặc Tả Sao Lưu & Khôi Phục Dữ Liệu (Backup & Recovery Specification)

Tài liệu này quy định quy trình sao lưu (Backup), phục hồi (Restore) và kiểm tra toàn vẹn dữ liệu cho cụm **PostgreSQL 17 (10 database)** và các **Docker Volumes** chứa tệp tải lên trên VPS production.

---

## 1. Phạm vi dữ liệu cần sao lưu

### 1.1. Cơ sở dữ liệu PostgreSQL (`pgdata` volume — 10 DB)
| Nhóm ưu tiên | Danh sách Database | RPO mục tiêu | RTO mục tiêu |
|---|---|---:|---:|
| **Cao (Core nghiệp vụ)** | `auth_db`, `profile_db`, `assessment_db`, `job_db`, `recruitment_db`, `evidence_db`, `learning_db` | 24 giờ (hàng ngày + trước mỗi đợt deploy lớn) | ≤ 30 phút |
| **Trung bình** | `audit_db`, `notification_db`, `ai_db` | 24 giờ | ≤ 30 phút |

### 1.2. Tệp người dùng tải lên (Docker Named Volumes)
- `profile-uploads`: Avatar, chứng chỉ, CV tải lên của ứng viên.
- `job-uploads`: Logo, tệp đính kèm doanh nghiệp / JD.
- `recruitment-uploads`: CV snapshot, bản ghi hình buổi phỏng vấn (`interview_recordings`).

> Các volume khác (`redis-data`, `prometheus-data`, `lokidata`, `tempodata`, `grafana-data`, `promtail-positions`) thuộc nhóm cache/observability; chỉ cần backup cấu hình (đã lưu trong Git tại `infra/monitoring/` và `infra/tempo/`).

---

## 2. Quy trình Backup tự động trên VPS

### 2.1. Backup từng database PostgreSQL (`pg_dump` định dạng custom `-Fc`)
```bash
#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="/var/backups/rikkei-jobs/$(date +%Y%m%d_%H%M%S)"
mkdir -p "$BACKUP_DIR"

DBS=(auth_db profile_db evidence_db assessment_db job_db recruitment_db notification_db audit_db learning_db ai_db)

for db in "${DBS[@]}"; do
  docker exec rikkei-job-project-postgres-1 \
    pg_dump -U "${POSTGRES_USER:-postgres}" -Fc -d "$db" > "$BACKUP_DIR/${db}.dump"
done

# Backup roles & global metadata (gồm prometheus_exporter)
docker exec rikkei-job-project-postgres-1 \
  pg_dumpall -U "${POSTGRES_USER:-postgres}" --globals-only > "$BACKUP_DIR/globals.sql"

# Sinh checksum SHA-256 để kiểm tra toàn vẹn
(cd "$BACKUP_DIR" && sha256sum *.dump globals.sql > SHA256SUMS)
echo "PostgreSQL backup completed: $BACKUP_DIR"
```

### 2.2. Backup các Docker Volumes uploads
```bash
for vol in profile-uploads job-uploads recruitment-uploads; do
  docker run --rm \
    -v "rikkei-job-project_${vol}:/data:ro" \
    -v "$BACKUP_DIR:/backup" \
    alpine tar czf "/backup/${vol}.tar.gz" -C /data .
done
```

### 2.3. Lịch chạy & Chính sách lưu giữ (Retention)
- **Cron hàng ngày** lúc `02:30` giờ Việt Nam (`30 2 * * *`), đồng bộ bản sao ra lưu trữ ngoài VPS (off-site S3 / Google Drive / server phụ) để chống mất dữ liệu khi hỏng đĩa VPS.
- **Retention khuyến nghị**: giữ **7 bản ngày gần nhất** + **4 bản tuần gần nhất** (`find /var/backups/rikkei-jobs -maxdepth 1 -mtime +30 -exec rm -rf {} +`).
- **Pre-deploy snapshot**: Bắt buộc chạy backup nhanh trước khi áp dụng migration có thay đổi lớn (`DROP` / chuyển đổi dữ liệu).

---

## 3. Quy trình Khôi phục (Restore)

### 3.1. Khôi phục một database cụ thể (ví dụ `learning_db`)
```bash
# 1. Dừng riêng service sở hữu DB để giải phóng toàn bộ kết nối
docker compose --env-file .env.prod -f docker-compose.prod.yml stop learning-service

# 2. Kiểm tra checksum bản backup trước khi nạp
(cd "$BACKUP_DIR" && sha256sum -c SHA256SUMS --ignore-missing)

# 3. Khôi phục bằng pg_restore (--clean --if-exists để ghi đè sạch)
cat "$BACKUP_DIR/learning_db.dump" | docker exec -i rikkei-job-project-postgres-1 \
  pg_restore -U "${POSTGRES_USER:-postgres}" -d learning_db --clean --if-exists --no-owner

# 4. Khởi động lại service và xác minh health
docker compose --env-file .env.prod -f docker-compose.prod.yml start learning-service
docker logs rikkei-job-project-learning-service-1 --tail 50
```

### 3.2. Khôi phục volume uploads
```bash
docker run --rm \
  -v "rikkei-job-project_profile-uploads:/data" \
  -v "$BACKUP_DIR:/backup:ro" \
  alpine sh -c "rm -rf /data/* && tar xzf /backup/profile-uploads.tar.gz -C /data"
```

---

## 4. Kiểm tra định kỳ & Xác minh sau khôi phục

Sau khi restore (hoặc định kỳ mỗi tháng trên môi trường staging/container PostgreSQL tạm), bắt buộc kiểm tra 4 hạng mục:
1. **Toàn vẹn file backup**: `sha256sum -c SHA256SUMS` đạt `OK`.
2. **Trạng thái Flyway**: `SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;` trên từng DB đều có `success = true`.
3. **Số lượng bản ghi cốt lõi**: đối chiếu `COUNT(*)` các bảng chính (`users`, `candidate_profiles`, `jobs`, `recruitments`, `enrollments`, `audit_logs`) so với trước sự cố.
4. **Smoke test API**: gọi `/actuator/health` toàn bộ 11 service đạt `UP` và kiểm thử đăng nhập, xem hồ sơ, xem JD, tải 1 tệp từ volume uploads.
