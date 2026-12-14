# Scheduler Metrics (`recruitment-service`)

Tài liệu mô tả các Micrometer/Prometheus metrics và cơ chế chống chạy trùng cho các scheduler trong `backend/recruitment-service` (`com.example.recruitment_service.metrics.SchedulerMetrics`).

## 1. Danh sách Metrics & Tags

| Tên metric | Loại | Tags cố định | Mô tả |
| --- | --- | --- | --- |
| `scheduler_processed_total` | Counter | `scheduler` | Tổng số bản ghi được scheduler xử lý. |
| `scheduler_errors_total` | Counter | `scheduler` | Tổng số lần scheduler gặp exception. |
| `scheduler_duplicate_skipped_total` | Counter | `scheduler` | Tổng số lần bị bỏ qua do lần chạy trước chưa xong hoặc chạy lặp trong cùng chu kỳ (< nửa chu kỳ danh định). |
| `scheduler_run_duration_seconds` | Timer | `scheduler`, `result` (`success`, `failure`) | Thời gian chạy mỗi lần của scheduler (bật p50, p95, p99 + histogram). |
| `scheduler_last_success_timestamp_seconds` | Gauge | `scheduler` | Epoch giây lần chạy thành công gần nhất (khởi tạo bằng thời điểm startup để tránh cảnh báo giả khi mới restart). |
| `scheduler_expected_interval_seconds` | Gauge | `scheduler` | Chu kỳ danh định của scheduler (giây), suy ra từ biểu thức cron. |

### Tập giá trị `scheduler` (`SchedulerName` enum)
- `INTERVIEW_REMINDER`: `InterviewReminderScheduler` (`${app.interview.reminder-cron:0 */15 * * * *}`, chu kỳ 900s).
- `OFFER_EXPIRATION`: `OfferExpirationScheduler` (`${app.offer.expiration-cron:0 0 * * * *}`, chu kỳ 3600s).
- `INTERVIEW_EXPIRATION`: `InterviewExpirationScheduler` (`${app.interview.expiration-cron:0 * * * * *}`, chu kỳ 60s).

## 2. Cơ chế Guard chống chạy trùng & Giới hạn
- **Cơ chế**: `SchedulerMetrics.runGuarded(...)` dùng `AtomicBoolean` chặn chạy song song trên cùng scheduler, kết hợp kiểm tra khoảng cách giữa lần chạy mới và lần bắt đầu trước đó so với `period / 2` (tính từ `CronExpression`).
- **Xử lý ngoại lệ**: Nếu `work` ném exception, `SchedulerMetrics` ghi nhận `scheduler_errors_total`, `scheduler_run_duration_seconds{result="failure"}`, log `ERROR` kèm `traceId` và **nuốt exception** (tương đương hành vi mặc định của Spring `@Scheduled` để tránh dừng luồng lịch).
- **Giới hạn quan trọng**: Guard hiện tại chỉ có tác dụng **trong bộ nhớ của 1 instance**. Khi scale nhiều instance `recruitment-service`, cần bổ sung khóa phân tán ở DB (như `SELECT ... FOR UPDATE SKIP LOCKED` hoặc PostgreSQL advisory lock) — hiện chưa triển khai trong phạm vi task này.

## 3. Ví dụ PromQL

```promql
# Thời gian trôi qua kể từ lần chạy thành công gần nhất (giây)
time() - scheduler_last_success_timestamp_seconds

# Số lỗi scheduler trong 1 giờ qua
increase(scheduler_errors_total[1h])

# p95 thời gian chạy scheduler
histogram_quantile(0.95, sum by (le, scheduler) (rate(scheduler_run_duration_seconds_bucket[1h])))

# Số lần bị bỏ qua do chạy trùng
increase(scheduler_duplicate_skipped_total[1h])
```

## 4. Kiểm thử thủ công
- Hạ cron để quan sát metric nhanh hơn: đặt `INTERVIEW_REMINDER_CRON="0/10 * * * * *"` và `app.offer.expiration-cron="0/10 * * * * *"`.
- Tạm dừng Postgres để quan sát `scheduler_errors_total` tăng và `time() - scheduler_last_success_timestamp_seconds` vượt ngưỡng `2 * scheduler_expected_interval_seconds` (kích hoạt rule `rikkei-alert-scheduler-stale` trong `alert-rules.yml`).

