# Danh sách chức năng dành cho Admin — Rikkei Job Project

Tài liệu này tổng hợp toàn bộ chức năng **Admin (`ADMIN`)** nên có / phải có trong dự án, đối chiếu trực tiếp với hiện trạng codebase (`auth-service`, `audit-service`, `notification-service`, `ai_career_service`, `frontend`) và phân nhóm rõ ràng theo mức độ ưu tiên.

---

## 1. Tổng quan hiện trạng Role `ADMIN`

| Nhóm chức năng | Trạng thái hiện tại | Vị trí trong dự án |
| :--- | :--- | :--- |
| Danh mục kỹ năng & trọng số (`/admin/skills`) | **Đã có** | `AdminSkillsPage` |
| Quản lý Huy hiệu (`/admin/badges`) | **Đã có** | `AdminBadgesPage` |
| Cấu hình AI (`/admin/ai-config`) | **Đã có** | `AdminAiConfigPage`, `AdminAiController` |
| Nhật ký AI (`/admin/ai-logs`) | **Đã có** | `AdminAiLogsPage`, `AdminAiController` |
| Đồng bộ dữ liệu LMS (`/staff/sync`) | **Đã có (dùng chung Staff)** | `StaffSyncPage` |
| Giám sát VPS / Metrics / Logs / Alerting | **Đã có (trong App + Grafana)** | `AdminMonitoringPage` (`/admin/monitoring`) + Grafana (`monitoring-rikkei-job.duckdns.org`) |
| Báo sai bằng chứng (`/admin/overrides`) | **Đã có** | `AdminOverridesPage` (`evidence-service` + `ViolationReportModal` ở `CandidateJobDetailPage`) |
| Nhật ký Audit Log (`/admin/audit-logs`) | **Đã có** | `AdminAuditLogsPage` (`audit-service`) |
| Quản lý người dùng & phân quyền (`/admin/users`) | **Đã có** | `AdminUsersPage` (`auth-service`) |
| Tham số vận hành (`/admin/settings`) | **Đã có** | `AdminSettingsPage` (`auth-service` / `ai-career-service`) |
| Dashboard tổng quan Admin (`/admin/dashboard`) | **Chưa có** | — |
| Gửi thông báo toàn hệ thống (`SYSTEM_ANNOUNCEMENT`) | **Chưa có UI/API Admin** | `NotificationType.SYSTEM_ANNOUNCEMENT` đã có sẵn (+ Audit Log `SYSTEM_ANNOUNCEMENT_SENT`) |

---

## 2. Các chức năng PHẢI CÓ (Ưu tiên cao — Bắt buộc cho vận hành)

### 2.1. Quản lý tài khoản người dùng & Phân quyền (`/admin/users`)
- **Lý do bắt buộc**: Hiện `auth-service` (`HrAccountAdminController`) chỉ quản lý tài khoản `HR`; Admin chưa có công cụ quản lý `STAFF`, `MENTOR`, `CANDIDATE` hay `ADMIN` khác.
- **Chức năng chi tiết**:
  - Danh sách tài khoản toàn hệ thống, lọc theo `role` (`CANDIDATE`, `HR`, `MENTOR`, `STAFF`, `ADMIN`), `status` (`ACTIVE`, `LOCKED`), tìm kiếm theo email/họ tên.
  - Tạo tài khoản nội bộ (`STAFF`, `MENTOR`, `ADMIN`) và gửi mật khẩu tạm qua email.
  - Khóa / Mở khóa tài khoản (kèm lý do khóa và thu hồi/chặn JWT hiện hành).
  - Cấp lại / Reset mật khẩu cho người dùng gặp sự cố.
  - Thay đổi vai trò (`role`) và xem lịch sử đăng nhập gần nhất.

### 2.2. Hoàn thiện Nhật ký Audit Log (`/admin/audit-logs`)
- **Lý do bắt buộc**: Frontend đã có route `/admin/audit-logs` nhưng còn là trang placeholder; backend đã có `audit-service`.
- **Chức năng chi tiết**:
  - Tra cứu nhật ký các hành động nhạy cảm: khóa/mở khóa tài khoản, duyệt/từ chối doanh nghiệp & tin tuyển dụng, mở khóa liên hệ PII, thay đổi cấu hình AI, override điểm kỹ năng, xác nhận Offer/Hired.
  - Lọc theo `actorId`, `role`, `action`, `targetType`, khoảng thời gian, `traceId`.
  - Xuất dữ liệu (CSV/JSON) phục vụ kiểm toán hoặc truy vết sự cố.

