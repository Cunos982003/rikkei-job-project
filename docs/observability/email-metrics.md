# SMTP Email Metrics (`auth-service` & `recruitment-service`)

Tài liệu mô tả các Micrometer/Prometheus metrics theo dõi việc gửi email SMTP trong `auth-service` (`com.example.authservice.metrics.EmailMetrics`) và `recruitment-service` (`com.example.recruitment_service.metrics.EmailMetrics`).

## 1. Danh sách Metrics & Tags

| Tên metric | Loại | Tags cố định | Mô tả |
| --- | --- | --- | --- |
| `email_sent_total` | Counter | `template`, `result` | Tổng số lượt gửi email theo template và kết quả (`success`, `failure`, `skipped`). |
| `email_send_duration_seconds` | Timer | `template`, `result` | Thời gian thực hiện `JavaMailSender.send(...)` (bật percentiles p50, p95, p99 và histogram buckets). |
| `email_queue_length` | Gauge | *(không có tag)* | Số email đang gửi dở (**in-flight**, `AtomicInteger`). |

### Tập giá trị `template` (`EmailTemplate` enum)
- **`auth-service`**: `PASSWORD_RESET`, `HR_ACCOUNT_CREATED`, `ADMIN_ACCOUNT`
- **`recruitment-service`**: `RECRUITMENT_SUBMITTED_HR`, `RECRUITMENT_STATUS_CANDIDATE`, `INTERVIEW_SCHEDULED`, `INTERVIEW_REMINDER`, `INTERVIEW_CONFIRMATION`, `OFFER_SENT`, `INTERVIEW_RESULT`

### Tập giá trị `result` (`EmailResult` enum)
- `success`: gửi SMTP thành công.
- `failure`: `JavaMailSender.send` ném ngoại lệ.
- `skipped`: bỏ qua gửi do SMTP chưa cấu hình, `simulate-local=true`, `emailEnabled=false`, hoặc không có người nhận.

### Giải thích `email_queue_length` & Hạn chế đã biết
- Hiện tại hệ thống gửi email đồng bộ trực tiếp qua `JavaMailSender.send(...)` (hoặc `CompletableFuture.runAsync` ở một số điểm tạo tài khoản admin), **chưa có hàng đợi bất đồng bộ (message broker/outbox queue)**. Do đó `email_queue_length` đo số tác vụ gửi email đang **in-flight** tại thời điểm scrape.
- Không đưa địa chỉ email, `userId`, `recruitmentId`, `jobId` hay tên người vào tag hoặc log (đã che bằng `EmailMetrics.maskEmail(...)` và làm sạch exception message bằng `EmailMetrics.sanitizeMessage(...)`).

## 2. Ví dụ PromQL

- **Tỷ lệ gửi thành công theo template (bỏ qua `skipped`)**:
  ```promql
  sum by (template) (rate(email_sent_total{result="success"}[5m])) / clamp_min(sum by (template) (rate(email_sent_total{result!="skipped"}[5m])), 1e-9)
  ```
- **Số email gửi thất bại trong 1 giờ qua theo template**:
  ```promql
  sum by (template) (increase(email_sent_total{result="failure"}[1h]))
  ```
- **p95 thời gian gửi SMTP theo template**:
  ```promql
  histogram_quantile(0.95, sum by (le, template) (rate(email_send_duration_seconds_bucket[5m])))
  ```

## 3. Kiểm thử thủ công khi SMTP lỗi & Gợi ý Alert

- **Giả lập SMTP lỗi**: trỏ `SPRING_MAIL_HOST` sang một cổng không lắng nghe (ví dụ `19999`) hoặc tắt container `mailpit`, rồi kích hoạt luồng quên mật khẩu / nộp đơn. Kiểm tra `/actuator/prometheus` thấy `email_sent_total{..., result="failure"}` tăng và log không lộ địa chỉ email thô.
- **Bổ sung REC-05 (`email_send_failed_total{template}`)**:
  - Các listener `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` trong `RecruitmentEmailNotifier` bắt toàn bộ `Exception` qua `EmailMetrics.handleAfterCommitFailure(...)`, tăng counter `email_send_failed_total{template}` (chỉ tăng tại listener sau commit, không đếm đôi với `email_sent_total{result="failure"}`), ghi log `ERROR` kèm `traceId` (không lộ email thô) và đảm bảo giao dịch nghiệp vụ trước đó không bị rollback.
  - Để giả lập SMTP lỗi sau commit: tắt `mailpit` hoặc đặt `SPRING_MAIL_PORT=19999`, thực hiện nộp đơn (`POST /api/v1/jobs/{id}/recruit`), xác nhận API vẫn trả `201` và bản ghi `recruitments` vẫn tồn tại trong DB, đồng thời `email_send_failed_total{template="RECRUITMENT_SUBMITTED_HR"}` tăng.
- **Gợi ý rule cảnh báo** (tham khảo, không tự sửa `alert-rules.yml`):
  ```yaml
  - alert: EmailDeliveryFailureHigh
    expr: sum by (service, template) (increase(email_sent_total{result="failure"}[15m])) > 3
    for: 5m
    labels:
      severity: warning
    annotations:
      summary: "Email delivery failures on {{ $labels.service }} ({{ $labels.template }})"
  ```

