# [NT-11] Sửa lỗi sau kiểm thử, hoàn thiện giao diện

## 1. Thông tin Pull Request

* **Tiêu đề PR:** `[NT-11] Sửa lỗi sau kiểm thử, hoàn thiện giao diện`
* **Source Branch:** `feature/NT-11`
* **Target Branch:** `dev`
* **Phạm vi thay đổi:** `backend/recruitment-service`, `backend/profile-service`, `backend/api-gateway`, `backend/job-service`, `backend/learning-service`, `frontend`, `docs`.

---

## 2. Tóm tắt các hạng mục đã thực hiện (Summary of Changes)

### 2.1. Đóng 100% lỗi mức Cao & Trung bình trong backlog NT-08 ([docs/bugs.md](file:///d:/data/intern/Rikkei-Jobs-Project/docs/bugs.md))

1. **`BUG-06` (Cao — `b1a8f7a`) — Circuit Breaker & Timeout ở `recruitment-service`:**
   * Bổ sung `resilience4j-circuitbreaker:2.3.0` và `resilience4j-retry:2.3.0` vào `backend/recruitment-service/build.gradle`.
   * Tạo `UpstreamResilienceSupport` và bọc các client (`JobServiceClient`, `CvServiceClient`, `RikkeiMeetClient`, `AiCareerServiceClient`) với `CircuitBreaker` + `Retry` + fallback trả HTTP `503 SERVICE_UNAVAILABLE` thân thiện khi downstream lỗi/timeout; bỏ qua retry/trip đối với lỗi nghiệp vụ `4xx`.
   * Bổ sung `JobServiceClientTest` và `JobServiceResilienceIntegrationTest`.

2. **`BUG-11` (Cao — `ec9322e`) — Validation `0..100` cho điểm tự đánh giá kỹ năng ở `profile-service`:**
   * Thêm `@NotNull`, `@Min(0)`, `@Max(100)` với thông báo `"Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100"` trên `SelfSkillDto`.
   * Bổ sung `@Validated` + `@Valid` tại `ProfileController.upsertSelfSkills`, xử lý `HandlerMethodValidationException`, `ConstraintViolationException`, `HttpMessageNotReadableException` trong `GlobalExceptionHandler`.
   * Bổ sung `SelfSkillDtoValidationTest`, `SelfSkillValidationApiTest` và case kiểm chứng trong `ProfileIntegrationTest`.

3. **`BUG-07` (Trung bình — `4c36c3e`) — Chống brute-force auth khi Redis sự cố ở `api-gateway`:**
   * Bổ sung local in-memory fallback rate limiter có giới hạn dung lượng (`auth-fallback-rate-limit-per-minute: 10`) trong `RateLimitFilter` cho các route xác thực nhạy cảm (`/api/v1/auth/login`, `/hr/login`, `/sso`, `/forgot-password`, `/reset-password`) khi Redis lỗi trong chế độ `fail-open=true`, đồng thời giữ HTTP `503` khi `fail-open=false`.
   * Bổ sung `RateLimitFallbackTest` và `GatewayAuthFailOpenIntegrationTest`.

4. **`BUG-09` (Trung bình — `51c6b20`) — Trả `400 MISSING_COMPANY_CONTEXT` khi HR thiếu `companyId` ở `job-service`:**
   * Cập nhật `BusinessException` / `BadRequestException` / `GlobalExceptionHandler` hỗ trợ trả `data.code`, cập nhật `JobService.getRequiredCompanyId` ném `400 Bad Request` kèm `MISSING_COMPANY_CONTEXT`, bổ sung alias route `/api/v1/hr/jobs` và `/hr/jobs` trên `JobController.listMyJobs`.
   * Bổ sung `HrMissingCompanyContextIntegrationTest`.

5. **`BUG-10` (Trung bình — `c1f2632`) — Streaming Excel export tránh OOM ở `learning-service`:**
   * Thêm `org.apache.poi:poi-ooxml:5.3.0`, chuyển `ExcelExportService` sang `SXSSFWorkbook(100)` kèm `dispose()`/`close()`, và cập nhật `StaffUpskillingController.exportUpskillingExcel` sang `StreamingResponseBody`.
   * Bổ sung `ExcelExportServiceTest` (bao gồm kiểm thử xuất 10.000 bản ghi đọc lại hợp lệ bằng `XSSFWorkbook`).

