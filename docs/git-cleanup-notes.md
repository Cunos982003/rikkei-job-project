# Lưu ý dọn dẹp Git & Docker Ignore

## 1. Các file đã được track sẵn trong Git index

`.gitignore` chỉ có tác dụng với file mới chưa được track. Qua kiểm tra `git ls-files`, các file/thư mục dưới đây đã từng được commit vào Git nên vẫn tiếp tục bị theo dõi cho tới khi gỡ khỏi Git index:

- `docker-build-recruitment/app.jar`
- `logs/*.log.gz` (`api-gateway`, `auth-service`, `job-service`, `learning-service`, `notification-service`, `recruitment-service`)
- `uploads/recruitments/*` (PDF và video recording `.mp4`, `.webm`)
- `scratch/enrich_lms_students.js`
- `check_braces.js`
- `check_braces2.js`

### Lệnh gỡ khỏi Git index (vẫn giữ file trên máy)

```powershell
git rm -r --cached docker-build-recruitment logs uploads scratch check_braces.js check_braces2.js
git commit -m "chore: untrack local build artifacts, logs, uploads, and scratch scripts"
```

> **Lưu ý**: Lệnh trên chỉ xóa file khỏi các commit tiếp theo. Nếu muốn xóa hẳn các file dung lượng lớn (như `.jar`, `.mp4`, `.webm`) khỏi lịch sử commit cũ, cần dùng `git filter-repo` và force-push theo quy trình của nhóm.

---

## 2. File untracked cần cân nhắc

- `backend/recruitment-service/recruitment-service-inapp-notifications.md`: file ghi chú cục bộ chưa track; nên xóa hoặc di chuyển vào `docs/` nếu muốn lưu trữ lâu dài.

---

## 3. Tóm tắt các nhóm đã thêm vào `.gitignore` và `.dockerignore`

- **`.gitignore`**:
  - AI / tool nội bộ & script tạm: `.gemini/`, `scratch/`, `check_braces*.js`
  - Upload & build staging: `uploads/`, `**/uploads/`, `docker-build-*/`, `target/`, `*.iml`, `*.tmp`, `*.bak`
  - Python (`ai_career_service`): `__pycache__/`, `*.py[cod]`, `*$py.class`, `.pytest_cache/`, `.venv/`, `venv/`
- **`.dockerignore`**:
  - Git / IDE / AI tooling / docs: `.github`, `.gemini`, `.agents`, `.superpowers`, `graphify-out`, `docs`, `scratch`, `check_braces*.js`
  - Cache & artifact build: `.gradle-home`, `**/.gradle-home`, `**/target`, `**/dist-ssr`, `docker-build-*`
  - Python: `**/__pycache__`, `**/*.py[cod]`, `**/.pytest_cache`, `**/.venv`, `**/venv`
  - Logs & uploads: `**/logs`, `**/*.log.gz`, `uploads`, `**/uploads`
