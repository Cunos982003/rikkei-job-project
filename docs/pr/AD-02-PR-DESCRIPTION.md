# [AD-02] Thông báo toàn hệ thống (`/admin/announcements`)

## 1. Mục tiêu
Cho phép Quản trị viên (`ADMIN`) soạn thảo, xem trước số người nhận theo vai trò (`CANDIDATE`, `HR`, `MENTOR`, `STAFF`, `ADMIN` hoặc tất cả), và phát thông báo In-app (`SYSTEM_ANNOUNCEMENT`) realtime qua SSE tới các tài khoản `ACTIVE`, đồng thời lưu lịch sử và ghi nhận Audit Log.

## 2. Các thay đổi chính

### Backend
- **`auth-service`**:
  - Mở quyền gọi nội bộ qua `X-Internal-Service-Token` (`JwtAuthenticationFilter` + `SecurityConfig`) cho `/api/v1/auth/internal/user-counts-by-roles`, `/user-ids-by-roles`, `/active-users-by-roles`.
  - Lọc chỉ tài khoản `ACTIVE` (`UserStatus.ACTIVE`) khi thống kê số lượng và lấy danh sách người nhận theo vai trò (`UserRepository`, `InternalUserLookupController`).
- **`notification-service`**:
  - Bảng `system_announcements` (`V4__add_system_announcements.sql`).
  - `AdminAnnouncementController`:
    - `POST /api/v1/admin/announcements`: Tạo thông báo (validate tiêu đề, nội dung, vai trò → sai trả `400`).
    - `GET /api/v1/admin/announcements`: Lịch sử phân trang.
    - `GET /api/v1/admin/announcements/{id}`: Chi tiết thông báo.
    - `GET /api/v1/admin/announcements/preview-recipients?roles=...` (và `/{id}/preview-recipients`): Xem trước số người nhận `ACTIVE`.
    - `POST /api/v1/admin/announcements/{id}/send`: Chuyển trạng thái nguyên tử `DRAFT -> SENDING` (`markSendingIfDraft`) chống gửi trùng (`409 Conflict` nếu bấm gửi lại), chạy async batch insert vào `notifications`, đẩy SSE tới user online, cập nhật `recipient_count`, và ghi Audit Event `SYSTEM_ANNOUNCEMENT_SENT` sang `audit-service`.
  - Chỉ `ROLE_ADMIN` được phép truy cập (`SecurityConfig` + `@PreAuthorize("hasRole('ADMIN')")`); role khác nhận `403`.
- **`api-gateway`**:
  - Route `notification-direct` định tuyến `/api/v1/admin/announcements/**` và `/admin/announcements/**` tới `notification-service`.

### Frontend
- `frontend/src/api/endpoints/admin-announcements.api.ts`
- `frontend/src/pages/admin/AdminAnnouncementsPage.tsx`:
  - Tab **Soạn thảo**: chọn 1 hoặc nhiều vai trò (hoặc tất cả), hiển thị **Số người nhận dự kiến** realtime, hộp thoại **Xác nhận gửi** trước khi phát.
  - Tab **Lịch sử**: xem trạng thái (`DRAFT`, `SENDING`, `SENT`, `FAILED`), số người nhận thực tế `recipientCount`, xem trước và gửi bản nháp.
- Bổ sung liên kết **Thông báo toàn hệ thống** (`/admin/announcements`) vào menu Admin (`AppHeader.tsx`).

### OpenAPI
- `docs/api/openapi/notification-service-ad02.yaml`

## 3. Cách chạy & Kiểm thử

```powershell
cd backend/notification-service; .\gradlew.bat test --tests "*Announcement*"
cd backend/auth-service; .\gradlew.bat test --tests "*InternalUserLookupController*"
cd frontend; npm run lint; npm run build
```

## 4. Nghiệm thu & Ảnh màn hình
- `[ ]` Gửi đúng nhóm nhận; user online nhận realtime qua Notification Bell SSE, user offline thấy ở lần đăng nhập sau (kiểm tra trên 4 role `CANDIDATE`, `HR`, `MENTOR`, `STAFF`).
- `[ ]` Số người nhận dự kiến (`preview-recipients`) khớp `recipient_count` sau khi gửi.
- `[ ]` Bấm gửi nhiều lần chỉ tạo 1 đợt (`markSendingIfDraft` trả `409 Conflict` cho lần gửi trùng).
- `[ ]` Thiếu tiêu đề/nội dung hoặc sai role trả `400`; token không phải `ADMIN` trả `403`.
- `[ ]` Audit Log ghi nhận sự kiện `SYSTEM_ANNOUNCEMENT_SENT`.
