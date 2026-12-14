# Tổng hợp các task phụ thuộc `assessment-service` & `evidence-service`

Tài liệu này ghi nhận toàn bộ các đầu việc đã rà soát từ trước đến nay đang bị chặn hoặc phụ thuộc vào việc hoàn thiện `assessment-service` và `evidence-service`.

---

## 1. Nhóm Observability — Metrics & Logging Upload File

- **Yêu cầu gốc:**
  - `Timer file_upload_seconds` (bật percentile histogram để đo `p95` latency upload).
  - `Counter file_upload_errors_total{reason=size_exceeded|invalid_format|minio_error}`.
  - Log upload chỉ ghi `fileId`, kích thước (`sizeBytes`), loại file (`fileType`) — không ghi `originalFilename`.
- **Trạng thái hiện tại:**
  - **`profile-service`:** **Đã hoàn thành & kiểm thử xong** (`FileUploadMetrics`, `MinioFileUploadService`, `FileUploadService`, `GlobalExceptionHandler`, `FileUploadMetricsTest`), đã bổ sung panel lên Grafana (`vps-ops-overview.json`).
  - **`evidence-service` (Đang chờ):**
    - Đã có `spring-boot-starter-actuator`, `micrometer-registry-prometheus` và job scrape `evidence-service:8083` trong `infra/monitoring/prometheus/prometheus.yml`.
    - **Chưa có:** luồng upload `MultipartFile`, dependency `io.minio:minio`, và cấu hình `app.minio.*`.
    - **Việc cần làm khi mở tính năng upload minh chứng:** Đưa `FileUploadMetrics` + handler `MaxUploadSizeExceededException` lên `backend/common` (hoặc module dùng chung) để gắn vào service upload của `evidence-service`.
  - **`assessment-service` (Đang chờ):**
    - Đã có `spring-boot-starter-actuator`, `micrometer-registry-prometheus` trong `backend/assessment-service/build.gradle`.
    - **Chưa có:** luồng upload `MultipartFile`, dependency `io.minio:minio`, service definition trong `docker-compose.prod.yml`, và job scrape trong `infra/monitoring/prometheus/prometheus.yml`.
    - **Việc cần làm khi triển khai:** Thêm `assessment-service` vào `docker-compose.prod.yml` + `prometheus.yml`, sau đó gắn `FileUploadMetrics` + handler `MaxUploadSizeExceededException` vào luồng nộp bài/tài liệu.

---

## 2. Nhóm Hạ tầng & Triển khai `assessment-service`

- **Hiện trạng quan sát được:**
  - `backend/assessment-service` hiện mới chỉ có `AssessmentServiceApplication.java` và `Evaluation.java`, chưa có controller/API nghiệp vụ.
  - `docker-compose.prod.yml` chưa khai báo container `assessment-service` (trước đây CI deploy từng log `Skipping assessment-service (not defined in docker-compose.prod.yml)`).
  - `api-gateway` mới có route `assessment-scoped` (`/api/services/assessment/**` -> `GATEWAY_ASSESSMENT_URL`), chưa có dịch vụ đích chạy trên môi trường prod.
- **Việc cần làm khi triển khai thật:**
  1. Hoàn thiện API/DB migration cho `assessment-service`.
  2. Khai báo service `assessment-service` trong `docker-compose.prod.yml` (kèm `GATEWAY_ASSESSMENT_URL` và healthcheck `/actuator/health`).
  3. Thêm job scrape `assessment-service` vào `infra/monitoring/prometheus/prometheus.yml`.

---

## 3. Nhóm Nghiệp vụ Admin & Liên kết chéo với `evidence-service`

- **Phê duyệt khiếu nại bằng chứng (`/admin/overrides`):**
  - Hiện tại `AdminOverridesPage` (`evidence-service`) đã hỗ trợ Duyệt / Từ chối phiếu khiếu nại và ghi Audit Log (`EVIDENCE_OVERRIDE_APPROVED` / `REJECTED`).
  - **Phần phụ thuộc chưa tự động hóa:** Khi duyệt khiếu nại điểm/bằng chứng, hệ thống chưa tự động đẩy cập nhật điểm sang `profile-service` (`StaffSyncPage`) hay `assessment-service`; Admin/Staff vẫn thao tác cập nhật dữ liệu gốc bên màn hình đồng bộ nguồn ngoài.
- **Xử lý vi phạm `USER` và `COMPANY` từ `evidence-service`:**
  - `evidence-service` đã có `JobServiceClient` để hỗ trợ xử lý vi phạm `JOB_POSTING` bên `job-service`.
  - Với đối tượng `USER` và `COMPANY`, hiện mới dừng ở cập nhật trạng thái báo cáo + ghi Audit Log + nút điều hướng nhanh trên `AdminOverridesPage` sang `/admin/users` (`auth-service`) và `/staff/companies` (`job-service`), chưa tự động khóa tài khoản/doanh nghiệp qua internal API.
