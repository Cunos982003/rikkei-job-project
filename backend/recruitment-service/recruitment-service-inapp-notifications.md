# Đặc tả thông báo In-app của Recruitment Service

## 1. Mục tiêu và phạm vi

Tài liệu này mô tả các sự kiện nghiệp vụ phát sinh từ `recruitment-service` để gửi thông báo In-app qua `notification-service` trong Rikkei Job Project, **đối chiếu sát với entity, vai trò người dùng và kiến trúc hiện tại**.

### Nhóm người nhận thực tế

- **Candidate (`CANDIDATE`):** Theo dõi hồ sơ ứng tuyển, lịch phỏng vấn, kết quả vòng phỏng vấn và lời mời làm việc (Offer).
- **HR (`HR`):** Theo dõi hồ sơ ứng tuyển mới, tiến trình lịch phỏng vấn và phản hồi Offer của ứng viên thuộc công ty mình.

> **Lưu ý về vai trò không có tài khoản In-app riêng:**
> - Hệ thống (`UserRole`) chỉ có `CANDIDATE`, `HR`, `MENTOR`, `STAFF`, `ADMIN`. Không có vai trò `INTERVIEWER` hay `MODERATOR` độc lập, và `recipientRole` chuẩn là `"HR"` (không dùng `"RECRUITER"`).
> - Người phỏng vấn ngoài công ty tham gia chấm điểm qua link token (`EvaluationLinkController`) và nhận email mời, không nhận thông báo In-app.

### Ranh giới ngoài phạm vi `recruitment-service`

- Các thông báo về **tin tuyển dụng** (*duyệt tin, từ chối tin, xuất bản, đóng, hết hạn, chờ duyệt...*) thuộc **`job-service`** (`JOB_SUBMITTED`, `JOB_REVIEWED`, `INTERVIEW_INVITATION`).
- Các luồng **khiếu nại tuyển dụng, báo cáo vi phạm tin, yêu cầu hỗ trợ** hiện chưa có trong `recruitment-service`.

---

## 2. Kiến trúc & Luồng xử lý hiện tại

```text
Recruitment Service (RecruitmentService / InterviewScheduleService / OfferService)
       |
       +--> Spring ApplicationEvent (AFTER_COMMIT) -> RecruitmentEmailNotifier
       |         |
       |         +--> AuthHrClient (GET /api/v1/auth/internal/hr-accounts?companyId=...)
       |         +--> RestNotificationClient
       |
       +--> Hoặc gọi trực tiếp RestNotificationClient sau khi lưu DB
                 |
                 v
   HTTP POST /api/v1/notifications/internal/send
   Header: X-Internal-Service-Token
                 |
                 v
        Notification Service
   (Lưu DB, đếm unread, đánh dấu đã đọc)
                 |
                 v
      Frontend (NotificationDropdown / NotificationsPage)
```

### Quy tắc kỹ thuật đang áp dụng

- `recruitment-service` gọi HTTP đồng bộ tới `notification-service` qua `NotificationClient` (`RestNotificationClient`), lỗi gửi notification được log warning để không làm fail giao dịch nghiệp vụ chính.
- `auth-service` cấp quyền `ROLE_INTERNAL_SERVICE` cho `X-Internal-Service-Token` hợp lệ trên 2 endpoint đọc `GET /api/v1/auth/internal/hr-accounts` và `/count`.
- Không gửi thông báo cho thao tác chỉ đọc dữ liệu.
- Không đưa dữ liệu nhạy cảm (CV, số điện thoại, nội dung thư...) vào payload thông báo; chỉ gửi ID tham chiếu, tiêu đề/nội dung ngắn gọn và `actionUrl`.

---

## 3. Danh sách thông báo dành cho Candidate (`CANDIDATE`)

### 3.1. Quy trình ứng tuyển (`RecruitmentStatus`)

Trạng thái hiện có: `SUBMITTED`, `SCREENING`, `INTERVIEW`, `OFFER`, `HIRED`, `REJECTED`, `WITHDRAWN`.

| Sự kiện | `NotificationType` | `actionUrl` | Trạng thái |
| :--- | :--- | :--- | :--- |
| Ứng tuyển thành công (`recruit`) | `APPLICATION_SUBMITTED` | `/candidate/recruitments` | **Đã có** |
| Thay đổi trạng thái hồ sơ (`SUBMITTED` -> `SCREENING`/`INTERVIEW`/`OFFER`/`HIRED`/`REJECTED`) | `APPLICATION_STATUS_CHANGED` | `/candidate/recruitments` | **Đã có** |
| Tự động chuyển `REJECTED` khi quá hạn đặt lịch / phỏng vấn | `APPLICATION_STATUS_CHANGED` | `/candidate/recruitments` | **Đã có** |
| Ứng viên tự rút hồ sơ (`WITHDRAWN`) | *(Không gửi cho Candidate)* | — | **Đã bỏ qua đúng thiết kế** |

### 3.2. Lịch phỏng vấn (`InterviewSchedule` / `InterviewRound`)

Trạng thái lịch: `SCHEDULED`, `DONE`, `CANCELLED`. Kết quả vòng: `PENDING`, `PASS`, `FAIL`.

