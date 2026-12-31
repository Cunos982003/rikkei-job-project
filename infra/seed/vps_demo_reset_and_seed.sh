#!/usr/bin/env bash
# =============================================================================
# VPS DEMO DATA RESET & SEED ORCHESTRATOR — RIKKEI JOBS (Demo 04/01/2027)
# =============================================================================
# Cách dùng (chạy từ thư mục gốc repo trên VPS):
#   bash infra/seed/vps_demo_reset_and_seed.sh
#
# Tùy chọn biến môi trường:
#   ENV_FILE=.env.prod
#   COMPOSE_FILE=docker-compose.prod.yml
#   CREATE_GOLDEN_SNAPSHOT=yes   (tự backup snapshot sạch sau khi verify pass)
#   CONFIRM_RESET=RESET-DEMO-2027
# =============================================================================
set -euo pipefail

ENV_FILE="${ENV_FILE:-.env.prod}"
IMAGE_TAGS_FILE="${IMAGE_TAGS_FILE:-.env.image-tags}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
SEED_DIR="infra/seed"
BACKUP_ROOT="${BACKUP_ROOT:-/var/backups/rikkei-jobs}"
STAMP="$(date +%Y%m%d_%H%M%S)"
BACKUP_DIR="${BACKUP_ROOT}/pre_demo_reset_${STAMP}"
DBS=(auth_db profile_db job_db assessment_db recruitment_db learning_db evidence_db ai_db notification_db audit_db)
APP_SERVICES=(api-gateway auth-service profile-service job-service recruitment-service learning-service ai-career-service notification-service evidence-service assessment-service audit-service frontend)
PROJECT_RAW="${COMPOSE_PROJECT_NAME:-$(basename "$(pwd)")}"
VOLUME_PREFIX="$(printf '%s' "$PROJECT_RAW" | tr '[:upper:]' '[:lower:]' | sed 's/[^a-z0-9_-]//g')"

if [ ! -f "$ENV_FILE" ]; then
  echo "ERROR: Không tìm thấy $ENV_FILE" >&2
  exit 1
fi
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

POSTGRES_USER="${POSTGRES_USER:-postgres}"
POSTGRES_ADMIN_DB="${POSTGRES_DB:-postgres}"
COMPOSE_CMD=(docker compose --env-file "$ENV_FILE")
if [ -f "$IMAGE_TAGS_FILE" ]; then
  COMPOSE_CMD+=(--env-file "$IMAGE_TAGS_FILE")
fi
COMPOSE_CMD+=(-f "$COMPOSE_FILE")

POSTGRES_CONTAINER="$("${COMPOSE_CMD[@]}" ps -q postgres)"
REDIS_CONTAINER="$("${COMPOSE_CMD[@]}" ps -q redis)"
if [ -z "$POSTGRES_CONTAINER" ] || [ -z "$REDIS_CONTAINER" ]; then
  echo "ERROR: Container postgres hoặc redis chưa chạy!" >&2
  exit 1
fi

echo "=================================================================="
echo "  RIKKEI JOBS — VPS DEMO DATA RESET & SEED (Demo 04/01/2027)"
echo "  Project prefix: ${VOLUME_PREFIX} | Backup: ${BACKUP_DIR}"
echo "  LƯU Ý: Sẽ XÓA dữ liệu nghiệp vụ 10 DB (gồm reset trắng audit_db),"
echo "         CHỈ GIỮ password_hash của ducanhn2810@gmail.com và cấu hình sống."
echo "=================================================================="
if [ "${CONFIRM_RESET:-}" != "RESET-DEMO-2027" ]; then
  read -r -p "Nhập đúng 'RESET-DEMO-2027' để tiếp tục: " ANSWER
  if [ "$ANSWER" != "RESET-DEMO-2027" ]; then
    echo "Đã hủy thao tác."
    exit 1
  fi
fi

# Temp file bảo mật chứa bcrypt hash live của ducanhn2810@gmail.com
HASH_FILE="$(mktemp)"
chmod 600 "$HASH_FILE"
cleanup() {
  if [ -f "$HASH_FILE" ]; then
    if command -v shred >/dev/null 2>&1; then shred -u "$HASH_FILE" 2>/dev/null || rm -f "$HASH_FILE"; else rm -f "$HASH_FILE"; fi
  fi
}
trap cleanup EXIT