### 2.3. Hoàn thiện Xử lý báo sai bằng chứng & Override điểm (`/admin/overrides`)
- **Lý do bắt buộc**: Đã có menu trên Sidebar nhưng đang là trang placeholder; hệ thống chấm điểm kỹ năng tự động cần cơ chế xử lý khiếu nại/sai sót dữ liệu.
- **Chức năng chi tiết**:
  - Danh sách yêu cầu báo sai bằng chứng / khiếu nại điểm kỹ năng từ Candidate hoặc Staff.
  - Xem chi tiết bằng chứng gốc (`evidence-service`), điểm hiện tại và lý do báo sai.
  - Phê duyệt điều chỉnh / Override điểm kỹ năng (bắt buộc nhập lý do + ghi Audit Log) hoặc từ chối yêu cầu.

### 2.4. Dashboard Tổng quan Quản trị (`/admin/dashboard`)
- **Lý do bắt buộc**: Admin hiện chưa có trang chủ tổng quan số liệu toàn nền tảng khi đăng nhập.
- **Chức năng chi tiết**:
  - KPI tổng hợp: Tổng user theo vai trò, số doanh nghiệp đang hoạt động, tin tuyển dụng (`PENDING` / `APPROVED` / `CLOSED`), lượt nộp đơn, lịch phỏng vấn, Offer (`SENT` / `ACCEPTED` / `HIRED`).
  - Biểu đồ xu hướng ứng tuyển & tỷ lệ chuyển đổi theo tuần/tháng.
  - Danh sách cảnh báo nghiệp vụ cần xử lý (hồ sơ/tin tồn đọng quá lâu, tỷ lệ AI fallback cao, tài khoản bị khóa).

---

## 3. Các chức năng NÊN CÓ (Ưu tiên trung bình — Tối ưu quản trị)

### 3.1. Quản trị & Kiểm duyệt mở rộng (Quyền kế thừa từ `STAFF`)
- **Vấn đề hiện tại**: `AppRoutes.tsx` tách riêng `RoleGuard` giữa `STAFF` và `ADMIN` ở hầu hết route `/staff/*` (trừ `/staff/sync`).
- **Đề xuất**: Cho phép `ADMIN` truy cập hoặc can thiệp xử lý leo thang (escalation) ở các màn hình:
  - Duyệt tin tuyển dụng (`/staff/jobs`), Doanh nghiệp & HR (`/staff/companies`), Duyệt hồ sơ (`/staff/candidates`), Báo cáo tuyển dụng (`/staff/reports`).
  - Xem nhật ký truy cập PII (`/staff/contact-access-logs`).

### 3.2. Phát thông báo toàn hệ thống (`/admin/announcements`)
- **Tận dụng hạ tầng sẵn có**: `notification-service` đã định nghĩa sẵn `NotificationType.SYSTEM_ANNOUNCEMENT`.
- **Chức năng chi tiết**:
  - Soạn và gửi thông báo In-app (đẩy realtime qua SSE) tới **toàn bộ người dùng** hoặc lọc theo nhóm `role` (`CANDIDATE`, `HR`, `MENTOR`, `STAFF`).
  - Dùng cho thông báo lịch bảo trì VPS, cập nhật tính năng, hoặc chính sách mới.
  - Lưu lịch sử các đợt thông báo đã phát.

### 3.3. Cấu hình Tham số Vận hành Hệ thống (`/admin/settings`)
- Ngoài `/admin/ai-config`, tập trung các tham số dùng chung vào UI thay vì phải sửa `.env` và restart service:
  - Hạn mức mặc định (AI chat daily limit, CV draft limit, số lần quá hạn phỏng vấn tự động reject).
  - Thời hạn hiệu lực mặc định của Offer / Interview slot / Confirmation link.
  - Bật/tắt các tính năng thử nghiệm (Feature Flags) và chế độ bảo trì.

---

## 4. Các chức năng MỞ RỘNG (Ưu tiên thấp — Giai đoạn hoàn thiện)

