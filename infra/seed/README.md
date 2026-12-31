# Bộ Script Demo Data Reset & Seeding — Rikkei Jobs (Demo 04/01/2027)

Thư mục `infra/seed/` hiện bổ sung bộ script **data-only** chuẩn hóa cho buổi demo tổng kết ngày **04/01/2027** trên VPS (`docker-compose.prod.yml` + PM2 `rikkei-mock`).

## Thành phần chính

- `reset_demo_data.sql`: dọn sạch dữ liệu nghiệp vụ cả **10 database** (bảo toàn `flyway_schema_history`, `prometheus_exporter`, `system_settings`, `score_source_weights`, `skills`, `skill_mappings`, `score_weights`, `badge_rules`, `evaluation_templates`, `evaluation_criteria`, `internship_batches`, `email_templates`, `ai_config`). Tạm tắt & bật lại 2 trigger `BEFORE TRUNCATE` trên `audit_db`.
- `demo/01_auth_db.sql` .. `demo/12_audit_db.sql`: 12 file seed theo đúng thứ tự DAG, không chứa DDL (`CREATE TABLE`), toàn bộ ID liên kết chéo đồng bộ, mốc thời gian an toàn qua đêm cho ngày demo `04/01/2027`, AI quota ngày `2026-12-31` & `2027-01-04` = `0`, và các lịch phỏng vấn `.test` đã pre-mark `reminded_24h_at`/`reminded_1h_at`.
- `assets/`: file PDF & PNG mẫu hợp lệ (không có SVG/HTML) ánh xạ 1-1 vào 3 Docker volumes (`profile-uploads`, `job-uploads`, `recruitment-uploads`).
- `verify_demo_data.sql`: kiểm tra số dòng, `owner_hr_id`, deadline/offer/lịch PV, `ai_usage` = 0, và xác nhận trigger `audit_db` đang `ENABLED` (`tgenabled = 'O'`).
- `vps_demo_reset_and_seed.sh`: script trọn gói chạy trên VPS (Backup → Capture `password_hash` của `ducanhn2810@gmail.com` → Stop → Reset → Seed → Nạp file mẫu → Flush Redis → Restart PM2 `rikkei-mock` → Start → Verify → Tùy chọn `CREATE_GOLDEN_SNAPSHOT=yes`).

## Thực thi trên VPS

```bash
cd /path/to/rikkei-job-project
CREATE_GOLDEN_SNAPSHOT=yes bash infra/seed/vps_demo_reset_and_seed.sh
```

> Lưu ý: không commit file `password_hash` live của VPS lên Git; script tự động lưu tạm bằng `mktemp` (`chmod 600`) và xóa ngay sau khi nạp xong `auth_db` & `recruitment_db`.

## Bảng tài khoản Demo (mật khẩu chung: `Test@123`, trừ `ducanhn2810@gmail.com` giữ mật khẩu live)

| Vai trò | Email | Kịch bản chính |
|---|---|---|
| Admin | `admin1@rikkeijobs.test` | Dashboard, System Settings, AI Governance (có log Prompt Injection bị chặn), Audit Log, Announcements |
| Staff | `staff1@rikkeijobs.test` | Duyệt hồ sơ `candidate7`, duyệt 2 JD `PENDING`, IOC 2 chiều, khiếu nại chờ tiếp nhận |
| Mentor | `mentor1@rikkeijobs.test` | Phiếu `candidate4` (`DRAFT`), khiếu nại `candidate6` (`ASSIGNED_TO_MENTOR`), đề xuất Private JD IOC-2027-B1 |
| HR (cty 1) | `hr1@rikkeijobs.test` | JD `PUBLIC`/`PRIVATE`, Kanban PV, **HOST phòng WebRTC `04/01/2027 10:00` (dự phòng `15:00`)** cùng `candidate2`, Offer `SENT` (`candidate3`) |
| HR (cty 1, riêng) | `ducanhn2810@gmail.com` | Phân tách `owner_hr_id` (`j-pub-03`, `r-05` `candidate9`), nhận email SMTP thật |
| HR (cty 2) | `hr2@rikkeijobs.test` | Yêu cầu mở liên hệ `PENDING` (`candidate2`), đề xuất Private JD `PENDING` |
| Candidate 1 | `candidate1@rikkeijobs.test` | Java Backend nổi bật, 2 CV PDF thật, 2 chứng chỉ (PDF/PNG thật), chọn 3 slot PV, báo sai `OPEN`, AI Chat/Draft/Practice |
| Candidate 2 | `candidate2@rikkeijobs.test` | Frontend React, **phòng WebRTC live `04/01/2027 10:00` (dự phòng `15:00`)**, duyệt mở liên hệ `hr2` |
| Candidate 3 | `candidate3@rikkeijobs.test` | Fullstack xuất sắc, **Offer `SENT` (hạn `15/01/2027`)**, LMS hoàn tất |
| Candidate 4 | `candidate4@rikkeijobs.test` | **Skill Gap & Learning Path** (Docker/Spring Boot/SQL) |
| Candidate 5 | `candidate5@rikkeijobs.test` | Đã **`HIRED`**, so sánh Mentor Verified vs Self Assessment |
| Candidate 6 | `candidate6@rikkeijobs.test` | Đang thực tập **IOC-2026-B2** (`PLACED`), có khiếu nại `ASSIGNED_TO_MENTOR` |
| Candidate 7 | `candidate7@rikkeijobs.test` | Hồ sơ **`PENDING`** chờ Staff duyệt công khai |
| Candidate 8 | `candidate8@rikkeijobs.test` | Hồ sơ **`PRIVATE`** (HR không thấy), đơn `REJECTED` & `WITHDRAWN` |
| Candidate 9 | `candidate9@rikkeijobs.test` | Ứng tuyển JD của `ducanhn2810@gmail.com`, báo sai `FORWARDED_TO_MENTOR` |
| Candidate 10 | `candidate10@rikkeijobs.test` | Hồ sơ **`REJECTED`**, lịch sử khiếu nại **`EXECUTED`** |

## Lưu ý ngày Demo (04/01/2027)

- **Tuyệt đối không** đăng nhập SSO qua Mock Portal bằng `std-015` / `std-040` (được giữ lại trong `mock/data/users.json` chỉ để tương thích `mock/test.js` & `mock/portal.js`).
- Nếu đã diễn tập làm đổi trạng thái (chốt slot, accept offer, duyệt hồ sơ, dùng hết quota AI Practice), khôi phục lại từ `/var/backups/rikkei-jobs/golden_demo_20270104/` trước giờ trình diễn khoảng 30 phút.
- Đăng nhập đổi qua lại giữa 5 role nên cách nhau vài giây để tránh chạm rate limit `20 auth req/phút/IP` của API Gateway.