echo ">>> [1/11] Pre-flight check..."
df -h /var/lib/docker "$BACKUP_ROOT" 2>/dev/null || df -h /
for d in profile-uploads job-uploads recruitment-uploads; do
  if [ ! -d "${SEED_DIR}/assets/${d}" ]; then
    echo "ERROR: Thiếu thư mục tài sản mẫu ${SEED_DIR}/assets/${d}" >&2
    exit 1
  fi
done
if command -v pm2 >/dev/null 2>&1; then
  pm2 describe rikkei-mock >/dev/null 2>&1 || echo "WARN: Không thấy PM2 process rikkei-mock (sẽ kiểm tra ở bước restart)."
fi

echo ">>> [2/11] Xác định Docker volumes, UID/GID non-root & backup 10 DB + globals + 3 volumes -> ${BACKUP_DIR}..."
resolve_volume() {
  local svc="$1" dest="$2" fallback="$3" cid name=""
  cid="$("${COMPOSE_CMD[@]}" ps -a -q "$svc" 2>/dev/null || true)"
  if [ -n "$cid" ]; then
    name="$(docker inspect --format "{{range .Mounts}}{{if eq .Destination \"${dest}\"}}{{.Name}}{{end}}{{end}}" "$cid" 2>/dev/null || true)"
  fi
  if [ -z "$name" ]; then
    name="${VOLUME_PREFIX}_${fallback}"
  fi
  if ! docker volume inspect "$name" >/dev/null 2>&1; then
    echo "ERROR: Không tìm thấy Docker volume '${name}' cho ${svc}:${dest}!" >&2
    exit 1
  fi
  echo "$name"
}

resolve_owner() {
  local svc="$1" cid img uid gid out
  cid="$("${COMPOSE_CMD[@]}" ps -q "$svc" 2>/dev/null || true)"
  if [ -n "$cid" ]; then
    uid="$(docker exec "$cid" id -u 2>/dev/null || true)"
    gid="$(docker exec "$cid" id -g 2>/dev/null || true)"
    if [[ "$uid" =~ ^[0-9]+$ ]] && [[ "$gid" =~ ^[0-9]+$ ]] && [ "$uid" != "0" ]; then
      echo "${uid}:${gid}"
      return 0
    fi
  fi
  cid="$("${COMPOSE_CMD[@]}" ps -a -q "$svc" 2>/dev/null || true)"
  if [ -n "$cid" ]; then
    img="$(docker inspect --format '{{.Config.Image}}' "$cid" 2>/dev/null || true)"
    if [ -n "$img" ]; then
      out="$(docker run --rm --entrypoint sh "$img" -c 'printf "%s:%s" "$(id -u)" "$(id -g)"' 2>/dev/null || true)"
      if [[ "$out" =~ ^[0-9]+:[0-9]+$ ]] && [[ "$out" != 0:* ]]; then
        echo "$out"
        return 0
      fi
    fi
  fi
  echo ""
}

PROFILE_VOL="$(resolve_volume profile-service /app/uploads profile-uploads)"
JOB_VOL="$(resolve_volume job-service /app/uploads/logos job-uploads)"
RECRUITMENT_VOL="$(resolve_volume recruitment-service /app/uploads/recruitments recruitment-uploads)"
PROFILE_OWNER="$(resolve_owner profile-service)"
JOB_OWNER="$(resolve_owner job-service)"
RECRUITMENT_OWNER="$(resolve_owner recruitment-service)"
echo "Volumes: profile=${PROFILE_VOL} (${PROFILE_OWNER:-auto}) | job=${JOB_VOL} (${JOB_OWNER:-auto}) | recruitment=${RECRUITMENT_VOL} (${RECRUITMENT_OWNER:-auto})"

mkdir -p "$BACKUP_DIR"
for db in "${DBS[@]}"; do
  docker exec "$POSTGRES_CONTAINER" pg_dump -U "$POSTGRES_USER" -Fc -d "$db" > "${BACKUP_DIR}/${db}.dump"
done
docker exec "$POSTGRES_CONTAINER" pg_dumpall -U "$POSTGRES_USER" --globals-only > "${BACKUP_DIR}/globals.sql"
backup_vol() {
  local key="$1" full_vol="$2"
  docker run --rm -v "${full_vol}:/data:ro" -v "${BACKUP_DIR}:/backup" alpine \
    tar czf "/backup/${key}.tar.gz" -C /data .
}
backup_vol profile-uploads "$PROFILE_VOL"
backup_vol job-uploads "$JOB_VOL"
backup_vol recruitment-uploads "$RECRUITMENT_VOL"
(cd "$BACKUP_DIR" && sha256sum *.dump globals.sql > SHA256SUMS)
echo "Backup OK: $BACKUP_DIR"

echo ">>> [3/11] Trích xuất password_hash live của ducanhn2810@gmail.com..."
HASH_RE='^(\{argon2\}\$argon2(id|i|d)?\$|\{bcrypt\}\$2[aby]\$|\$2[aby]\$)'
docker exec "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d auth_db -At \
  -c "SELECT password_hash FROM users WHERE lower(email) = 'ducanhn2810@gmail.com' LIMIT 1;" > "$HASH_FILE"
DUCANH_HASH="$(tr -d '\r\n' < "$HASH_FILE")"
if [ -z "$DUCANH_HASH" ]; then
  echo "WARN: Không thấy ducanhn2810@gmail.com trong auth_db sống (có thể do lần chạy trước dừng giữa chừng). Tìm trong backup ${BACKUP_ROOT}/pre_demo_reset_*/auth_db.dump..."
  for dump in $(ls -1dt "${BACKUP_ROOT}"/pre_demo_reset_*/auth_db.dump 2>/dev/null || true); do
    CANDIDATE_HASH="$(
      docker exec -i "$POSTGRES_CONTAINER" pg_restore --data-only --table=users -f - < "$dump" 2>/dev/null \
        | grep -i 'ducanhn2810@gmail\.com' \
        | grep -Eo '(\{argon2\}\$argon2(id|i|d)?\$[^[:space:]]+|\{bcrypt\}\$2[aby]\$[^[:space:]]+|\$2[aby]\$[^[:space:]]+)' \
        | head -n1 || true
    )"
    if [ -n "$CANDIDATE_HASH" ] && [[ "$CANDIDATE_HASH" =~ $HASH_RE ]]; then
      DUCANH_HASH="$CANDIDATE_HASH"
      printf '%s' "$DUCANH_HASH" > "$HASH_FILE"
      echo "Đã khôi phục password_hash hợp lệ từ backup: $dump"
      break
    fi
  done
