# [AD-01] Dashboard tổng quan quản trị (`/admin/dashboard`)

## 1. Mục tiêu
Trang chủ Admin (`/admin/dashboard`) tổng hợp KPI toàn nền tảng, biểu đồ xu hướng ứng tuyển & tỷ lệ chuyển đổi (tuần/tháng), và danh sách cảnh báo nghiệp vụ cần xử lý. Nếu một service phụ thuộc lỗi hoặc timeout, chỉ khối dữ liệu tương ứng hiển thị trạng thái `degraded: true` — các khối khác vẫn hiển thị bình thường.

## 2. Kiến trúc & Các thay đổi chính

### Backend
- **`auth-service`**:
  - `GET /api/v1/auth/internal/users/stats` (`InternalUserLookupController`): Thống kê tổng số user theo `role` (`CANDIDATE`, `HR`, `MENTOR`, `STAFF`, `ADMIN`), theo `status` (`ACTIVE`, `LOCKED`), và danh sách tối đa 5 tài khoản bị khóa gần nhất. Bảo vệ bằng `X-Internal-Service-Token` / `ROLE_INTERNAL_SERVICE`.
- **`job-service`**:
  - `GET /api/v1/jobs/internal/admin-stats?stalePendingHours=48` (`InternalJobAdminStatsController`): Thống kê doanh nghiệp (`ACTIVE`, `LOCKED`), tin tuyển dụng theo trạng thái (`DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `CLOSED`, `EXPIRED`), và số lượng tin `PENDING` tồn đọng quá ngưỡng giờ. Bảo vệ bằng `X-Internal-Service-Token` / `ROLE_ADMIN`.
- **`ai_career_service`**:
  - `GET /internal/v1/ai/stats?windowHours=24` (`InternalAiStatsController`): Thống kê tổng lượt gọi AI, `okCount`, `errorCount`, `blockedCount`, `fallbackCount` và `fallbackRatePercent` trong cửa sổ thời gian. Bảo vệ bằng `X-Internal-Service-Token`.
- **`recruitment-service`** (Aggregator cho Admin Dashboard):
  - `GET /api/v1/admin/dashboard/summary`: Gọi song song `auth-service`, `job-service`, `ai_career_service` và truy vấn cục bộ `recruitment-service` với timeout `app.admin-dashboard.upstream-timeout-ms` (`3000ms`), trả `degraded: true` cho từng khối lỗi, cache TTL `45s` (`app.admin-dashboard.cache-ttl-seconds`, nằm trong ngưỡng 30–60s).
  - `GET /api/v1/admin/dashboard/trends?range=week|month`: Thống kê đơn ứng tuyển, vào vòng phỏng vấn, offer, nhận việc và tỷ lệ chuyển đổi theo 7 ngày (`week`) hoặc 30 ngày chia 5 tuần (`month`).
  - `GET /api/v1/admin/dashboard/alerts`: Tổng hợp cảnh báo tồn đọng tin `PENDING`, tồn đọng đơn `SUBMITTED/SCREENING`, Offer quá hạn, AI fallback cao và tài khoản bị khóa theo ngưỡng config `app.admin-dashboard.alerts.*`, kèm `actionUrl`.
  - Phân quyền: Chỉ `ROLE_ADMIN` (`SecurityConfig` + `@PreAuthorize("hasRole('ADMIN')")`); role khác nhận `403`.
- **`api-gateway`**:
  - Route `recruitment-admin-dashboard` định tuyến `/api/v1/admin/dashboard/**` và `/admin/dashboard/**` tới `recruitment-service`.

### Frontend
- `frontend/src/api/endpoints/admin-dashboard.api.ts`
- `frontend/src/pages/admin/AdminDashboardPage.tsx`:
  - 5 thẻ KPI (Người dùng, Doanh nghiệp, Tin tuyển dụng, Ứng tuyển/Phỏng vấn/Offer, AI Health) có trạng thái loading, degraded riêng từng khối và empty state.
  - Biểu đồ xu hướng & tỷ lệ chuyển đổi (`recharts`) chuyển đổi nhanh `Tuần (7 ngày)` / `Tháng (30 ngày)`.
  - Khối cảnh báo cần xử lý kèm badge nguồn (`Auth`, `Job`, `Recruitment`, `AI`), ngưỡng config và link điều hướng xử lý (`/staff/jobs`, `/staff/reports`, `/admin/ai-logs`, `/admin/users`).
- Cập nhật `AppRoutes.tsx`, `Sidebar.tsx`, `AppHeader.tsx` để `/admin/dashboard` là trang chủ của `ADMIN`.

### OpenAPI
- `docs/api/openapi/recruitment-service-ad01.yaml`

## 3. Cấu hình & Ngưỡng cảnh báo (không tạo bảng mới)
```yaml
app:
  admin-dashboard:
    cache-ttl-seconds: 45
    upstream-timeout-ms: 3000
    timezone: Asia/Ho_Chi_Minh
    alerts:
      stale-pending-jobs-hours: 48
      stale-applications-hours: 72
      ai-window-hours: 24
      ai-fallback-rate-threshold-percent: 15.0
      ai-min-samples: 5
      locked-accounts-threshold: 1
```

## 4. Cách chạy & Kiểm thử

### Chạy unit & integration test Backend
```powershell
cd backend/recruitment-service; .\gradlew.bat test --tests "*AdminDashboard*"
cd backend/auth-service; .\gradlew.bat test --tests "*InternalUserLookupControllerStatsTest*"
cd backend/job-service; .\gradlew.bat test --tests "*InternalJobAdminStatsControllerTest*"
cd ai_career_service; .\gradlew.bat test --tests "*InternalAiStatsControllerTests*"
```

### Kiểm tra Frontend
```powershell
cd frontend
npm run lint
npx tsc --noEmit
```

## 5. Đối chiếu số liệu & Nghiệm thu
- **Đối chiếu DB**:
  ```sql
  -- Trong auth_db: tổng user theo role khớp với users.byRole trên /admin/dashboard/summary
  SELECT role, COUNT(*) FROM users GROUP BY role;
  SELECT status, COUNT(*) FROM users GROUP BY status;

  -- Trong job_db: số tin theo trạng thái khớp với jobs.pending / approved / closed
  SELECT status, COUNT(*) FROM jobs GROUP BY status;
  SELECT status, COUNT(*) FROM companies GROUP BY status;

  -- Trong recruitment_db: tổng đơn và từng giai đoạn khớp với recruitment block
  SELECT status, COUNT(*) FROM recruitments GROUP BY status;
  SELECT status, COUNT(*) FROM offers GROUP BY status;
  ```
- **Cache**: Gọi `GET /api/v1/admin/dashboard/summary` lần 1 trả `"cached": false`; gọi lại trong 45 giây trả `"cached": true` và không gọi HTTP sang `auth-service` / `job-service` / `ai-career-service`.
- **Degraded**: Khi tắt hoặc chặn 1 service (ví dụ `ai-career-service` hoặc `auth-service`), khối tương ứng trả `"degraded": true`, các khối còn lại vẫn hiển thị số liệu bình thường.
- **Phân quyền**: Token `CANDIDATE` / `HR` / `STAFF` / `MENTOR` gọi API `/api/v1/admin/dashboard/*` trả về HTTP `403`, vào route `/admin/dashboard` trên FE bị điều hướng sang `/unauthorized`.
- **Ảnh màn hình đính kèm khi mở PR**:
  - `[ ]` Trạng thái bình thường (KPI + Biểu đồ Tuần/Tháng + Cảnh báo)
  - `[ ]` Trạng thái 1 service bị tắt (`degraded: true` trên khối tương ứng)
  - `[ ]` Trạng thái Empty state (chưa có dữ liệu / không có cảnh báo)

