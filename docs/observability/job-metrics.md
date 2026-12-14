# Job Lifecycle Metrics (`job-service`)

Tài liệu mô tả các Micrometer/Prometheus metrics theo dõi vòng đời tin tuyển dụng (JD) trong `backend/job-service`, được cài đặt tại `com.example.jobservice.job.metrics.JobLifecycleMetrics`.

## 1. Danh sách Metrics

| Tên metric | Loại | Tags | Mô tả |
| --- | --- | --- | --- |
| `jd_status_transition_total` | Counter | `from`, `to` (chỉ nhận giá trị enum `JobStatus`) | Tổng số lần JD chuyển trạng thái thành công (chỉ tăng sau khi transaction commit). |
| `jd_pending_count` | Gauge | *(không có tag)* | Số lượng JD hiện đang ở trạng thái `PENDING` trong DB (cache 5 giây để giảm tải DB khi Prometheus scrape; trả về `NaN` nếu truy vấn lỗi). |

### Quy tắc an toàn
- Các tag `from`, `to` chỉ sử dụng `JobStatus.name()` (`DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `CLOSED`, `EXPIRED`), tuyệt đối không chứa `jobId`, tên công ty hay email.
- Mọi lỗi khi đọc DB hoặc ghi metric đều được bắt và ghi log mức `WARN`, không làm ảnh hưởng luồng nghiệp vụ chính.

## 2. Ví dụ PromQL

- **Số lượt chuyển trạng thái JD theo cặp `(from, to)` trong 1 giờ qua**:
  ```promql
  sum by (from, to) (increase(jd_status_transition_total[1h]))
  ```
- **Số lượng JD đang chờ duyệt (`PENDING`) hiện tại**:
  ```promql
  jd_pending_count
  ```
- **Tỷ lệ duyệt vs từ chối trong 24 giờ qua**:
  ```promql
  sum by (to) (increase(jd_status_transition_total{from="PENDING", to=~"APPROVED|REJECTED"}[24h]))
  ```

## 3. Gợi ý Rule cảnh báo (Alerting)

> [!NOTE]
> Gợi ý tham khảo cho `alert-rules.yml` (không tự động chỉnh sửa file cấu hình alert).

```yaml
- alert: HighPendingJdBacklog
  expr: jd_pending_count > 50
  for: 30m
  labels:
    severity: warning
  annotations:
    summary: "Tồn đọng nhiều JD đang chờ duyệt ({{ $value }} JD PENDING)"
    description: "Số lượng JD ở trạng thái PENDING vượt quá 50 trong 30 phút liên tiếp."
```