1. **Quản lý Báo cáo vi phạm & Khiếu nại**: Xử lý tin tuyển dụng bị ứng viên báo cáo lừa đảo/sai thông tin, hoặc doanh nghiệp vi phạm quy chế.
2. **Quản lý Template Email & Thông báo**: Xem trước và chỉnh sửa nội dung mẫu email mời phỏng vấn, nhắc lịch, gửi Offer, reset mật khẩu.
3. **Trang nhúng / Liên kết nhanh Giám sát Kỹ thuật**: Gắn shortcut mở nhanh Grafana (`DASH-01` System Overview, `DASH-04` AI & Quota, `VPS Operations & Alerts`) trực tiếp từ menu Admin cho quản trị viên kỹ thuật.

---

## 5. Lộ trình đề xuất triển khai

1. **Giai đoạn 1 (Lấp chỗ trống đã có route/backend)**:
   - Hoàn thiện `/admin/audit-logs` (nối `audit-service`).
   - Hoàn thiện `/admin/overrides`.
   - Bổ sung `/admin/users` (CRUD & khóa/mở khóa mọi role trong `auth-service`).
2. **Giai đoạn 2 (Hoàn thiện trải nghiệm điều hành)**:
   - Xây dựng `/admin/dashboard` tổng hợp số liệu toàn sàn.
   - Bổ sung `/admin/announcements` (dùng `SYSTEM_ANNOUNCEMENT` sẵn có) và mở quyền Admin truy cập các màn hình giám sát của Staff khi cần.
3. **Giai đoạn 3 (Mở rộng)**:
   - Cấu hình tham số hệ thống động, quản lý khiếu nại/báo cáo vi phạm, quản lý template email.

---

## 6. Phân chia công việc cho 3 người

| Thành viên | Phạm vi chính | Phải có (Ưu tiên cao) | Nên có (Ưu tiên TB) | Mở rộng (Ưu tiên thấp) |
| :--- | :--- | :--- | :--- | :--- |
| **Tùng Lê** | Tài khoản, Phân quyền & Cấu hình Vận hành (`auth-service`, Gateway/Routes) | • **2.1.** Quản lý tài khoản người dùng & Phân quyền (`/admin/users`) | • **3.1.** Quản trị & Kiểm duyệt mở rộng (`/staff/*`, PII logs)<br>• **3.3.** Cấu hình Tham số Vận hành (`/admin/settings`) | • **4.3.** Liên kết nhanh Giám sát Kỹ thuật (Grafana) |
| **Đức Anh** | Kiểm toán, Bằng chứng & Xử lý Vi phạm (`audit-service`, `evidence-service`, `job-service`) | • **2.2.** Hoàn thiện Nhật ký Audit Log (`/admin/audit-logs`)<br>• **2.3.** Hoàn thiện Báo sai bằng chứng & Override điểm (`/admin/overrides`) | — | • **4.1.** Quản lý Báo cáo vi phạm & Khiếu nại |
| **Mạnh Cường** | Dashboard Tổng quan & Truyền thông (`notification-service`, Aggregate APIs) | • **2.4.** Dashboard Tổng quan Quản trị (`/admin/dashboard`) | • **3.2.** Phát thông báo toàn hệ thống (`/admin/announcements`) | • **4.2.** Quản lý Template Email & Thông báo |

### Nguyên tắc phối hợp
- **Tách theo cụm service**: Mỗi người phụ trách trọn vẹn backend + frontend cho cụm chức năng của mình để hạn chế xung đột merge.
- **Điểm giao nhau (Audit Log)**: Tùng Lê (khóa/mở khóa user, đổi role, sửa settings) và Mạnh Cường (phát thông báo toàn hệ thống) cần bắn event ghi nhận về `audit-service` do Đức Anh phụ trách — thống nhất trước schema event ở đầu Giai đoạn 1.

---

## 7. Chuẩn Schema Event cho Audit Log

Schema dưới đây ánh xạ trực tiếp với bảng `audit_logs` hiện có trong `backend/audit-service/src/main/resources/db/migration/V1__init_audit.sql` (`actor_type`, `actor_id`, `action`, `target_type`, `target_id`, `detail`, `created_at`). Có thể dùng chung cho **REST internal** (`POST /internal/audit-logs`) hoặc **Kafka** (topic `audit.events`).

