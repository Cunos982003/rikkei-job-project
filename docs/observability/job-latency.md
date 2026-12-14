# Job Search & Match-Me Latency Metrics (`job-service`)

Tài liệu mô tả các Micrometer/Prometheus Timer theo dõi độ trễ của API tìm kiếm việc làm (`GET /api/v1/jobs`, `/jobs`) và API tính điểm khớp DN-06 (`GET /api/v1/jobs/{id}/match/me`) tại `com.example.jobservice.job.metrics.JobLatencyMetrics`.

## 1. Danh sách Metrics & Tags

| Tên metric | Loại | Tags & Tập giá trị cố định | Percentiles / Histogram |
| --- | --- | --- | --- |
| `job_search_duration_seconds` | Timer | `result` ∈ `{success, client_error, error}`<br>`sort` ∈ `{newest, match}`<br>`has_filter` ∈ `{true, false}` | p50, p95, p99 + histogram `[5ms..10s]` |
| `job_match_me_duration_seconds` | Timer | `result` ∈ `{success, client_error, error}`<br>`source` ∈ `{cache, computed, unknown}` | p50, p95, p99 + histogram `[5ms..10s]` |

### Vì sao KHÔNG đưa query tìm kiếm hay ID vào label?
1. **High cardinality**: `q`, `keyword`, `skillIds`, `userId`, `jobId` có số lượng giá trị gần như vô hạn, gây bùng nổ time-series làm tràn RAM/disk của Prometheus.
2. **Dữ liệu cá nhân (PII)**: `userId`, `email` hoặc chuỗi tìm kiếm có thể chứa thông tin định danh người dùng, không được phép đưa vào metrics/labels.

### Phân biệt với `http_server_requests_seconds`
- `http_server_requests_seconds` đo toàn bộ HTTP layer của Spring Boot theo `uri`, `method`, `status` (không biết `sort`, `has_filter`, hay `source=cache|computed`).
- `job_search_duration_seconds` và `job_match_me_duration_seconds` đo trực tiếp lớp controller/nghiệp vụ với các tag nghiệp vụ an toàn (`sort`, `has_filter`, `source`).

## 2. Cách xác định `source` (`cache` / `computed` / `unknown`)
- Trong `MatchService.computeMatch(...)`, sử dụng `ThreadLocal<String>` (`LAST_COMPUTE_SOURCE`) để ghi nhận `"cache"` tại nhánh cache hit (`match_scores` không stale) và `"computed"` tại nhánh tính toán lại + lưu DB.
- `MatchController.matchMe(...)` đọc giá trị qua `MatchService.consumeLastComputeSource()` và luôn gọi `MatchService.clearLastComputeSource()` trong `finally` để tránh rò rỉ giữa các request. Nếu không xác định được (ví dụ ném ngoại lệ trước khi tới bước đọc cache), `source` mặc định là `"unknown"`.

## 3. Ví dụ PromQL

- **p50 / p95 / p99 độ trễ tìm kiếm việc làm (tính từ histogram buckets)**:
  ```promql
  histogram_quantile(0.50, sum by (le) (rate(job_search_duration_seconds_bucket[5m])))
  histogram_quantile(0.95, sum by (le) (rate(job_search_duration_seconds_bucket[5m])))
  histogram_quantile(0.99, sum by (le) (rate(job_search_duration_seconds_bucket[5m])))
  ```
- **p95 publish trực tiếp từ client-side summary**:
  ```promql
  job_search_duration_seconds{quantile="0.95"}
  ```
- **p95 độ trễ `match/me` tách theo `source` (`cache` vs `computed`)**:
  ```promql
  histogram_quantile(0.95, sum by (le, source) (rate(job_match_me_duration_seconds_bucket[5m])))
  ```

## 4. Cảnh báo Grafana (`alert-rules.yml`)
- `rikkei-alert-job-search-p95-high`: cảnh báo khi `histogram_quantile(0.95, sum by (le) (rate(job_search_duration_seconds_bucket{result="success"}[5m]))) > 1.5` liên tục trong 5 phút.
- `rikkei-alert-job-match-p95-high`: cảnh báo khi `histogram_quantile(0.95, sum by (le) (rate(job_match_me_duration_seconds_bucket{result="success"}[5m]))) > 1.5` liên tục trong 5 phút.