fi
if [ -z "$DUCANH_HASH" ]; then
  echo "ERROR: Không tìm thấy tài khoản ducanhn2810@gmail.com trong auth_db sống lẫn backup ${BACKUP_ROOT}/pre_demo_reset_*/auth_db.dump!" >&2
  exit 1
fi
if [[ ! "$DUCANH_HASH" =~ $HASH_RE ]]; then
  echo "ERROR: password_hash của ducanhn2810@gmail.com không thuộc định dạng argon2/bcrypt hợp lệ (len=${#DUCANH_HASH})!" >&2
  exit 1
fi
echo "Đã capture hash hợp lệ (độ dài ${#DUCANH_HASH} ký tự)."

echo ">>> [4/11] Dừng tạm 11 microservice & frontend..."
"${COMPOSE_CMD[@]}" stop "${APP_SERVICES[@]}"

echo ">>> [5/11] Reset sạch dữ liệu nghiệp vụ cả 10 DB (bảo toàn config & triggers)..."
docker exec -i "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$POSTGRES_ADMIN_DB" -v ON_ERROR_STOP=1 -v ALLOW_DEMO_RESET=yes \
  < "${SEED_DIR}/reset_demo_data.sql"

echo ">>> [6/11] Nạp 12 file demo seed theo thứ tự DAG..."
run_seed() {
  local db="$1" file="$2"
  echo "    -> ${db} <= ${file}"
  if [ "$db" = "auth_db" ] || [ "$db" = "recruitment_db" ]; then
    docker exec -i "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$db" \
      -v ON_ERROR_STOP=1 -v "ducanh_password_hash=${DUCANH_HASH}" < "${SEED_DIR}/demo/${file}"
  else
    docker exec -i "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$db" \
      -v ON_ERROR_STOP=1 < "${SEED_DIR}/demo/${file}"
  fi
}
run_seed auth_db         01_auth_db.sql
run_seed job_db          02_job_db_companies.sql
run_seed profile_db      03_profile_db.sql
run_seed job_db          04_job_db_jobs_and_ioc.sql
run_seed assessment_db   05_assessment_db.sql
run_seed job_db          06_job_db_match_scores.sql
run_seed recruitment_db  07_recruitment_db.sql
run_seed learning_db     08_learning_db.sql
run_seed evidence_db     09_evidence_db.sql
run_seed ai_db           10_ai_db.sql
run_seed notification_db 11_notification_db.sql
run_seed audit_db        12_audit_db.sql