### 7.1. Cấu trúc Payload JSON chuẩn

```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440000",
  "sourceService": "auth-service",
  "actorType": "ADMIN",
  "actorId": "11111111-1111-1111-1111-111111111111",
  "action": "USER_LOCKED",
  "targetType": "USER_ACCOUNT",
  "targetId": "22222222-2222-2222-2222-222222222222",
  "traceId": "8cf7d23e25484f65af44c3c33c471520",
  "occurredAt": "2026-12-11T08:30:00Z",
  "detail": {
    "reason": "Vi phạm quy chế đăng tin tuyển dụng",
    "before": { "status": "ACTIVE" },
    "after": { "status": "LOCKED" },
    "metadata": {}
  }
}
```

| Trường | Kiểu | Bắt buộc | Ghi chú |
| :--- | :--- | :--- | :--- |
| `eventId` | `UUID` | Có | Dùng chống ghi trùng (idempotency) nếu consume qua Kafka |
| `sourceService` | `String` | Có | Tên service phát sinh (`auth-service`, `notification-service`, ...) |
| `actorType` | `Enum` | Có | Khớp constraint DB: `USER` \| `PARTNER` \| `SYSTEM` \| `STAFF` \| `ADMIN` |
| `actorId` | `UUID \| null` | Tùy chọn | `null` khi `actorType = SYSTEM` |
| `action` | `String(100)` | Có | Quy ước `UPPER_SNAKE_CASE` theo bảng mục 7.2 |
| `targetType` | `String(50)` | Có | Loại đối tượng chịu tác động |
| `targetId` | `UUID \| null` | Tùy chọn | ID đối tượng chịu tác động (`null` nếu tác động hàng loạt) |
| `traceId` | `String \| null` | Tùy chọn | Lấy từ MDC/TraceContext để truy vết chéo với Grafana Loki/Tempo |
| `occurredAt` | `ISO-8601` | Có | Thời điểm phát sinh sự kiện (UTC) |
| `detail` | `Object (JSONB)` | Tùy chọn | Lưu `{ reason, before, after, metadata }` (và `sourceService`, `traceId` khi map vào `audit_logs.detail`) |

### 7.2. Quy ước `action` & `targetType` theo phần việc

| Người phụ trách | `targetType` | `action` chuẩn | Trường khuyến nghị trong `detail` |
| :--- | :--- | :--- | :--- |
| **Tùng Lê** (`auth-service`) | `USER_ACCOUNT` | `USER_CREATED`, `USER_LOCKED`, `USER_UNLOCKED`, `USER_ROLE_CHANGED`, `USER_PASSWORD_RESET` | `reason`, `before.role/status`, `after.role/status` |
| **Tùng Lê** (Settings) | `SYSTEM_SETTING` | `SYSTEM_SETTING_UPDATED`, `FEATURE_FLAG_TOGGLED`, `MAINTENANCE_MODE_CHANGED` | `reason`, `before`, `after`, `metadata.key` |
| **Đức Anh** (Overrides) | `SKILL_OVERRIDE` | `SCORE_OVERRIDE_APPROVED`, `SCORE_OVERRIDE_REJECTED` | `reason`, `before.score`, `after.score`, `metadata.skillId` |
| **Đức Anh** (Vi phạm) | `VIOLATION_REPORT` | `VIOLATION_REPORT_RESOLVED`, `VIOLATION_REPORT_DISMISSED` | `reason`, `metadata.resolution` |
| **Mạnh Cường** (`notification-service`) | `SYSTEM_ANNOUNCEMENT` | `SYSTEM_ANNOUNCEMENT_SENT` | `metadata.title`, `metadata.targetRoles`, `metadata.recipientCount` |
| **Mạnh Cường** (Templates) | `EMAIL_TEMPLATE` | `EMAIL_TEMPLATE_UPDATED` | `before.subject`, `after.subject`, `metadata.templateCode` |

### 7.3. Nguyên tắc dữ liệu & Bảo mật
- **Không lưu PII nhạy cảm / bí mật** vào `detail` (tuyệt đối không log mật khẩu, mật khẩu tạm, JWT, nội dung prompt AI).
- Bảng `audit_logs` đã có trigger chặn `UPDATE`/`DELETE` (`trg_audit_logs_immutable`), mọi thao tác ghi đều là **append-only**.