> **Ghi chú phạm vi:** `BUG-08` (dọn file tạm orphan mức Thấp) và `BUG-12` (guardrails cho `ai_career_service` mức Thấp) được giữ lại trong backlog theo xác nhận bỏ qua Bước 6 và không can thiệp vào `ai_career_service`.

---

### 2.2. Hoàn thiện giao diện Frontend (`FE-01`, `FE-02`, `FE-03`)

1. **Khôi phục build Frontend (`1ef12b8`):**
   * Bổ sung các package bị thiếu trong `frontend/package.json` (`@dnd-kit/core`, `@dnd-kit/sortable`, `qrcode.react`, `recharts`, `react-is`).
2. **Đủ 3 trạng thái Loading / Empty / Error + Retry trên danh sách (`FE-01` — `d994fcd`):**
   * Tạo component dùng chung `ListErrorState` (`role="alert"` + nút **"Thử lại"**) tại `frontend/src/components/feedback/ListErrorState.tsx`.
   * Cập nhật đủ 3 trạng thái cho `StaffContactRequestsPage`, `StaffContactAccessLogsPage`, `HrCandidatesPage`, `CandidateOffersPage`, `CandidateSavedJobsPage`, `InterviewPracticeListPage`, `CandidateContactAccessLogs`, `MentorEvaluations`, `StaffUpskillingPage`.
3. **Chuẩn hóa Form, Inline Validation, Khóa nút Submit & Toast (`FE-02` — `e0c774f`):**
   * Đồng bộ lỗi inline ngay dưới ô nhập tại `LoginPage` (tab SSO), `StaffContactRequestsPage` (modal từ chối + giữ modal đến khi submit xong + `toast.success`), `AdminBadgesPage` (modal Trao & Thu hồi huy hiệu), `StaffJobsPage` (modal từ chối tin), và `RecruitmentReportPage` (thay `alert()` bằng `toast`, khóa nút xuất Excel `isLoading`, kiểm tra khoảng ngày hợp lệ).
4. **Hoàn thiện Responsive cho `1366px` và `375px` (`FE-03` — `4d502bd`):**
   * Sửa lỗi tràn/cắt bảng trên màn hình nhỏ (`overflow-x-auto` thay `overflow-hidden` tại `StaffCandidateTable.tsx`, bọc `overflow-x-auto` cho bảng tại `HrInternsPage.tsx` và `MentorTaskListPage.tsx`), xếp dọc responsive cho header & filter bar tại `StaffJobsPage.tsx`, `StaffContactRequestsPage.tsx`, `StaffContactAccessLogsPage.tsx`, và giới hạn bề rộng drawer/brand subtitle tại `AppHeader.tsx`.

---

## 3. Kết quả kiểm thử sau chỉnh sửa cuối cùng

### 3.1. Backend Gradle Test Suites
* `recruitment-service` (`.\gradlew.bat test --no-daemon`): **114/114 tests pass** (0 failures, 0 errors, 0 skipped) — gồm `RbacSecurityIntegrationTest` (8/8 pass) và `SecurityVulnerabilityIntegrationTest` (5/5 pass).
* `profile-service` (`.\gradlew.bat test --no-daemon`): **148/148 tests pass** (0 failures, 0 errors, 0 skipped) — gồm `CandidateContactPrivacyTest` (5/5 pass).
* `api-gateway` (`.\gradlew.bat test --no-daemon`): **36/36 tests pass** (0 failures, 0 errors, 0 skipped).
* `job-service` (`.\gradlew.bat test --no-daemon`): **109/109 tests pass** (0 failures, 0 errors, 0 skipped).
* `learning-service` (`.\gradlew.bat test --no-daemon`): **63/63 tests pass** (0 failures, 0 errors, 0 skipped).

### 3.2. Frontend Verification
* `npx tsc --noEmit`: **Pass** (0 lỗi).
* `npm run lint` (`oxlint`, 203 files): **Pass** (0 errors, 16 warnings).
* `npm run build` (`tsc -b && vite build`): **Pass** (`3066 modules transformed`, bundle sạch).
* *Lưu ý kiểm thử trình duyệt trực tiếp:* Kiểm tra visual tự động bằng Chrome DevTools MCP chưa thực hiện được do trình duyệt Chrome trên máy chưa bật remote debugging (`DevToolsActivePort` không tồn tại); khuyến nghị QA/Developer kiểm tra trực quan thêm các route cần đăng nhập sau khi khởi động backend/Docker.