| Sự kiện | `NotificationType` | `actionUrl` | Trạng thái |
| :--- | :--- | :--- | :--- |
| Tạo lịch phỏng vấn / mời chọn slot | `INTERVIEW_SCHEDULED` | `/candidate/interviews` | **Đã có** |
| Đổi lịch phỏng vấn | `INTERVIEW_SCHEDULED` | `/candidate/interviews` | **Đã có** |
| Hủy buổi phỏng vấn | `INTERVIEW_SCHEDULED` | `/candidate/interviews` | **Đã có** |
| Hoàn thành buổi phỏng vấn (`DONE`) | `INTERVIEW_SCHEDULED` | `/candidate/interviews` | **Đã có** |
| Nhắc lịch phỏng vấn (trước 24h / 1h) | `INTERVIEW_REMINDER` | `/candidate/interviews` | **Đã có** |
| Cập nhật kết quả vòng phỏng vấn (`PASS` / `FAIL`) | `APPLICATION_STATUS_CHANGED` | `/candidate/recruitments` | **Đã có** |

### 3.3. Lời mời làm việc (`OfferStatus`)

Trạng thái Offer hiện có: `SENT`, `ACCEPTED`, `DECLINED`, `EXPIRED`.

| Sự kiện | `NotificationType` | `actionUrl` | Trạng thái |
| :--- | :--- | :--- | :--- |
| Nhận được Offer mới (`SENT`) | `OFFER_RECEIVED` | `/candidate/offers` | **Đã có** |
| Xác nhận nhận việc (`confirmOnboard`) | `OFFER_STATUS_CHANGED` | `/candidate/offers` | **Đã có** |
| Offer quá hạn phản hồi (`EXPIRED`) | `OFFER_STATUS_CHANGED` | `/candidate/applications/{id}` | **Đã có** |

---

## 4. Danh sách thông báo dành cho HR (`HR`)

| Sự kiện | `NotificationType` | `actionUrl` | Trạng thái |
| :--- | :--- | :--- | :--- |
| Có ứng viên nộp hồ sơ mới (`recruit`) | `APPLICATION_SUBMITTED` | `/hr/applications/{id}` | **Đã có** |
| Tạo / đổi / hủy / hoàn thành lịch phỏng vấn | `INTERVIEW_SCHEDULED` | `/hr/interviews` | **Đã có** |
| Ứng viên xác nhận / từ chối tham gia phỏng vấn | `INTERVIEW_SCHEDULED` | `/hr/interviews` | **Đã có** |
| Nhắc lịch phỏng vấn sắp diễn ra (24h / 1h) | `INTERVIEW_REMINDER` | `/hr/interviews` | **Đã có** |
| Tự động đóng đơn do quá hạn chọn slot / xác nhận | `APPLICATION_STATUS_CHANGED` | `/hr/applications/{id}` | **Đã có** |
| Ứng viên chấp nhận hoặc từ chối Offer (`ACCEPTED` / `DECLINED`) | `OFFER_STATUS_CHANGED` | `/hr/applications/{id}` | **Đã có** |
| Ứng viên rút hồ sơ (`WITHDRAWN`) | `APPLICATION_STATUS_CHANGED` | `/hr/applications/{id}` | **Đã có** |

---

## 5. Chuẩn Event Type & Payload thực tế

### 5.1. `NotificationType` thuộc phạm vi `recruitment-service`

Dùng đúng enum đang có trong `notification-service` (`NotificationType.java`), phân biệt ngữ cảnh chi tiết qua `metadata`:

- `APPLICATION_SUBMITTED`: `metadata.kind = "NEW_APPLICATION"` (HR) hoặc `"APPLICATION_SUBMITTED"` (Candidate)
- `APPLICATION_STATUS_CHANGED`: `metadata.kind = "APPLICATION_STATUS_CHANGED"`, `fromStatus`, `toStatus`
- `INTERVIEW_SCHEDULED`: `metadata.kind` phân biệt tạo/đổi/hủy/hoàn thành lịch
- `INTERVIEW_REMINDER`: nhắc lịch trước 24h / 1h
- `OFFER_RECEIVED`: nhận Offer mới (`offerId`, `recruitmentId`)
- `OFFER_STATUS_CHANGED`: `status = "ACCEPTED" | "DECLINED" | "EXPIRED"`

### 5.2. Payload JSON gửi tới `POST /api/v1/notifications/internal/send`

Khớp với `RestNotificationClient` & `CreateNotificationRequest`:

```json
{
  "userId": "recipient-user-uuid",
  "recipientRole": "HR",
  "type": "APPLICATION_SUBMITTED",
  "title": "Có hồ sơ ứng tuyển mới",
  "body": "candidate@example.com vừa nộp hồ sơ ứng tuyển mới.",
  "actionUrl": "/hr/applications/recruitment-uuid",
  "metadata": "{\"kind\":\"NEW_APPLICATION\",\"recruitmentId\":\"recruitment-uuid\",\"jobId\":\"job-uuid\"}"
}
```

---

## 6. Định hướng nâng cấp (ngoài phạm vi hiện tại)

- **Idempotency & Retry:** Bổ sung `eventId` / idempotency key tại `notification-service` để chống tạo trùng nếu retry ở các job định kỳ (như `INTERVIEW_REMINDER`, `expireOverdueOffers`).
- **Message Broker / Transactional Outbox:** Chỉ cân nhắc chuyển từ HTTP đồng bộ sang Kafka/RabbitMQ + Outbox khi lưu lượng vượt ngưỡng xử lý đồng bộ.
- **Realtime:** Bổ sung WebSocket/SSE từ `notification-service` để cập nhật unread count không cần polling.