# Xóa ngay bcrypt hash khỏi đĩa & bộ nhớ shell
unset DUCANH_HASH
cleanup

echo ">>> [7/11] Nạp file PDF/PNG mẫu vào 3 Docker upload volumes (giữ quyền ghi cho non-root app user)..."
seed_vol() {
  local key="$1" full_vol="$2" owner="$3"
  docker run --rm -v "${full_vol}:/data" -v "$(pwd)/${SEED_DIR}/assets/${key}:/src:ro" alpine \
    sh -c '
      set -eu
      KEY="$1"
      FULL_VOL="$2"
      TARGET_OWNER="$3"
      OWNER="${TARGET_OWNER:-}"
      if [ -z "$OWNER" ]; then
        OWNER="$(stat -c "%u:%g" /data)"
      fi
      rm -rf /data/* /data/.[!.]* /data/..?* 2>/dev/null || true
      cp -a /src/. /data/
      if [ "$OWNER" != "0:0" ]; then
        chown -R "$OWNER" /data
        chmod -R u+rwX,go+rX /data
      else
        echo "WARN: Không xác định được UID/GID non-root cho ${KEY} (đang là 0:0) — kiểm tra quyền ghi thủ công!" >&2
        chmod -R a+rX /data
      fi
      echo "    -> ${KEY} (${FULL_VOL}, owner=${OWNER}): $(find /data -type f | wc -l) files"
    ' _ "$key" "$full_vol" "$owner"
}
seed_vol profile-uploads "$PROFILE_VOL" "$PROFILE_OWNER"
seed_vol job-uploads "$JOB_VOL" "$JOB_OWNER"
seed_vol recruitment-uploads "$RECRUITMENT_VOL" "$RECRUITMENT_OWNER"

echo ">>> [8/11] Flush Redis cache & sessions..."
if [ -n "${REDIS_PASSWORD:-}" ]; then
  docker exec -e "REDISCLI_AUTH=${REDIS_PASSWORD}" "$REDIS_CONTAINER" redis-cli FLUSHDB
else
  docker exec "$REDIS_CONTAINER" redis-cli FLUSHDB
fi

echo ">>> [9/11] Restart PM2 rikkei-mock (reload mock/data/*.json, giữ nguyên env PM2 từ deploy.yml)..."
if command -v pm2 >/dev/null 2>&1; then
  pm2 restart rikkei-mock || echo "WARN: pm2 restart rikkei-mock thất bại, vui lòng kiểm tra thủ công!"
else
  echo "WARN: pm2 không có trong PATH — nhớ restart rikkei-mock thủ công nếu mock/data đã cập nhật!"
fi

echo ">>> [10/11] Kiểm chứng 10 DB & tạo Golden Demo Snapshot (trước khi khởi động lại services)..."
docker exec -i "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$POSTGRES_ADMIN_DB" -v ON_ERROR_STOP=1 \
  < "${SEED_DIR}/verify_demo_data.sql"

if [ "${CREATE_GOLDEN_SNAPSHOT:-no}" = "yes" ]; then
  GOLDEN_DIR="${BACKUP_ROOT}/golden_demo_20270104"
  echo ">>> Tạo Golden Demo Snapshot (cold consistent) tại ${GOLDEN_DIR}..."
  mkdir -p "$GOLDEN_DIR"
  for db in "${DBS[@]}"; do
    docker exec "$POSTGRES_CONTAINER" pg_dump -U "$POSTGRES_USER" -Fc -d "$db" > "${GOLDEN_DIR}/${db}.dump"
  done
  snapshot_vol() {
    local key="$1" full_vol="$2"
    docker run --rm -v "${full_vol}:/data:ro" -v "${GOLDEN_DIR}:/backup" alpine \
      tar czf "/backup/${key}.tar.gz" -C /data .
  }
  snapshot_vol profile-uploads "$PROFILE_VOL"
  snapshot_vol job-uploads "$JOB_VOL"
  snapshot_vol recruitment-uploads "$RECRUITMENT_VOL"
  (cd "$GOLDEN_DIR" && sha256sum *.dump > SHA256SUMS)
  echo "Golden Snapshot OK: $GOLDEN_DIR"
fi

echo ">>> [11/11] Khởi động lại app services..."
"${COMPOSE_CMD[@]}" start "${APP_SERVICES[@]}"

echo ">>> HOÀN TẤT! Chờ các service chuyển healthy (kiểm tra docker compose ps) rồi test CV PDF, chứng chỉ, WebRTC và AI."
